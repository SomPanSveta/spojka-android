package dev.spojka.transit.feature.map

import dev.spojka.transit.core.database.meta.FavoriteStopDao
import dev.spojka.transit.core.database.meta.FavoriteStopEntity
import dev.spojka.transit.core.database.meta.InstalledRegionDao
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.database.region.TripTimelineStop
import dev.spojka.transit.core.model.BikeshareStation
import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.data.gtfs.RegionRegistry
import dev.spojka.transit.data.gtfs.RegionUpdateOutcome
import dev.spojka.transit.data.gtfs.RegionUpdater
import dev.spojka.transit.data.realtime.ElevatorOutageProvider
import dev.spojka.transit.data.realtime.GbfsBikeshareProvider
import dev.spojka.transit.data.realtime.RealtimeRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

data class VehicleRouteContext(
    val polyline: List<GeoPoint>,
    val timelineStops: List<TripTimelineStop>,
    val routeColorHex: String? = null,
    val isFromShape: Boolean = false,
)

/**
 * Abstraction over region GTFS SQLite queries, Room favorites/region preferences, and
 * realtime vehicle/alert providers so [MapViewModel] stays cleanly testable on pure JVM.
 */
interface MapDataRepository {
    fun observeActiveRegionId(): Flow<String?>
    fun observeInstalledRegionIds(): Flow<Set<String>>
    fun observeFavoriteStopIds(regionId: String): Flow<Set<String>>

    suspend fun setActiveRegion(regionId: String)

    suspend fun getStopsInBounds(
        regionId: String,
        bbox: BoundingBox,
        limit: Int = 500,
    ): List<Stop>

    suspend fun getStopById(regionId: String, stopId: String): Stop?

    suspend fun findNearestStop(
        regionId: String,
        lat: Double,
        lon: Double,
        radiusMeters: Double,
    ): Stop? = null

    suspend fun getStopPlatforms(regionId: String, stop: Stop): List<Stop>

    suspend fun getStopDepartures(
        regionId: String,
        stopIds: Collection<String>,
        serviceDate: LocalDate,
        nowSec: Int,
        limit: Int = 15,
    ): List<Departure>

    suspend fun getFavoriteRouteShortNames(
        regionId: String,
        favoriteStopIds: Set<String>,
        serviceDate: LocalDate,
        nowSec: Int,
    ): Set<String>

    suspend fun getVehicles(
        regionId: String,
        bbox: BoundingBox? = null,
        routeShortNames: Set<String>? = null,
    ): Result<List<VehiclePosition>>

    suspend fun clearRealtimeCache(regionId: String) = Unit

    suspend fun getAlerts(regionId: String): List<ServiceAlert>

    suspend fun getBikeshareStations(
        regionId: String,
        bbox: BoundingBox? = null,
    ): Result<List<BikeshareStation>> = Result.success(emptyList())

    suspend fun getElevatorOutages(regionId: String): Result<List<ElevatorOutage>> =
        Result.success(emptyList())

    /**
     * Resolves a clicked vehicle's full route polyline and stop timeline:
     * 1. Attempts `RegionDao.getShapePoints(shapeId)` when `shapes.txt` has geometry (e.g. Trenčín).
     * 2. Falls back cleanly to straight-line stop-sequence coordinates when `shapes.txt` is empty
     *    (e.g. Brno IDS JMK) or when a live feed's trip/course ID does not map directly to a shape.
     */
    suspend fun getVehicleRouteContext(
        regionId: String,
        vehicle: VehiclePosition,
        serviceDate: LocalDate,
        nowSec: Int,
    ): VehicleRouteContext

    /**
     * Optionally snaps stop-to-stop coordinates onto real street geometry when GTFS `shapes.txt`
     * is absent. Returns `null` if unavailable or offline so the local polyline stays intact.
     */
    suspend fun snapRouteToRoad(
        stopPoints: List<GeoPoint>,
        routeType: RouteType,
    ): List<GeoPoint>? = null

    suspend fun toggleFavoriteStop(
        regionId: String,
        stop: Stop,
        currentlyFavorite: Boolean,
    )

    suspend fun searchStopsGrouped(
        regionId: String,
        query: String,
        limit: Int = 8,
    ): List<StopGroup> = emptyList()

    fun hasLiveScheduleMismatch(regionId: String): Boolean = false

    suspend fun checkRegionUpdateSizeBytes(regionId: String): Long? = null

    suspend fun updateRegionNow(regionId: String): Boolean = false

    fun observeRegionUpdateProgressPct(regionId: String): Flow<Int?> = emptyFlow()
}

class DefaultMapDataRepository(
    private val regionDatabaseManager: RegionDatabaseManager,
    private val realtimeRegistry: RealtimeRegistry,
    private val favoriteStopDao: FavoriteStopDao,
    private val installedRegionDao: InstalledRegionDao,
    private val userPreferencesDao: UserPreferencesDao,
    private val regionRegistry: RegionRegistry,
    private val gbfsBikeshareProvider: GbfsBikeshareProvider,
    private val elevatorOutageProvider: ElevatorOutageProvider,
    private val routeGeometrySnapper: RouteGeometrySnapper? = null,
    private val regionUpdater: RegionUpdater? = null,
) : MapDataRepository {

    override fun observeActiveRegionId(): Flow<String?> =
        userPreferencesDao.observe().map { it?.activeRegionId }

    override fun observeInstalledRegionIds(): Flow<Set<String>> =
        installedRegionDao.observeAll().map { list -> list.map { it.regionId }.toSet() }

    override fun observeFavoriteStopIds(regionId: String): Flow<Set<String>> =
        favoriteStopDao.observeByRegion(regionId).map { list -> list.map { it.stopId }.toSet() }

    override suspend fun setActiveRegion(regionId: String) {
        userPreferencesDao.updateActiveRegion(regionId)
        installedRegionDao.setActiveRegion(regionId)
    }

    override suspend fun getStopsInBounds(
        regionId: String,
        bbox: BoundingBox,
        limit: Int,
    ): List<Stop> {
        return regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getStopsInBounds(
                minLat = bbox.minLat,
                maxLat = bbox.maxLat,
                minLon = bbox.minLon,
                maxLon = bbox.maxLon,
                limit = limit,
            )
        }.orEmpty()
    }

    override suspend fun getStopById(regionId: String, stopId: String): Stop? =
        regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getStopById(stopId)
        }

    override suspend fun findNearestStop(
        regionId: String,
        lat: Double,
        lon: Double,
        radiusMeters: Double,
    ): Stop? = regionDatabaseManager.withRegionDao(regionId) { dao ->
        dao.getNearbyStops(lat, lon, radiusMeters, limit = 1).firstOrNull()?.stop
    }

    override suspend fun getStopPlatforms(regionId: String, stop: Stop): List<Stop> {
        return regionDatabaseManager.withRegionDao(regionId) { dao ->
            val parentId = when {
                stop.locationType == 1 -> stop.stopId
                !stop.parentStation.isNullOrBlank() -> stop.parentStation
                else -> null
            }
            if (parentId != null) {
                val children = dao.getChildStops(parentId)
                if (children.isNotEmpty()) children else listOf(stop)
            } else {
                listOf(stop)
            }
        } ?: listOf(stop)
    }

    override suspend fun getStopDepartures(
        regionId: String,
        stopIds: Collection<String>,
        serviceDate: LocalDate,
        nowSec: Int,
        limit: Int,
    ): List<Departure> {
        return regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getDepartures(
                stopIds = stopIds,
                serviceDate = serviceDate,
                fromSec = nowSec,
                limit = limit,
            )
        }.orEmpty()
    }

    override suspend fun getFavoriteRouteShortNames(
        regionId: String,
        favoriteStopIds: Set<String>,
        serviceDate: LocalDate,
        nowSec: Int,
    ): Set<String> {
        if (favoriteStopIds.isEmpty()) return emptySet()
        return regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getDepartures(
                stopIds = favoriteStopIds,
                serviceDate = serviceDate,
                fromSec = nowSec,
                limit = 80,
            ).map { it.routeShortName }.toSet()
        }.orEmpty()
    }

    override suspend fun getVehicles(
        regionId: String,
        bbox: BoundingBox?,
        routeShortNames: Set<String>?,
    ): Result<List<VehiclePosition>> =
        realtimeRegistry.getVehicles(
            regionId = regionId,
            bbox = bbox,
            routeShortNames = routeShortNames,
            allowEstimatedFallback = true,
        )

    override suspend fun clearRealtimeCache(regionId: String) {
        realtimeRegistry.clearCacheForRegion(regionId)
    }

    override suspend fun getAlerts(regionId: String): List<ServiceAlert> =
        realtimeRegistry.getAlerts(regionId).getOrDefault(emptyList())

    override suspend fun getBikeshareStations(
        regionId: String,
        bbox: BoundingBox?,
    ): Result<List<BikeshareStation>> {
        val discoveryUrls = regionRegistry.getById(regionId)
            ?.definition
            ?.realtimeSource
            ?.gbfsDiscoveryUrls
            .orEmpty()
        if (discoveryUrls.isEmpty()) return Result.success(emptyList())
        return gbfsBikeshareProvider.fetchStations(
            regionId = regionId,
            discoveryUrls = discoveryUrls,
            bbox = bbox,
        )
    }

    override suspend fun getElevatorOutages(regionId: String): Result<List<ElevatorOutage>> {
        val url = regionRegistry.getById(regionId)
            ?.definition
            ?.realtimeSource
            ?.elevatorOutagesUrl
            ?.takeIf { it.isNotBlank() }
            ?: return Result.success(emptyList())
        return elevatorOutageProvider.fetchOutages(url)
    }

    override suspend fun getVehicleRouteContext(
        regionId: String,
        vehicle: VehiclePosition,
        serviceDate: LocalDate,
        nowSec: Int,
    ): VehicleRouteContext {
        return regionDatabaseManager.withRegionDao(regionId) { dao ->
            val allRoutes = dao.getRoutes()
            val matchedRoute = allRoutes.firstOrNull {
                vehicle.routeId != null && it.routeId == vehicle.routeId
            } ?: allRoutes.firstOrNull {
                it.shortName.equals(vehicle.routeShortName, ignoreCase = true)
            }

            // 1. Try direct trip timeline from vehicle.tripId
            var timeline = vehicle.tripId?.let { dao.getTripTimeline(it) }.orEmpty()

            // 2. Look up shapeId from active trips for this tripId or routeId
            val activeTrips = dao.getActiveTripsAtTime(
                serviceDate = serviceDate,
                timeSec = nowSec,
                routeIds = matchedRoute?.routeId?.let { listOf(it) },
                limit = 80,
            )
            val matchedActiveTrip = activeTrips.firstOrNull {
                vehicle.tripId != null && it.tripId == vehicle.tripId
            } ?: activeTrips.firstOrNull {
                !vehicle.headsign.isNullOrBlank() &&
                    it.headsign?.contains(vehicle.headsign.orEmpty(), ignoreCase = true) == true
            } ?: activeTrips.firstOrNull()

            if (timeline.isEmpty() && matchedActiveTrip != null) {
                timeline = dao.getTripTimeline(matchedActiveTrip.tripId)
            }

            // 3. Try GTFS shapes.txt first
            val shapePoints = matchedActiveTrip?.shapeId
                ?.takeIf { it.isNotBlank() }
                ?.let { dao.getShapePoints(it) }
                .orEmpty()
                .filter { MapGeoJsonBuilder.isValidCoordinate(it.lat, it.lon) }

            val polylineFromShape = if (shapePoints.size >= 2) {
                shapePoints.map { GeoPoint(it.lat, it.lon) }
            } else {
                emptyList()
            }

            // 4. Fallback to straight-line stop-sequence coordinates when shapes.txt is empty (Brno)
            val fallbackTimeline = if (timeline.isNotEmpty()) {
                timeline
            } else if (matchedRoute != null) {
                val directions = dao.getRouteDirections(matchedRoute.routeId)
                val directionId = directions.firstOrNull { dir ->
                    !vehicle.headsign.isNullOrBlank() &&
                        dir.headsign.contains(vehicle.headsign.orEmpty(), ignoreCase = true)
                }?.directionId ?: directions.firstOrNull()?.directionId ?: 0
                dao.getRouteStops(matchedRoute.routeId, directionId).mapIndexed { idx, stop ->
                    TripTimelineStop(
                        stopSequence = idx + 1,
                        stopId = stop.stopId,
                        stopName = stop.stopName,
                        platformCode = stop.platformCode,
                        arrivalSec = nowSec + idx * 120,
                        departureSec = nowSec + idx * 120,
                        lat = stop.lat,
                        lon = stop.lon,
                        wheelchairBoarding = stop.wheelchairBoarding,
                    )
                }
            } else {
                emptyList()
            }

            val polyline = if (polylineFromShape.size >= 2) {
                polylineFromShape
            } else {
                fallbackTimeline
                    .filter { MapGeoJsonBuilder.isValidCoordinate(it.lat, it.lon) }
                    .map { GeoPoint(it.lat, it.lon) }
            }

            VehicleRouteContext(
                polyline = polyline,
                timelineStops = fallbackTimeline,
                routeColorHex = matchedRoute?.color,
                isFromShape = polylineFromShape.size >= 2,
            )
        } ?: VehicleRouteContext(polyline = emptyList(), timelineStops = emptyList())
    }

    override suspend fun snapRouteToRoad(
        stopPoints: List<GeoPoint>,
        routeType: RouteType,
    ): List<GeoPoint>? = routeGeometrySnapper?.snapToRoad(stopPoints, routeType)

    override suspend fun toggleFavoriteStop(
        regionId: String,
        stop: Stop,
        currentlyFavorite: Boolean,
    ) {
        if (currentlyFavorite) {
            favoriteStopDao.delete(regionId, stop.stopId)
        } else {
            favoriteStopDao.upsert(
                FavoriteStopEntity(
                    regionId = regionId,
                    stopId = stop.stopId,
                    stopName = stop.stopName,
                    lat = stop.lat,
                    lon = stop.lon,
                )
            )
        }
    }

    override suspend fun searchStopsGrouped(
        regionId: String,
        query: String,
        limit: Int,
    ): List<StopGroup> = regionDatabaseManager.withRegionDao(regionId) { dao ->
        dao.searchStopsGrouped(query, limit)
    }.orEmpty()

    override fun hasLiveScheduleMismatch(regionId: String): Boolean =
        realtimeRegistry.hasLiveScheduleMismatch(regionId)

    override suspend fun checkRegionUpdateSizeBytes(regionId: String): Long? =
        regionUpdater?.checkAvailableUpdate(regionId)?.compressedSizeBytes

    override suspend fun updateRegionNow(regionId: String): Boolean {
        val updater = regionUpdater ?: return false
        val outcome = updater.installOrUpdate(regionId, force = false)
        return if (outcome is RegionUpdateOutcome.Updated) {
            realtimeRegistry.clearCacheForRegion(regionId)
            true
        } else {
            false
        }
    }

    override fun observeRegionUpdateProgressPct(regionId: String): Flow<Int?> =
        regionUpdater?.progress?.map { progressByRegion ->
            val p = progressByRegion[regionId]
            if (p != null && (p.status == RegionDataStatus.DOWNLOADING || p.status == RegionDataStatus.IMPORTING)) {
                p.progressPercent
            } else {
                null
            }
        } ?: emptyFlow()
}
