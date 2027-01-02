package dev.spojka.transit.feature.search

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.database.meta.CommuteWatchDao
import dev.spojka.transit.core.database.meta.CommuteWatchEntity
import dev.spojka.transit.core.database.meta.FavoriteStopDao
import dev.spojka.transit.core.database.meta.InstalledRegionDao
import dev.spojka.transit.core.database.meta.PinnedRouteDao
import dev.spojka.transit.core.database.meta.PinnedRouteEntity
import dev.spojka.transit.core.database.meta.PinnedShortcutDao
import dev.spojka.transit.core.database.meta.PinnedShortcutEntity
import dev.spojka.transit.core.database.meta.SearchHistoryDao
import dev.spojka.transit.core.database.meta.SearchHistoryEntity
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.CarrierAppLink
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.FavoriteStop
import dev.spojka.transit.core.model.GtfsDate
import dev.spojka.transit.core.model.InstalledRegionInfo
import dev.spojka.transit.core.model.LocalizedName
import dev.spojka.transit.core.model.NearbyStop
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.PinnedShortcut
import dev.spojka.transit.core.model.RegionDefinition
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.SearchHistoryEntry
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.model.SmsTicketOption
import dev.spojka.transit.core.model.TripDelayUpdate
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.network.AddressGeocoder
import dev.spojka.transit.core.network.GeocoderResult
import dev.spojka.transit.core.routing.GeoPoint
import dev.spojka.transit.core.routing.IntermediateStop
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.RealtimeTripStatus
import dev.spojka.transit.core.routing.RouteQuery
import dev.spojka.transit.core.routing.RoutingEngine
import dev.spojka.transit.core.routing.RoutingResult
import dev.spojka.transit.core.routing.TransferRisk
import dev.spojka.transit.data.gtfs.RegionRegistry
import dev.spojka.transit.data.realtime.ElevatorOutageProvider
import dev.spojka.transit.data.realtime.RealtimeRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import java.time.LocalDate

data class LocationSnapshot(
    val lat: Double,
    val lon: Double,
)

interface UserLocationProvider {
    suspend fun getLastKnownLocation(): LocationSnapshot?
}

class AndroidLastLocationProvider(
    private val context: Context,
) : UserLocationProvider {
    @SuppressLint("MissingPermission")
    override suspend fun getLastKnownLocation(): LocationSnapshot? {
        val fine = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        val best = providers
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
            ?: return null

        return LocationSnapshot(best.latitude, best.longitude)
    }
}

interface SearchRepository {
    fun observeActiveRegion(): Flow<InstalledRegionInfo?>
    fun observeInstalledRegionIds(): Flow<Set<String>> = emptyFlow()
    suspend fun getInstalledRegionIds(): Set<String> =
        observeInstalledRegionIds().firstOrNull().orEmpty()
    fun observeSettings(): Flow<AppSettings>
    fun observeFavorites(regionId: String): Flow<List<FavoriteStop>>
    fun observePinnedShortcuts(): Flow<List<PinnedShortcut>>
    fun observePinnedRoutes(regionId: String): Flow<List<PinnedRoute>>
    fun observeIsRoutePinned(regionId: String, originId: String, destId: String): Flow<Boolean>
    fun observeSearchHistory(regionId: String): Flow<List<SearchHistoryEntry>>

    fun getAllRegionDefinitions(): List<RegionDefinition> = emptyList()
    fun getRegionBoundingBox(regionId: String): BoundingBox?
    fun getRegionTimezone(regionId: String): String
    suspend fun setActiveRegion(regionId: String) {}

    suspend fun savePinnedShortcut(
        type: ShortcutType,
        label: String,
        regionId: String,
        stopId: String,
        stopName: String,
        lat: Double,
        lon: Double,
    )
    suspend fun deletePinnedShortcut(type: ShortcutType) {}

    suspend fun pinRoute(route: PinnedRoute)
    suspend fun unpinRoute(regionId: String, originId: String, destId: String)
    suspend fun unpinRouteById(id: Long)

    suspend fun recordSearchHistory(
        regionId: String,
        queryLabel: String,
        destStopId: String?,
        destStopName: String?,
    )
    suspend fun deleteSearchHistoryEntry(id: Long) {}
    suspend fun clearSearchHistory(regionId: String) {}

    suspend fun searchStopsGrouped(regionId: String, query: String, limit: Int = 20): List<StopGroup>
    suspend fun searchAddresses(query: String, bbox: BoundingBox?, limit: Int = 6): GeocoderResult
    suspend fun loadAllRoutes(regionId: String): List<Route>
    suspend fun loadNearbyStops(regionId: String, lat: Double, lon: Double, radiusMeters: Double = 800.0, limit: Int = 8): List<NearbyStop>
    suspend fun loadDeparturesForStop(regionId: String, stopId: String, serviceDate: LocalDate, nowSec: Int, limit: Int = 3): List<Departure>
    suspend fun resolveStopName(regionId: String, rawStopId: String): String?
    suspend fun loadRealtimeVehicles(regionId: String, routeShortNames: Set<String>? = null): Result<List<VehiclePosition>>
    suspend fun loadTripUpdates(regionId: String): Result<List<TripDelayUpdate>> = Result.success(emptyList())
    suspend fun loadServiceAlerts(regionId: String): Result<List<ServiceAlert>>
    suspend fun planRoute(query: RouteQuery): RoutingResult
    suspend fun preloadRoutingGraph(regionId: String, serviceDate: LocalDate) {}
    suspend fun findAdjacentTransitLeg(
        regionId: String,
        serviceDate: LocalDate,
        leg: ItineraryLeg.TransitLeg,
        direction: Int,
    ): ItineraryLeg.TransitLeg? = null

    suspend fun findAdjacentTransitLegs(
        regionId: String,
        serviceDate: LocalDate,
        leg: ItineraryLeg.TransitLeg,
        direction: Int,
        limit: Int = 5,
    ): List<ItineraryLeg.TransitLeg> =
        listOfNotNull(findAdjacentTransitLeg(regionId, serviceDate, leg, direction))

    fun observeCommuteWatches(regionId: String): Flow<List<CommuteWatchEntity>> = emptyFlow()
    fun observeAllCommuteWatches(): Flow<List<CommuteWatchEntity>> = emptyFlow()
    suspend fun getAllEnabledCommuteWatches(): List<CommuteWatchEntity> = emptyList()
    suspend fun upsertCommuteWatch(watch: CommuteWatchEntity) {}
    suspend fun deleteCommuteWatch(pinnedRouteId: Long) {}
    suspend fun markCommuteWatchNotified(pinnedRouteId: Long, dateIso: String) {}
    suspend fun getPinnedRouteById(regionId: String, pinnedRouteId: Long): PinnedRoute? = null

    suspend fun loadElevatorOutages(regionId: String): List<ElevatorOutage> = emptyList()
    fun getCarrierApps(regionId: String): List<CarrierAppLink> = emptyList()
    fun getSmsTickets(regionId: String): List<SmsTicketOption> = emptyList()
    fun getTicketPaymentHint(regionId: String): LocalizedName? = null
}

class DefaultSearchRepository(
    private val regionRegistry: RegionRegistry,
    private val regionDatabaseManager: RegionDatabaseManager,
    private val installedRegionDao: InstalledRegionDao,
    private val favoriteStopDao: FavoriteStopDao,
    private val pinnedShortcutDao: PinnedShortcutDao,
    private val pinnedRouteDao: PinnedRouteDao,
    private val searchHistoryDao: SearchHistoryDao,
    private val userPreferencesDao: UserPreferencesDao,
    private val addressGeocoder: AddressGeocoder,
    private val realtimeRegistry: RealtimeRegistry,
    private val routingEngine: RoutingEngine,
    private val commuteWatchDao: CommuteWatchDao? = null,
    private val elevatorOutageProvider: ElevatorOutageProvider? = null,
) : SearchRepository {

    override fun observeActiveRegion(): Flow<InstalledRegionInfo?> = combine(
        userPreferencesDao.observe(),
        installedRegionDao.observeAll(),
    ) { prefs, installed ->
        val preferred = prefs?.activeRegionId
        val entity = when {
            preferred != null -> installed.firstOrNull { it.regionId == preferred }
                ?: installed.firstOrNull { it.isActive }
                ?: installed.firstOrNull()
            else -> installed.firstOrNull { it.isActive } ?: installed.firstOrNull()
        }
        entity?.toModel()
    }

    override fun observeInstalledRegionIds(): Flow<Set<String>> =
        installedRegionDao.observeAll().map { list -> list.map { it.regionId }.toSet() }

    override fun observeSettings(): Flow<AppSettings> =
        userPreferencesDao.observe().map { it?.toAppSettings() ?: AppSettings() }

    override fun observeFavorites(regionId: String): Flow<List<FavoriteStop>> =
        favoriteStopDao.observeByRegion(regionId).map { list -> list.map { it.toModel() } }

    override fun observePinnedShortcuts(): Flow<List<PinnedShortcut>> =
        pinnedShortcutDao.observeAll().map { list -> list.map { it.toModel() } }

    override fun observePinnedRoutes(regionId: String): Flow<List<PinnedRoute>> =
        pinnedRouteDao.observeByRegion(regionId).map { list -> list.map { it.toModel() } }

    override fun observeIsRoutePinned(regionId: String, originId: String, destId: String): Flow<Boolean> =
        pinnedRouteDao.observeIsPinned(regionId, originId, destId)

    override fun observeSearchHistory(regionId: String): Flow<List<SearchHistoryEntry>> =
        searchHistoryDao.observeRecent(regionId, limit = 15).map { list -> list.map { it.toModel() } }

    override fun getAllRegionDefinitions(): List<RegionDefinition> =
        regionRegistry.enabledRegions().map { it.definition }

    override fun getRegionBoundingBox(regionId: String): BoundingBox? =
        regionRegistry.getById(regionId)?.definition?.bbox

    override fun getRegionTimezone(regionId: String): String =
        regionRegistry.getById(regionId)?.definition?.timezone ?: "Europe/Prague"

    override suspend fun setActiveRegion(regionId: String) {
        installedRegionDao.setActiveRegion(regionId)
        userPreferencesDao.updateActiveRegion(regionId)
    }

    override suspend fun savePinnedShortcut(
        type: ShortcutType,
        label: String,
        regionId: String,
        stopId: String,
        stopName: String,
        lat: Double,
        lon: Double,
    ) {
        val existing = pinnedShortcutDao.getByType(type.name)
        pinnedShortcutDao.upsert(
            PinnedShortcutEntity(
                id = existing?.id ?: 0L,
                shortcutType = type.name,
                label = label,
                regionId = regionId,
                stopId = stopId,
                stopName = stopName,
                lat = lat,
                lon = lon,
            )
        )
    }

    override suspend fun deletePinnedShortcut(type: ShortcutType) {
        pinnedShortcutDao.getByType(type.name)?.let { pinnedShortcutDao.deleteById(it.id) }
    }

    override suspend fun pinRoute(route: PinnedRoute) {
        pinnedRouteDao.upsert(PinnedRouteEntity.fromModel(route))
    }

    override suspend fun unpinRoute(regionId: String, originId: String, destId: String) {
        pinnedRouteDao.deleteMatching(regionId, originId, destId)
    }

    override suspend fun unpinRouteById(id: Long) {
        pinnedRouteDao.deleteById(id)
        commuteWatchDao?.deleteByRouteId(id)
    }

    override suspend fun recordSearchHistory(
        regionId: String,
        queryLabel: String,
        destStopId: String?,
        destStopName: String?,
    ) {
        searchHistoryDao.insert(
            SearchHistoryEntity(
                regionId = regionId,
                query = queryLabel,
                stopId = destStopId,
                stopName = destStopName,
                searchedAtEpochMs = System.currentTimeMillis(),
            )
        )
        searchHistoryDao.trimTo(keepCount = 50)
    }

    override suspend fun deleteSearchHistoryEntry(id: Long) {
        searchHistoryDao.deleteById(id)
    }

    override suspend fun clearSearchHistory(regionId: String) {
        searchHistoryDao.clearForRegion(regionId)
    }

    override suspend fun searchStopsGrouped(regionId: String, query: String, limit: Int): List<StopGroup> =
        regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.searchStopsGrouped(query, limit)
        }.orEmpty()

    override suspend fun searchAddresses(query: String, bbox: BoundingBox?, limit: Int): GeocoderResult =
        addressGeocoder.search(query, bbox, limit)

    override suspend fun loadAllRoutes(regionId: String): List<Route> =
        regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getAllRoutes()
        }.orEmpty()

    override suspend fun loadNearbyStops(
        regionId: String,
        lat: Double,
        lon: Double,
        radiusMeters: Double,
        limit: Int,
    ): List<NearbyStop> = regionDatabaseManager.withRegionDao(regionId) { dao ->
        dao.getNearbyStops(lat, lon, radiusMeters, limit)
    }.orEmpty()

    override suspend fun loadDeparturesForStop(
        regionId: String,
        stopId: String,
        serviceDate: LocalDate,
        nowSec: Int,
        limit: Int,
    ): List<Departure> = regionDatabaseManager.withRegionDao(regionId) { dao ->
        val stop = dao.getStopById(stopId)
        val stopIds = if (stop != null && stop.locationType == 1) {
            val kids = dao.getChildStops(stop.stopId).map { it.stopId }
            if (kids.isNotEmpty()) kids else listOf(stopId)
        } else {
            listOf(stopId)
        }
        dao.getDeparturesForStopGroup(
            stopIds = stopIds,
            dateYyyymmdd = GtfsDate.toInt(serviceDate),
            prevDateYyyymmdd = GtfsDate.toInt(serviceDate.minusDays(1)),
            nowSec = nowSec,
            windowSec = 10_800,
            limit = limit,
        )
    }.orEmpty()

    override suspend fun resolveStopName(regionId: String, rawStopId: String): String? {
        val candidates = StopIdNormalizer.candidateIds(rawStopId)
        if (candidates.isEmpty()) return null
        return regionDatabaseManager.withRegionDao(regionId) { dao ->
            for (candidate in candidates) {
                dao.getStopById(candidate)?.stopName?.takeIf { it.isNotBlank() }?.let { return@withRegionDao it }
            }
            null
        }
    }

    override suspend fun loadRealtimeVehicles(
        regionId: String,
        routeShortNames: Set<String>?,
    ): Result<List<VehiclePosition>> =
        realtimeRegistry.getVehicles(regionId, routeShortNames = routeShortNames, allowEstimatedFallback = true)

    override suspend fun loadTripUpdates(regionId: String): Result<List<TripDelayUpdate>> =
        realtimeRegistry.getTripUpdates(regionId)

    override suspend fun loadServiceAlerts(regionId: String): Result<List<ServiceAlert>> =
        realtimeRegistry.getAlerts(regionId)

    override suspend fun planRoute(query: RouteQuery): RoutingResult =
        routingEngine.planRoute(query)

    override suspend fun preloadRoutingGraph(regionId: String, serviceDate: LocalDate) {
        routingEngine.preload(regionId, serviceDate)
    }

    override suspend fun findAdjacentTransitLeg(
        regionId: String,
        serviceDate: LocalDate,
        leg: ItineraryLeg.TransitLeg,
        direction: Int,
    ): ItineraryLeg.TransitLeg? = findAdjacentTransitLegs(
        regionId = regionId,
        serviceDate = serviceDate,
        leg = leg,
        direction = direction,
        limit = 1,
    ).firstOrNull()

    override suspend fun findAdjacentTransitLegs(
        regionId: String,
        serviceDate: LocalDate,
        leg: ItineraryLeg.TransitLeg,
        direction: Int,
        limit: Int,
    ): List<ItineraryLeg.TransitLeg> = regionDatabaseManager.withRegionDao(regionId) { dao ->
        val matches = dao.findAdjacentTripsForLeg(
            routeId = leg.routeId,
            fromStopId = leg.fromStopId,
            toStopId = leg.toStopId,
            serviceDate = serviceDate,
            currentScheduledDepartureSec = leg.scheduledStartTimeSec,
            currentTripId = leg.tripId,
            direction = direction,
            limit = limit,
        )
        matches.map { match ->
            val boardStop = match.timelineSlice.first()
            val alightStop = match.timelineSlice.last()
            val intermediates = if (match.timelineSlice.size > 2) {
                match.timelineSlice.subList(1, match.timelineSlice.lastIndex).map { mid ->
                    IntermediateStop(
                        stopId = mid.stopId,
                        stopName = mid.stopName,
                        lat = mid.lat,
                        lon = mid.lon,
                        arrivalSec = mid.arrivalSec,
                        departureSec = mid.departureSec,
                        platformCode = mid.platformCode,
                        zoneId = mid.zoneId,
                    )
                }
            } else {
                emptyList()
            }
            val polyline = match.timelineSlice
                .filter { it.lat > 1.0 && it.lon > 1.0 }
                .map { GeoPoint(it.lat, it.lon) }

            leg.copy(
                tripId = match.tripId,
                headsign = match.headsign,
                fromStopId = boardStop.stopId,
                fromStopName = boardStop.stopName,
                fromPlatformCode = boardStop.platformCode,
                toStopId = alightStop.stopId,
                toStopName = alightStop.stopName,
                toPlatformCode = alightStop.platformCode,
                intermediateStopCount = intermediates.size,
                shapeId = match.shapeId,
                startTimeSec = match.departureSec,
                endTimeSec = match.arrivalSec,
                fromLat = boardStop.lat,
                fromLon = boardStop.lon,
                toLat = alightStop.lat,
                toLon = alightStop.lon,
                fromZoneId = boardStop.zoneId ?: leg.fromZoneId,
                toZoneId = alightStop.zoneId ?: leg.toZoneId,
                intermediateStops = intermediates,
                wheelchairAccessible = match.wheelchairAccessible,
                bikesAllowed = match.bikesAllowed,
                scheduledStartTimeSec = match.departureSec,
                scheduledEndTimeSec = match.arrivalSec,
                delaySeconds = null,
                realtimeStatus = RealtimeTripStatus.SCHEDULED,
                transferRisk = TransferRisk.SAFE,
                transferMarginSec = null,
                polylineCoordinates = polyline,
            )
        }
    }.orEmpty()

    override fun observeCommuteWatches(regionId: String): Flow<List<CommuteWatchEntity>> =
        commuteWatchDao?.observeByRegion(regionId) ?: emptyFlow()

    override fun observeAllCommuteWatches(): Flow<List<CommuteWatchEntity>> =
        commuteWatchDao?.observeAll() ?: emptyFlow()

    override suspend fun getAllEnabledCommuteWatches(): List<CommuteWatchEntity> =
        commuteWatchDao?.getAllEnabled().orEmpty()

    override suspend fun upsertCommuteWatch(watch: CommuteWatchEntity) {
        commuteWatchDao?.upsert(watch)
    }

    override suspend fun deleteCommuteWatch(pinnedRouteId: Long) {
        commuteWatchDao?.deleteByRouteId(pinnedRouteId)
    }

    override suspend fun markCommuteWatchNotified(pinnedRouteId: Long, dateIso: String) {
        commuteWatchDao?.updateLastNotified(pinnedRouteId, dateIso)
    }

    override suspend fun getPinnedRouteById(regionId: String, pinnedRouteId: Long): PinnedRoute? =
        pinnedRouteDao.observeByRegion(regionId).first().firstOrNull { it.id == pinnedRouteId }?.toModel()

    override suspend fun loadElevatorOutages(regionId: String): List<ElevatorOutage> {
        val url = regionRegistry.getById(regionId)?.definition?.realtimeSource?.elevatorOutagesUrl
            ?: return emptyList()
        return elevatorOutageProvider?.fetchOutages(url)?.getOrDefault(emptyList()).orEmpty()
    }

    override fun getCarrierApps(regionId: String): List<CarrierAppLink> =
        regionRegistry.getById(regionId)?.definition?.carrierApps.orEmpty()

    override fun getSmsTickets(regionId: String): List<SmsTicketOption> =
        regionRegistry.getById(regionId)?.definition?.smsTickets.orEmpty()

    override fun getTicketPaymentHint(regionId: String): LocalizedName? =
        regionRegistry.getById(regionId)?.definition?.ticketPaymentHint
}
