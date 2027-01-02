package dev.spojka.transit.feature.departures

import dev.spojka.transit.core.database.meta.FavoriteStopDao
import dev.spojka.transit.core.database.meta.FavoriteStopEntity
import dev.spojka.transit.core.database.meta.InstalledRegionDao
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.core.database.region.RouteDirectionInfo
import dev.spojka.transit.core.database.region.ServiceDayKind
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.database.region.StopTimetableGrid
import dev.spojka.transit.core.database.region.TripTimelineStop
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.FavoriteStop
import dev.spojka.transit.core.model.GtfsDate
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.TripDelayUpdate
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.data.gtfs.RegionRegistry
import dev.spojka.transit.data.realtime.ElevatorOutageProvider
import dev.spojka.transit.data.realtime.RealtimeRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

interface DeparturesRepository {
    fun observeActiveRegionId(): Flow<String?>
    fun observeFavoriteStops(regionId: String): Flow<List<FavoriteStop>>
    fun observeIsFavorite(regionId: String, stopId: String): Flow<Boolean>
    suspend fun toggleFavorite(regionId: String, stop: Stop)

    suspend fun searchStopGroups(regionId: String, query: String, limit: Int = 20): List<StopGroup>
    suspend fun loadStopGroup(regionId: String, stopId: String): StopGroup?
    suspend fun loadDefaultStopGroup(regionId: String): StopGroup?
    suspend fun loadNearestStopGroup(regionId: String, lat: Double, lon: Double): StopGroup? = null

    suspend fun loadDepartures(
        regionId: String,
        stopIds: Collection<String>,
        serviceDate: LocalDate,
        nowSec: Int,
        windowSec: Int = 10_800,
        limit: Int = 60,
    ): List<Departure>

    suspend fun loadRealtimeVehicles(
        regionId: String,
        routeShortNames: Set<String>? = null,
    ): Result<List<VehiclePosition>>

    suspend fun loadServiceAlerts(regionId: String): Result<List<ServiceAlert>>

    suspend fun loadTripUpdates(regionId: String): Result<List<TripDelayUpdate>> =
        Result.success(emptyList())

    suspend fun loadElevatorOutages(regionId: String): Result<List<ElevatorOutage>> =
        Result.success(emptyList())

    suspend fun loadTripTimeline(regionId: String, tripId: String): List<TripTimelineStop>
    suspend fun loadAllRoutes(regionId: String): List<Route>
    suspend fun loadRouteDirections(regionId: String, routeId: String): List<RouteDirectionInfo>
    suspend fun loadRouteStops(regionId: String, routeId: String, directionId: Int): List<Stop>
    suspend fun loadStopTimetable(
        regionId: String,
        stopId: String,
        routeId: String,
        directionId: Int,
        dayKind: ServiceDayKind,
    ): StopTimetableGrid
}

class DefaultDeparturesRepository(
    private val regionDatabaseManager: RegionDatabaseManager,
    private val installedRegionDao: InstalledRegionDao,
    private val favoriteStopDao: FavoriteStopDao,
    private val userPreferencesDao: UserPreferencesDao,
    private val realtimeRegistry: RealtimeRegistry,
    private val regionRegistry: RegionRegistry? = null,
    private val elevatorOutageProvider: ElevatorOutageProvider? = null,
) : DeparturesRepository {

    override fun observeActiveRegionId(): Flow<String?> = combine(
        userPreferencesDao.observe(),
        installedRegionDao.observeAll(),
    ) { prefs, installed ->
        val preferred = prefs?.activeRegionId
        when {
            preferred != null && installed.any { it.regionId == preferred } -> preferred
            else -> installed.firstOrNull { it.isActive }?.regionId ?: installed.firstOrNull()?.regionId
        }
    }

    override fun observeFavoriteStops(regionId: String): Flow<List<FavoriteStop>> =
        favoriteStopDao.observeByRegion(regionId).map { list -> list.map { it.toModel() } }

    override fun observeIsFavorite(regionId: String, stopId: String): Flow<Boolean> =
        favoriteStopDao.observeIsFavorite(regionId, stopId)

    override suspend fun toggleFavorite(regionId: String, stop: Stop) {
        val isFav = favoriteStopDao.observeIsFavorite(regionId, stop.stopId).first()
        if (isFav) {
            favoriteStopDao.delete(regionId, stop.stopId)
        } else {
            favoriteStopDao.upsert(
                FavoriteStopEntity(
                    regionId = regionId,
                    stopId = stop.stopId,
                    stopName = stop.stopName,
                    lat = stop.lat,
                    lon = stop.lon,
                    addedAtEpochMs = System.currentTimeMillis(),
                )
            )
        }
    }

    override suspend fun searchStopGroups(regionId: String, query: String, limit: Int): List<StopGroup> =
        regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.searchStopsGrouped(query, limit)
        }.orEmpty()

    override suspend fun loadStopGroup(regionId: String, stopId: String): StopGroup? =
        regionDatabaseManager.withRegionDao(regionId) { dao ->
            val stop = dao.getStopById(stopId) ?: return@withRegionDao null
            val parentId = when {
                stop.locationType == 1 -> stop.stopId
                !stop.parentStation.isNullOrBlank() -> stop.parentStation
                else -> null
            }
            if (parentId != null) {
                val parent = dao.getStopById(parentId) ?: stop
                val children = dao.getChildStops(parentId)
                StopGroup(
                    primaryStop = parent,
                    platforms = if (children.isNotEmpty()) children else listOf(stop),
                )
            } else {
                val grouped = dao.searchStopsGrouped(stop.stopName, limit = 10)
                    .firstOrNull { g -> g.allStopIds.contains(stop.stopId) }
                grouped ?: StopGroup(primaryStop = stop, platforms = listOf(stop))
            }
        }

    override suspend fun loadDefaultStopGroup(regionId: String): StopGroup? {
        val favorites = favoriteStopDao.observeByRegion(regionId).first()
        for (fav in favorites) {
            loadStopGroup(regionId, fav.stopId)?.let { return it }
        }
        return regionDatabaseManager.withRegionDao(regionId) { dao ->
            // Prefer the main station hub (highest platform count) so we never land on a
            // shorter-named unused bypass stop like "Dolní nádraží" before "Hlavní nádraží".
            val candidates = dao.searchStopsGrouped("hlavni nadrazi", limit = 5)
                .ifEmpty { dao.searchStopsGrouped("hlavna stanica", limit = 5) }
                .ifEmpty { dao.searchStopsGrouped("nadrazi", limit = 8) }
                .ifEmpty { dao.searchStopsGrouped("stanica", limit = 8) }
                .ifEmpty { dao.searchStopsGrouped("a", limit = 8) }
            candidates.maxByOrNull { group ->
                (group.routeTypes.size * 100) + group.platforms.size
            }
        }
    }

    override suspend fun loadNearestStopGroup(regionId: String, lat: Double, lon: Double): StopGroup? {
        val nearby = regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getNearbyStops(lat = lat, lon = lon, radiusMeters = 2_000.0, limit = 8)
        }.orEmpty()
        for (item in nearby) {
            val group = loadStopGroup(regionId, item.stop.stopId)
            if (group != null) return group
        }
        return null
    }

    override suspend fun loadDepartures(
        regionId: String,
        stopIds: Collection<String>,
        serviceDate: LocalDate,
        nowSec: Int,
        windowSec: Int,
        limit: Int,
    ): List<Departure> = regionDatabaseManager.withRegionDao(regionId) { dao ->
        dao.getDeparturesForStopGroup(
            stopIds = stopIds,
            dateYyyymmdd = GtfsDate.toInt(serviceDate),
            prevDateYyyymmdd = GtfsDate.toInt(serviceDate.minusDays(1)),
            nowSec = nowSec,
            windowSec = windowSec,
            limit = limit,
        )
    }.orEmpty()

    override suspend fun loadRealtimeVehicles(
        regionId: String,
        routeShortNames: Set<String>?,
    ): Result<List<VehiclePosition>> =
        realtimeRegistry.getVehicles(
            regionId = regionId,
            routeShortNames = routeShortNames,
            allowEstimatedFallback = true,
        )

    override suspend fun loadServiceAlerts(regionId: String): Result<List<ServiceAlert>> =
        realtimeRegistry.getAlerts(regionId)

    override suspend fun loadTripUpdates(regionId: String): Result<List<TripDelayUpdate>> =
        realtimeRegistry.getTripUpdates(regionId)

    override suspend fun loadElevatorOutages(regionId: String): Result<List<ElevatorOutage>> {
        val provider = elevatorOutageProvider ?: return Result.success(emptyList())
        val url = regionRegistry?.getById(regionId)
            ?.definition
            ?.realtimeSource
            ?.elevatorOutagesUrl
            ?.takeIf { it.isNotBlank() }
            ?: return Result.success(emptyList())
        return provider.fetchOutages(url)
    }

    override suspend fun loadTripTimeline(regionId: String, tripId: String): List<TripTimelineStop> =
        regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getTripTimeline(tripId)
        }.orEmpty()

    override suspend fun loadAllRoutes(regionId: String): List<Route> =
        regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getAllRoutes()
        }.orEmpty()

    override suspend fun loadRouteDirections(regionId: String, routeId: String): List<RouteDirectionInfo> =
        regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getRouteDirections(routeId)
        }.orEmpty()

    override suspend fun loadRouteStops(regionId: String, routeId: String, directionId: Int): List<Stop> =
        regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getRouteStops(routeId, directionId)
        }.orEmpty()

    override suspend fun loadStopTimetable(
        regionId: String,
        stopId: String,
        routeId: String,
        directionId: Int,
        dayKind: ServiceDayKind,
    ): StopTimetableGrid = regionDatabaseManager.withRegionDao(regionId) { dao ->
        dao.getStopTimetable(stopId, routeId, directionId, dayKind)
    } ?: StopTimetableGrid(stopId, routeId, directionId, dayKind, emptyMap(), null)
}
