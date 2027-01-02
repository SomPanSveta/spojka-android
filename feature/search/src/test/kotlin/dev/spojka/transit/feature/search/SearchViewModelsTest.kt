package dev.spojka.transit.feature.search

import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.database.meta.CommuteWatchEntity
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.CountryCode
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.FavoriteStop
import dev.spojka.transit.core.model.GtfsSourceConfig
import dev.spojka.transit.core.model.InstalledRegionInfo
import dev.spojka.transit.core.model.LocalizedName
import dev.spojka.transit.core.model.NearbyStop
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.PinnedShortcut
import dev.spojka.transit.core.model.RegionCapability
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.model.RegionDefinition
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.SearchHistoryEntry
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.network.GeocodedAddress
import dev.spojka.transit.core.network.GeocoderResult
import dev.spojka.transit.core.network.GeocoderSource
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.routing.RouteQuery
import dev.spojka.transit.core.routing.RoutingPreferences
import dev.spojka.transit.core.routing.RoutingResult
import dev.spojka.transit.core.routing.RoutingSource
import dev.spojka.transit.core.routing.TransferRisk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelsTest {

    private val testDispatcher = StandardTestDispatcher()
    private val pragueZone = ZoneId.of("Europe/Prague")
    // 2026-12-30 10:00:00 Europe/Prague
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-30T09:00:00Z"), pragueZone)

    private class FakeSearchRepository : SearchRepository {
        val activeRegionFlow = MutableStateFlow<InstalledRegionInfo?>(
            InstalledRegionInfo(
                regionId = "cz_brno_jmk",
                version = "v1",
                dbPath = "/tmp/region_cz_brno_jmk.db",
                schemaVersion = 1,
                validFrom = 20261201,
                validTo = 20270101, // 2 days left from 2026-12-30 -> EXPIRING_SOON!
                installedAtEpochMs = 1_000L,
                sourceEtag = null,
                sourceLastModified = null,
                sourceContentLength = null,
                dbSha256 = null,
                sizeBytes = 10_000L,
                isActive = true,
            )
        )
        val settingsFlow = MutableStateFlow(AppSettings())
        val favoritesFlow = MutableStateFlow<List<FavoriteStop>>(emptyList())
        val shortcutsFlow = MutableStateFlow(
            listOf(
                PinnedShortcut(1L, ShortcutType.HOME, "Domov", "cz_brno_jmk", "S_HOME", "Bystrc", 49.22, 16.52),
            )
        )
        val pinnedRoutesFlow = MutableStateFlow<List<PinnedRoute>>(emptyList())
        val historyFlow = MutableStateFlow<List<SearchHistoryEntry>>(emptyList())
        val stopNamesById = mutableMapOf(
            "U1664Z1" to "Česká",
            "S1" to "Hlavní nádraží",
        )
        private var nextPinnedRouteId = 1L

        var routeResult: RoutingResult = RoutingResult.NoRouteFound("none", RoutingSource.LOCAL_RAPTOR)
        var routeHandler: ((RouteQuery) -> RoutingResult)? = null
        var adjacentLegHandler: ((ItineraryLeg.TransitLeg, Int) -> ItineraryLeg.TransitLeg?)? = null
        var liveVehicles: List<VehiclePosition> = emptyList()
        var alerts: List<ServiceAlert> = emptyList()
        var elevatorOutages: List<ElevatorOutage> = emptyList()
        val commuteWatchesFlow = MutableStateFlow<List<CommuteWatchEntity>>(emptyList())
        val lastPlannedQueries = mutableListOf<RouteQuery>()
        val preloadedRegions = mutableListOf<Pair<String, LocalDate>>()
        var addressResult: GeocoderResult = GeocoderResult.Success(
            listOf(GeocodedAddress("Náměstí Svobody 1, Brno", lat = 49.1951, lon = 16.6068, source = GeocoderSource.PHOTON))
        )

        val installedRegionIdsFlow = MutableStateFlow(setOf("cz_brno_jmk"))
        var regionDefinitionsOverride: List<RegionDefinition> = emptyList()
        var stopsByRegionHandler: ((regionId: String, query: String) -> List<StopGroup>)? = null
        var nearbyStopsByRegionHandler: ((regionId: String, lat: Double, lon: Double, radiusMeters: Double) -> List<NearbyStop>)? = null
        val switchedRegions = mutableListOf<String>()

        override fun observeActiveRegion(): Flow<InstalledRegionInfo?> = activeRegionFlow
        override fun observeInstalledRegionIds(): Flow<Set<String>> = installedRegionIdsFlow
        override fun getAllRegionDefinitions(): List<RegionDefinition> = regionDefinitionsOverride
        override suspend fun setActiveRegion(regionId: String) {
            switchedRegions.add(regionId)
            val prev = activeRegionFlow.value
            activeRegionFlow.value = (prev ?: InstalledRegionInfo(
                regionId = regionId,
                version = "v1",
                dbPath = "/tmp/region_$regionId.db",
                schemaVersion = 1,
                validFrom = 20261201,
                validTo = 20270501,
                installedAtEpochMs = 1_000L,
                sourceEtag = null,
                sourceLastModified = null,
                sourceContentLength = null,
                dbSha256 = null,
                sizeBytes = 10_000L,
                isActive = true,
            )).copy(regionId = regionId, dbPath = "/tmp/region_$regionId.db", isActive = true)
        }
        override fun observeSettings(): Flow<AppSettings> = settingsFlow
        override fun observeFavorites(regionId: String): Flow<List<FavoriteStop>> = favoritesFlow
        override fun observePinnedShortcuts(): Flow<List<PinnedShortcut>> = shortcutsFlow
        override fun observePinnedRoutes(regionId: String): Flow<List<PinnedRoute>> =
            pinnedRoutesFlow.map { list -> list.filter { it.regionId == regionId } }

        override fun observeIsRoutePinned(regionId: String, originId: String, destId: String): Flow<Boolean> =
            pinnedRoutesFlow.map { list ->
                list.any { it.regionId == regionId && it.originId == originId && it.destId == destId }
            }

        override fun observeSearchHistory(regionId: String): Flow<List<SearchHistoryEntry>> = historyFlow
        override fun getRegionBoundingBox(regionId: String): BoundingBox = BoundingBox(48.61, 15.54, 49.65, 17.65)
        override fun getRegionTimezone(regionId: String): String = "Europe/Prague"

        override suspend fun savePinnedShortcut(
            type: ShortcutType,
            label: String,
            regionId: String,
            stopId: String,
            stopName: String,
            lat: Double,
            lon: Double,
        ) {
            shortcutsFlow.value = shortcutsFlow.value.filterNot { it.type == type } +
                PinnedShortcut(2L, type, label, regionId, stopId, stopName, lat, lon)
        }

        override suspend fun deletePinnedShortcut(type: ShortcutType) {
            shortcutsFlow.value = shortcutsFlow.value.filterNot { it.type == type }
        }

        override suspend fun pinRoute(route: PinnedRoute) {
            val assigned = if (route.id == 0L) route.copy(id = nextPinnedRouteId++) else route
            pinnedRoutesFlow.value = pinnedRoutesFlow.value.filterNot {
                it.regionId == assigned.regionId &&
                    it.originId == assigned.originId &&
                    it.destId == assigned.destId
            } + assigned
        }

        override suspend fun unpinRoute(regionId: String, originId: String, destId: String) {
            pinnedRoutesFlow.value = pinnedRoutesFlow.value.filterNot {
                it.regionId == regionId && it.originId == originId && it.destId == destId
            }
        }

        override suspend fun unpinRouteById(id: Long) {
            pinnedRoutesFlow.value = pinnedRoutesFlow.value.filterNot { it.id == id }
        }

        override suspend fun resolveStopName(regionId: String, rawStopId: String): String? {
            for (candidate in StopIdNormalizer.candidateIds(rawStopId)) {
                stopNamesById[candidate]?.let { return it }
            }
            return null
        }

        override suspend fun recordSearchHistory(regionId: String, queryLabel: String, destStopId: String?, destStopName: String?) {
            historyFlow.value = listOf(SearchHistoryEntry(1L, regionId, queryLabel, destStopId, destStopName, 1_000L))
        }

        override suspend fun deleteSearchHistoryEntry(id: Long) {
            historyFlow.value = historyFlow.value.filterNot { it.id == id }
        }

        override suspend fun clearSearchHistory(regionId: String) {
            historyFlow.value = historyFlow.value.filterNot { it.regionId == regionId }
        }

        override suspend fun searchStopsGrouped(regionId: String, query: String, limit: Int): List<StopGroup> {
            stopsByRegionHandler?.let { return it(regionId, query) }
            val p = Stop("HL", "Hlavní nádraží", "hlavni nadrazi", 49.190, 16.612, locationType = 1)
            val p1 = Stop("HL_1", "Hlavní nádraží", "hlavni nadrazi", 49.190, 16.612, parentStation = "HL", platformCode = "1")
            val p2 = Stop("HL_2", "Hlavní nádraží", "hlavni nadrazi", 49.190, 16.613, parentStation = "HL", platformCode = "2")
            return listOf(StopGroup(p, listOf(p1, p2)))
        }

        override suspend fun searchAddresses(query: String, bbox: BoundingBox?, limit: Int): GeocoderResult = addressResult

        override suspend fun loadAllRoutes(regionId: String): List<Route> = listOf(
            Route("R1", "99", "1", "Řečkovice - Bystrc", RouteType.TRAM),
            Route("R12", "99", "12", "Technologický park - Komárov", RouteType.TRAM),
        )

        var nearbyStopsResult: List<NearbyStop> = listOf(
            NearbyStop(Stop("S_CESKA", "Česká", "ceska", 49.1976, 16.6056), distanceMeters = 180.0),
        )

        override suspend fun loadNearbyStops(
            regionId: String,
            lat: Double,
            lon: Double,
            radiusMeters: Double,
            limit: Int,
        ): List<NearbyStop> = nearbyStopsByRegionHandler?.invoke(regionId, lat, lon, radiusMeters) ?: nearbyStopsResult

        override suspend fun loadDeparturesForStop(
            regionId: String,
            stopId: String,
            serviceDate: LocalDate,
            nowSec: Int,
            limit: Int,
        ): List<Departure> = listOf(
            Departure("T1", "R1", "1", RouteType.TRAM, headsign = "Bystrc", stopId = stopId, scheduledDepartureSec = nowSec + 240, serviceDate = 20261230, effectiveTimeSec = nowSec + 240)
        )

        override suspend fun loadRealtimeVehicles(regionId: String, routeShortNames: Set<String>?) =
            Result.success(liveVehicles)

        var adjacentLegsProvider: ((ItineraryLeg.TransitLeg, Int, Int) -> List<ItineraryLeg.TransitLeg>)? = null

        override suspend fun findAdjacentTransitLegs(
            regionId: String,
            serviceDate: LocalDate,
            leg: ItineraryLeg.TransitLeg,
            direction: Int,
            limit: Int,
        ): List<ItineraryLeg.TransitLeg> =
            adjacentLegsProvider?.invoke(leg, direction, limit)
                ?: super.findAdjacentTransitLegs(regionId, serviceDate, leg, direction, limit)

        override suspend fun loadServiceAlerts(regionId: String) = Result.success(alerts)
        override suspend fun loadElevatorOutages(regionId: String): List<ElevatorOutage> = elevatorOutages
        override fun observeCommuteWatches(regionId: String): Flow<List<CommuteWatchEntity>> =
            commuteWatchesFlow.map { list -> list.filter { it.regionId == regionId } }
        override suspend fun getAllEnabledCommuteWatches(): List<CommuteWatchEntity> =
            commuteWatchesFlow.value.filter { it.enabled }
        override suspend fun upsertCommuteWatch(watch: CommuteWatchEntity) {
            commuteWatchesFlow.value = commuteWatchesFlow.value.filterNot { it.pinnedRouteId == watch.pinnedRouteId } + watch
        }
        override suspend fun deleteCommuteWatch(pinnedRouteId: Long) {
            commuteWatchesFlow.value = commuteWatchesFlow.value.filterNot { it.pinnedRouteId == pinnedRouteId }
        }
        override suspend fun planRoute(query: RouteQuery): RoutingResult {
            lastPlannedQueries.add(query)
            return routeHandler?.invoke(query) ?: routeResult
        }
        override suspend fun preloadRoutingGraph(regionId: String, serviceDate: LocalDate) {
            preloadedRegions.add(regionId to serviceDate)
        }

        override suspend fun findAdjacentTransitLeg(
            regionId: String,
            serviceDate: LocalDate,
            leg: ItineraryLeg.TransitLeg,
            direction: Int,
        ): ItineraryLeg.TransitLeg? = adjacentLegHandler?.invoke(leg, direction)
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `HomeSearchViewModel swaps places, applies time presets, computes nearby compass, and runs 1-tap Home shortcut`() = runTest {
        val repo = FakeSearchRepository()
        val locProvider = object : UserLocationProvider {
            override suspend fun getLastKnownLocation(): LocationSnapshot = LocationSnapshot(49.1960, 16.6056)
        }
        val vm = HomeSearchViewModel(repo, locProvider, fixedClock, pragueZone)
        advanceUntilIdle()

        // Active region expiring in 2 days triggers EXPIRING_SOON banner
        assertEquals(RegionDataStatus.EXPIRING_SOON, vm.uiState.value.expiryAssessment?.status)

        // Nearby stop is due North ("S") at 180 m
        assertEquals(1, vm.uiState.value.nearbyStops.size)
        assertEquals(180, vm.uiState.value.nearbyStops[0].distanceMeters)
        assertEquals("S", vm.uiState.value.nearbyStops[0].compassLabel)

        // Time presets +15m, +30m, tomorrow morning
        vm.applyQuickTimePlusMinutes(15)
        assertEquals(10 * 3600 + 15 * 60, vm.uiState.value.timeSelection.timeSec)
        vm.applyQuickTimePlusMinutes(30)
        assertEquals(10 * 3600 + 45 * 60, vm.uiState.value.timeSelection.timeSec)
        vm.applyTomorrowMorning()
        assertEquals(LocalDate.of(2026, 12, 31), vm.uiState.value.timeSelection.serviceDate)
        assertEquals(7 * 3600 + 30 * 60, vm.uiState.value.timeSelection.timeSec)

        // Swap origin & destination
        vm.openPlacePicker(PlacePickerTarget.ORIGIN)
        vm.onPlaceSelected(RoutePlace.StopPlace("A", "Stop A", 49.19, 16.61))
        vm.openPlacePicker(PlacePickerTarget.DESTINATION)
        vm.onPlaceSelected(RoutePlace.StopPlace("B", "Stop B", 49.20, 16.62))
        vm.swapOriginAndDestination()
        assertEquals("Stop B", vm.uiState.value.origin?.displayLabel())
        assertEquals("Stop A", vm.uiState.value.destination?.displayLabel())

        // 1-tap Home shortcut immediately produces RouteQuery from GPS (label = null for localized UI) -> Bystrc
        val homeQuery = vm.triggerPinnedShortcut(ShortcutType.HOME)
        advanceUntilIdle()
        assertNotNull(homeQuery)
        assertEquals("Bystrc", homeQuery!!.destination.displayLabel())
        val originCoord = homeQuery.origin as RoutePlace.CoordinatePlace
        assertEquals(null, originCoord.label)
        assertEquals("Moje poloha", originCoord.displayLabel("Moje poloha"))

        // Mode chip toggle: deselecting BUS from all-modes keeps TRAM/TROLLEYBUS/SUBWAY/RAIL, re-selecting restores emptySet()
        vm.toggleRouteType(RouteType.BUS)
        assertEquals(
            setOf(RouteType.TRAM, RouteType.TROLLEYBUS, RouteType.SUBWAY, RouteType.RAIL),
            vm.uiState.value.preferences.allowedRouteTypes,
        )
        vm.toggleRouteType(RouteType.BUS)
        assertEquals(emptySet<RouteType>(), vm.uiState.value.preferences.allowedRouteTypes)

        vm.toggleRouteType(RouteType.SUBWAY)
        assertEquals(
            setOf(RouteType.TRAM, RouteType.TROLLEYBUS, RouteType.BUS, RouteType.RAIL),
            vm.uiState.value.preferences.allowedRouteTypes,
        )
        vm.toggleRouteType(RouteType.SUBWAY)
        assertEquals(emptySet<RouteType>(), vm.uiState.value.preferences.allowedRouteTypes)
    }

    @Test
    fun `PlaceSearchViewModel combines grouped stops, OSM addresses, and matching lines`() = runTest {
        val repo = FakeSearchRepository()
        val vm = PlaceSearchViewModel(repo, debounceMs = 0L)

        vm.onQueryChanged("cz_brno_jmk", "12")
        advanceUntilIdle()
        assertEquals(listOf("12"), vm.uiState.value.matchingRoutes.map { it.shortName })

        vm.onQueryChanged("cz_brno_jmk", "hlavni")
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.stopGroups.size)
        assertEquals(2, vm.uiState.value.stopGroups[0].platforms.size)
        assertEquals(1, vm.uiState.value.addresses.size)

        vm.toggleStopGroupExpanded("HL")
        assertTrue("HL" in vm.uiState.value.expandedStopGroupKeys)
    }

    @Test
    fun `ConnectionResultsViewModel overlays live delays and detects at-risk missed transfer`() = runTest {
        val repo = FakeSearchRepository()
        val leg1 = ItineraryLeg.TransitLeg(
            tripId = "T1",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            headsign = "Česká",
            fromStopId = "S1",
            fromStopName = "Hlavní nádraží",
            toStopId = "S2",
            toStopName = "Česká",
            startTimeSec = 36_000,
            endTimeSec = 36_300, // 10:05
        )
        val transfer = ItineraryLeg.TransferLeg(
            fromStopId = "S2",
            toStopId = "S2",
            distanceMeters = 50,
            startTimeSec = 36_300,
            endTimeSec = 36_360, // 1 min walk
            waitDurationSec = 180,
        )
        val leg2 = ItineraryLeg.TransitLeg(
            tripId = "T2",
            routeId = "R67",
            routeShortName = "67",
            routeType = RouteType.BUS,
            headsign = "Avion",
            fromStopId = "S2",
            fromStopName = "Česká",
            toStopId = "S3",
            toStopName = "Avion",
            startTimeSec = 36_540, // 10:09
            endTimeSec = 37_200,
        )
        val baseItinerary = Itinerary(
            legs = listOf(leg1, transfer, leg2),
            departureTimeSec = 36_000,
            arrivalTimeSec = 37_200,
            totalWalkMeters = 50,
            transferCount = 1,
            source = RoutingSource.LOCAL_RAPTOR,
        )

        repo.routeResult = RoutingResult.Success(listOf(baseItinerary), RoutingSource.LOCAL_RAPTOR, 12L)
        // T1 is delayed by +5 min (300s) -> arrives at 10:10, missing T2 at 10:09!
        repo.liveVehicles = listOf(
            VehiclePosition(
                vehicleId = "V1",
                regionId = "cz_brno_jmk",
                routeShortName = "1",
                tripId = "T1",
                lat = 49.19,
                lon = 16.61,
                delaySeconds = 300,
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 1_000L,
            )
        )
        repo.alerts = listOf(
            ServiceAlert("A1", "cz_brno_jmk", "Výluka 1", "Odklon", affectedRouteShortNames = listOf("1")),
            ServiceAlert("A2", "cz_brno_jmk", "Nesouvisející", "Info", affectedRouteShortNames = listOf("84")),
        )

        val vm = ConnectionResultsViewModel(repo)
        val query = RouteQuery(
            regionId = "cz_brno_jmk",
            origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.19, 16.61),
            destination = RoutePlace.StopPlace("S3", "Avion", 49.15, 16.63),
            serviceDate = LocalDate.of(2026, 12, 30),
            departureTimeSec = 36_000,
        )
        vm.search(query)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, state.itineraries.size)
        val overlaid = state.itineraries.first()
        assertTrue("Delayed leg 1 must flag hasAtRiskTransfer", overlaid.hasAtRiskTransfer)
        assertEquals(TransferRisk.MISSED, overlaid.transitLegs[1].transferRisk)
        assertEquals(listOf("A1"), state.relevantAlerts.map { it.id })
    }

    @Test
    fun `HomeSearchViewModel setCustomDateTime updates date, time, and arriveBy mode in launched RouteQuery`() = runTest {
        val repo = FakeSearchRepository()
        val locProvider = object : UserLocationProvider {
            override suspend fun getLastKnownLocation(): LocationSnapshot? = null
        }
        val vm = HomeSearchViewModel(repo, locProvider, fixedClock, pragueZone)
        advanceUntilIdle()

        val targetDate = LocalDate.of(2027, 1, 15)
        val timeSec = 14 * 3600 + 45 * 60 // 14:45
        vm.setCustomDateTime(SearchTimeMode.ARRIVE_BY, targetDate, timeSec)

        assertEquals(SearchTimeMode.ARRIVE_BY, vm.uiState.value.timeSelection.mode)
        assertEquals(targetDate, vm.uiState.value.timeSelection.serviceDate)
        assertEquals(timeSec, vm.uiState.value.timeSelection.timeSec)

        vm.prefillOrigin(RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.190, 16.612))
        vm.prefillDestination(RoutePlace.StopPlace("U1664Z1", "Česká", 49.1976, 16.6056))
        val query = vm.launchSearch()
        advanceUntilIdle()

        assertNotNull(query)
        assertEquals(targetDate, query!!.serviceDate)
        assertEquals(timeSec, query.departureTimeSec)
        assertTrue(query.isArriveBy)

        // NOW passed into setCustomDateTime normalizes to DEPART_AT and clamps bounds
        vm.setCustomDateTime(SearchTimeMode.NOW, targetDate, 99_999)
        assertEquals(SearchTimeMode.DEPART_AT, vm.uiState.value.timeSelection.mode)
        assertEquals(86_399, vm.uiState.value.timeSelection.timeSec)
    }

    @Test
    fun `Pinned routes can be toggled in ConnectionResultsViewModel and 1-tap launched from HomeSearchViewModel`() = runTest {
        val repo = FakeSearchRepository()
        val locProvider = object : UserLocationProvider {
            override suspend fun getLastKnownLocation(): LocationSnapshot? = null
        }
        val homeVm = HomeSearchViewModel(repo, locProvider, fixedClock, pragueZone)
        val resultsVm = ConnectionResultsViewModel(repo)
        advanceUntilIdle()

        val query = RouteQuery(
            regionId = "cz_brno_jmk",
            origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.190, 16.612),
            destination = RoutePlace.StopPlace("U1664Z1", "Česká", 49.1976, 16.6056),
            serviceDate = LocalDate.of(2026, 12, 30),
            departureTimeSec = 36_000,
        )
        resultsVm.search(query)
        advanceUntilIdle()
        assertFalse(resultsVm.uiState.value.isRoutePinned)

        // Pin route from results top bar
        resultsVm.togglePinCurrentRoute()
        advanceUntilIdle()
        assertTrue(resultsVm.uiState.value.isRoutePinned)
        assertEquals(1, homeVm.uiState.value.pinnedRoutes.size)

        // 1-tap launch pinned route from HomeSearchScreen
        val pinned = homeVm.uiState.value.pinnedRoutes.first()
        val launched = homeVm.launchPinnedRoute(pinned)
        advanceUntilIdle()
        assertNotNull(launched)
        assertEquals("Hlavní nádraží", launched!!.origin.displayLabel())
        assertEquals("Česká", launched.destination.displayLabel())

        // Unpin route via toggle
        resultsVm.togglePinCurrentRoute()
        advanceUntilIdle()
        assertFalse(resultsVm.uiState.value.isRoutePinned)
        assertTrue(homeVm.uiState.value.pinnedRoutes.isEmpty())
    }

    @Test
    fun `ConnectionResultsViewModel resolves live vehicle lastStopId with KORDIS normalization for detail banner`() = runTest {
        val repo = FakeSearchRepository()
        val leg = ItineraryLeg.TransitLeg(
            tripId = "T_LIVE_1",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            headsign = "Bystrc",
            fromStopId = "S1",
            fromStopName = "Hlavní nádraží",
            toStopId = "S9",
            toStopName = "Bystrc",
            startTimeSec = 36_000,
            endTimeSec = 37_200,
        )
        val itinerary = Itinerary(
            legs = listOf(leg),
            departureTimeSec = 36_000,
            arrivalTimeSec = 37_200,
            totalWalkMeters = 0,
            transferCount = 0,
            source = RoutingSource.LOCAL_RAPTOR,
        )
        repo.routeResult = RoutingResult.Success(listOf(itinerary), RoutingSource.LOCAL_RAPTOR, 5L)
        repo.liveVehicles = listOf(
            VehiclePosition(
                vehicleId = "V100",
                regionId = "cz_brno_jmk",
                routeShortName = "1",
                tripId = "T_LIVE_1",
                lat = 49.1976,
                lon = 16.6056,
                delaySeconds = 120,
                lastStopId = "U01664Z01", // Zero-padded KORDIS stop ID -> normalizes to U1664Z1 ("Česká")
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 1_000L,
            )
        )

        val vm = ConnectionResultsViewModel(repo)
        vm.search(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.190, 16.612),
                destination = RoutePlace.StopPlace("S9", "Bystrc", 49.220, 16.520),
                serviceDate = LocalDate.of(2026, 12, 30),
                departureTimeSec = 36_000,
            )
        )
        advanceUntilIdle()

        vm.selectItinerary(vm.uiState.value.itineraries.first())
        advanceUntilIdle()

        val banner = vm.uiState.value.liveVehicleStopsByTripId["T_LIVE_1"]
        assertNotNull(banner)
        assertEquals("Česká", banner!!.stopName)
        assertEquals(2, banner.delayMinutes)
        assertTrue(banner.isLiveGps)
    }

    @Test
    fun `HomeSearchViewModel eagerly preloads routing graph when active region loads`() = runTest {
        val repo = FakeSearchRepository()
        val vm = HomeSearchViewModel(
            repository = repo,
            locationProvider = object : UserLocationProvider {
                override suspend fun getLastKnownLocation(): LocationSnapshot? = null
            },
            clock = fixedClock,
            defaultZoneId = pragueZone,
        )
        advanceUntilIdle()

        assertEquals(listOf("cz_brno_jmk" to LocalDate.of(2026, 12, 30)), repo.preloadedRegions)
    }

    @Test
    fun `ConnectionResultsViewModel infinite scroll appends later and prepends earlier without duplicates`() = runTest {
        val repo = FakeSearchRepository()
        fun mkItinerary(tripId: String, depSec: Int, arrSec: Int, dateIso: String = "2026-12-30"): Itinerary =
            Itinerary(
                legs = listOf(
                    ItineraryLeg.TransitLeg(
                        tripId = tripId,
                        routeId = "R1",
                        routeShortName = "1",
                        routeType = RouteType.TRAM,
                        headsign = "Bystrc",
                        fromStopId = "S1",
                        fromStopName = "Hlavní nádraží",
                        toStopId = "S9",
                        toStopName = "Bystrc",
                        startTimeSec = depSec,
                        endTimeSec = arrSec,
                    )
                ),
                departureTimeSec = depSec,
                arrivalTimeSec = arrSec,
                totalWalkMeters = 0,
                transferCount = 0,
                source = RoutingSource.LOCAL_RAPTOR,
                serviceDateIso = dateIso,
            )

        val tEarlier = mkItinerary("T_0930", 34_200, 35_400) // 09:30
        val tBase1 = mkItinerary("T_1000", 36_000, 37_200)   // 10:00
        val tBase2 = mkItinerary("T_1015", 36_900, 38_100)   // 10:15
        val tLater = mkItinerary("T_1030", 37_800, 39_000)   // 10:30

        repo.routeHandler = { q ->
            when {
                q.departureTimeSec < 36_000 ->
                    RoutingResult.Success(listOf(tEarlier, tBase1), RoutingSource.LOCAL_RAPTOR, 5L)
                q.departureTimeSec == 36_000 ->
                    RoutingResult.Success(listOf(tBase1, tBase2), RoutingSource.LOCAL_RAPTOR, 5L)
                q.departureTimeSec in 36_901..37_800 ->
                    RoutingResult.Success(listOf(tBase2, tLater), RoutingSource.LOCAL_RAPTOR, 5L)
                else ->
                    RoutingResult.NoRouteFound("no more", RoutingSource.LOCAL_RAPTOR)
            }
        }

        val vm = ConnectionResultsViewModel(repo)
        vm.search(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.190, 16.612),
                destination = RoutePlace.StopPlace("S9", "Bystrc", 49.220, 16.520),
                serviceDate = LocalDate.of(2026, 12, 30),
                departureTimeSec = 36_000,
            )
        )
        advanceUntilIdle()
        assertEquals(listOf(36_000, 36_900), vm.uiState.value.itineraries.map { it.departureTimeSec })
        assertTrue(vm.uiState.value.hasMoreLater)
        assertTrue(vm.uiState.value.hasMoreEarlier)

        // Scroll bottom -> loadLater appends T_1030 without duplicating T_1015
        vm.loadLater()
        advanceUntilIdle()
        assertEquals(listOf(36_000, 36_900, 37_800), vm.uiState.value.itineraries.map { it.departureTimeSec })
        assertFalse(vm.uiState.value.isLoadingLater)

        // Next loadLater beyond available trips marks hasMoreLater = false
        vm.loadLater()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.hasMoreLater)
        assertEquals(3, vm.uiState.value.itineraries.size)

        // Pull top -> loadEarlier prepends T_0930 chronologically without duplicating T_1000
        vm.loadEarlier()
        advanceUntilIdle()
        assertEquals(listOf(34_200, 36_000, 36_900, 37_800), vm.uiState.value.itineraries.map { it.departureTimeSec })
        assertFalse(vm.uiState.value.isLoadingEarlier)
    }

    @Test
    fun `ConnectionResultsViewModel shifts individual transfer legs independently and reports boundary notice`() = runTest {
        val repo = FakeSearchRepository()
        val leg1 = ItineraryLeg.TransitLeg(
            tripId = "L1_0800",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            headsign = "Česká",
            fromStopId = "S1",
            fromStopName = "Hlavní nádraží",
            toStopId = "S2",
            toStopName = "Česká",
            startTimeSec = 28_800,
            endTimeSec = 29_100,
        )
        val leg2 = ItineraryLeg.TransitLeg(
            tripId = "L2_0810",
            routeId = "R67",
            routeShortName = "67",
            routeType = RouteType.BUS,
            headsign = "Avion",
            fromStopId = "S2",
            fromStopName = "Česká",
            toStopId = "S3",
            toStopName = "Avion",
            startTimeSec = 29_400,
            endTimeSec = 30_300,
        )
        val itinerary = Itinerary(
            legs = listOf(leg1, leg2),
            departureTimeSec = 28_800,
            arrivalTimeSec = 30_300,
            totalWalkMeters = 0,
            transferCount = 1,
            source = RoutingSource.LOCAL_RAPTOR,
            serviceDateIso = "2026-12-30",
        )
        repo.routeResult = RoutingResult.Success(listOf(itinerary), RoutingSource.LOCAL_RAPTOR, 4L)
        repo.adjacentLegHandler = { leg, dir ->
            when {
                leg.tripId == "L2_0810" && dir > 0 -> leg.copy(
                    tripId = "L2_0825",
                    startTimeSec = 30_300,
                    endTimeSec = 31_200,
                    scheduledStartTimeSec = 30_300,
                    scheduledEndTimeSec = 31_200,
                )
                leg.tripId == "L1_0800" && dir < 0 -> null // no earlier trip on line 1
                else -> null
            }
        }

        val vm = ConnectionResultsViewModel(repo)
        vm.search(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.190, 16.612),
                destination = RoutePlace.StopPlace("S3", "Avion", 49.160, 16.630),
                serviceDate = LocalDate.of(2026, 12, 30),
                departureTimeSec = 28_800,
            )
        )
        advanceUntilIdle()
        vm.selectItinerary(vm.uiState.value.itineraries.first())
        advanceUntilIdle()

        // Swipe leg 2 to next departure (+1): leg 1 stays L1_0800, leg 2 becomes L2_0825
        vm.shiftTransitLeg(legIndex = 1, direction = +1)
        advanceUntilIdle()
        val updated = vm.uiState.value.selectedItinerary!!
        assertEquals("L1_0800", (updated.legs[0] as ItineraryLeg.TransitLeg).tripId)
        assertEquals("L2_0825", (updated.legs[1] as ItineraryLeg.TransitLeg).tripId)
        assertEquals(31_200, updated.arrivalTimeSec)
        assertEquals(null, vm.uiState.value.legShiftNotice)

        // Swipe leg 1 earlier (-1) when no earlier trip exists -> shows notice without mutating itinerary
        vm.shiftTransitLeg(legIndex = 0, direction = -1)
        advanceUntilIdle()
        assertEquals("L1_0800", (vm.uiState.value.selectedItinerary!!.legs[0] as ItineraryLeg.TransitLeg).tripId)
        assertEquals(LegShiftNotice(0, "1", LegShiftDirection.EARLIER), vm.uiState.value.legShiftNotice)
    }

    @Test
    fun `ConnectionResultsViewModel findAlternativeFor searches after disrupted departure, avoids it, and returns to results`() = runTest {
        val repo = FakeSearchRepository()
        // fixedClock is 2026-12-30 10:00:00 Europe/Prague (36_000s)
        val disrupted = Itinerary(
            legs = listOf(
                ItineraryLeg.TransitLeg(
                    tripId = "T_CANCELED",
                    routeId = "R1",
                    routeShortName = "1",
                    routeType = RouteType.TRAM,
                    headsign = "Bystrc",
                    fromStopId = "S1",
                    fromStopName = "Hlavní nádraží",
                    toStopId = "S9",
                    toStopName = "Bystrc",
                    startTimeSec = 36_300, // 10:05
                    endTimeSec = 37_500,
                )
            ),
            departureTimeSec = 36_300,
            arrivalTimeSec = 37_500,
            totalWalkMeters = 0,
            transferCount = 0,
            source = RoutingSource.LOCAL_RAPTOR,
            serviceDateIso = "2026-12-30",
            hasCanceledLeg = true,
        )
        val alternative = Itinerary(
            legs = listOf(
                ItineraryLeg.TransitLeg(
                    tripId = "T_ALT",
                    routeId = "R1",
                    routeShortName = "1",
                    routeType = RouteType.TRAM,
                    headsign = "Bystrc",
                    fromStopId = "S1",
                    fromStopName = "Hlavní nádraží",
                    toStopId = "S9",
                    toStopName = "Bystrc",
                    startTimeSec = 36_900, // 10:15
                    endTimeSec = 38_100,
                )
            ),
            departureTimeSec = 36_900,
            arrivalTimeSec = 38_100,
            totalWalkMeters = 0,
            transferCount = 0,
            source = RoutingSource.LOCAL_RAPTOR,
            serviceDateIso = "2026-12-30",
        )
        repo.routeHandler = { q ->
            if (q.departureTimeSec >= 36_360) {
                // Even if router still returns disrupted + alternative, disrupted must be excluded
                RoutingResult.Success(listOf(disrupted, alternative), RoutingSource.LOCAL_RAPTOR, 4L)
            } else {
                RoutingResult.Success(listOf(disrupted), RoutingSource.LOCAL_RAPTOR, 4L)
            }
        }
        repo.elevatorOutages = listOf(
            ElevatorOutage("el1", "Hlavní nádraží", "Výtah mimo provoz"),
            ElevatorOutage("el2", "Smíchovské nádraží", "Porucha"),
        )

        val vm = ConnectionResultsViewModel(repo, clock = fixedClock)
        vm.search(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.190, 16.612),
                destination = RoutePlace.StopPlace("S9", "Bystrc", 49.220, 16.520),
                serviceDate = LocalDate.of(2026, 12, 30),
                departureTimeSec = 36_000,
            )
        )
        advanceUntilIdle()
        vm.selectItinerary(vm.uiState.value.itineraries.first())
        advanceUntilIdle()

        // Elevator outage matching stop on itinerary loaded on detail open
        assertEquals(listOf("el1"), vm.uiState.value.relevantElevatorOutages.map { it.id })

        // Trigger 1-tap findAlternativeFor from detail screen
        vm.findAlternativeFor(disrupted)
        advanceUntilIdle()

        // Switches back to results list (selectedItinerary cleared) and starts at max(36_000, 36_300 + 60) = 36_360
        assertEquals(null, vm.uiState.value.selectedItinerary)
        assertEquals(36_360, repo.lastPlannedQueries.last().departureTimeSec)
        assertFalse(repo.lastPlannedQueries.last().isArriveBy)
        assertEquals(listOf("T_ALT"), vm.uiState.value.itineraries.map { it.transitLegs.first().tripId })

        // When disrupted departure is in the past (09:50 = 35_400), max(nowSec=36_000, 35_460) = 36_000
        val pastDisrupted = disrupted.copy(departureTimeSec = 35_400)
        vm.findAlternativeFor(pastDisrupted)
        advanceUntilIdle()
        assertEquals(36_000, repo.lastPlannedQueries.last().departureTimeSec)
    }

    @Test
    fun `HomeSearchViewModel toggles 1-tap wheelchair chip and saves Commute Watch with schedule sync`() = runTest {
        val repo = FakeSearchRepository()
        val syncSignals = mutableListOf<Boolean>()
        val vm = HomeSearchViewModel(
            repository = repo,
            locationProvider = object : UserLocationProvider {
                override suspend fun getLastKnownLocation(): LocationSnapshot? = null
            },
            clock = fixedClock,
            defaultZoneId = pragueZone,
            onSyncCommuteWatchSchedule = { syncSignals.add(it) },
        )
        advanceUntilIdle()

        // 1-tap wheelchair chip toggles preferences.wheelchairOnly directly
        assertFalse(vm.uiState.value.preferences.wheelchairOnly)
        vm.toggleWheelchairOnly()
        assertTrue(vm.uiState.value.preferences.wheelchairOnly)
        vm.toggleWheelchairOnly()
        assertFalse(vm.uiState.value.preferences.wheelchairOnly)

        // 1-tap bikes chip toggles preferences.bikesOnly & uiState.bikesOnly directly
        assertFalse(vm.uiState.value.preferences.bikesOnly)
        assertFalse(vm.uiState.value.bikesOnly)
        vm.toggleBikesOnly()
        assertTrue(vm.uiState.value.preferences.bikesOnly)
        assertTrue(vm.uiState.value.bikesOnly)
        vm.toggleBikesOnly()
        assertFalse(vm.uiState.value.preferences.bikesOnly)
        assertFalse(vm.uiState.value.bikesOnly)

        // Pin a route and save a Commute Watch -> updates state and signals scheduler(true)
        val pinned = PinnedRoute(
            id = 7L,
            regionId = "cz_brno_jmk",
            originType = PinnedRouteMapper.TYPE_STOP,
            originId = "S1",
            originLabel = "Hlavní nádraží",
            originLat = 49.19,
            originLon = 16.61,
            destType = PinnedRouteMapper.TYPE_STOP,
            destId = "S2",
            destLabel = "Česká",
            destLat = 49.197,
            destLon = 16.605,
        )
        repo.pinRoute(pinned)
        advanceUntilIdle()

        vm.saveCommuteWatch(
            route = pinned,
            enabled = true,
            departureMinutesOfDay = 450,
            daysOfWeekMask = CommuteWatchEvaluator.WEEKDAYS_MASK,
            delayThresholdMinutes = 4,
        )
        advanceUntilIdle()

        val saved = vm.uiState.value.commuteWatchesByRouteId[7L]
        assertNotNull(saved)
        assertTrue(saved!!.enabled)
        assertEquals(450, saved.departureMinutesOfDay)
        assertEquals(listOf(true), syncSignals)

        // Disable watch -> signals scheduler(false)
        vm.saveCommuteWatch(
            route = pinned,
            enabled = false,
            departureMinutesOfDay = 450,
            daysOfWeekMask = CommuteWatchEvaluator.WEEKDAYS_MASK,
            delayThresholdMinutes = 8,
        )
        advanceUntilIdle()
        assertEquals(listOf(true, false), syncSignals)
    }

    @Test
    fun `ConnectionResultsViewModel preloads leg carousel and switches departures immediately`() = runTest {
        val repo = FakeSearchRepository()
        val legEarlier = ItineraryLeg.TransitLeg(
            tripId = "T2_PREV",
            routeId = "R67",
            routeShortName = "67",
            routeType = RouteType.BUS,
            headsign = "Avion",
            fromStopId = "S2",
            fromStopName = "Česká",
            toStopId = "S3",
            toStopName = "Avion",
            startTimeSec = 36_240,
            endTimeSec = 36_900,
            scheduledStartTimeSec = 36_240,
            scheduledEndTimeSec = 36_900,
        )
        val legCurrent = legEarlier.copy(
            tripId = "T2_CUR",
            startTimeSec = 36_600,
            endTimeSec = 37_260,
            scheduledStartTimeSec = 36_600,
            scheduledEndTimeSec = 37_260,
        )
        val legLater = legEarlier.copy(
            tripId = "T2_NEXT",
            startTimeSec = 37_200,
            endTimeSec = 37_860,
            scheduledStartTimeSec = 37_200,
            scheduledEndTimeSec = 37_860,
        )
        val leg1 = ItineraryLeg.TransitLeg(
            tripId = "T1",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            headsign = "Česká",
            fromStopId = "S1",
            fromStopName = "Hlavní nádraží",
            toStopId = "S2",
            toStopName = "Česká",
            startTimeSec = 36_000,
            endTimeSec = 36_300,
            scheduledStartTimeSec = 36_000,
            scheduledEndTimeSec = 36_300,
        )
        val itinerary = Itinerary(
            legs = listOf(leg1, legCurrent),
            departureTimeSec = 36_000,
            arrivalTimeSec = 37_260,
            totalWalkMeters = 0,
            transferCount = 1,
            source = RoutingSource.LOCAL_RAPTOR,
        )
        repo.routeResult = RoutingResult.Success(listOf(itinerary), RoutingSource.LOCAL_RAPTOR, 5L)
        repo.adjacentLegsProvider = { anchor, direction, _ ->
            if (anchor.routeId != "R67") {
                emptyList()
            } else if (direction < 0) {
                listOf(legEarlier).filter { it.scheduledStartTimeSec < anchor.scheduledStartTimeSec }
            } else {
                listOf(legLater).filter { it.scheduledStartTimeSec > anchor.scheduledStartTimeSec }
            }
        }

        val vm = ConnectionResultsViewModel(repo)
        val query = RouteQuery(
            regionId = "cz_brno_jmk",
            origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.19, 16.61),
            destination = RoutePlace.StopPlace("S3", "Avion", 49.15, 16.63),
            serviceDate = LocalDate.of(2026, 12, 30),
            departureTimeSec = 36_000,
        )
        vm.search(query)
        advanceUntilIdle()

        vm.selectItinerary(itinerary)
        advanceUntilIdle()

        val carousel = vm.uiState.value.legCarouselOptions[1].orEmpty()
        assertEquals(listOf("T2_PREV", "T2_CUR", "T2_NEXT"), carousel.map { it.tripId })

        vm.selectTransitLegFromCarousel(legIndex = 1, replacementLeg = legLater)
        val updated = vm.uiState.value.selectedItinerary!!
        assertEquals("T2_NEXT", (updated.legs[1] as ItineraryLeg.TransitLeg).tripId)
        assertEquals(37_860, updated.arrivalTimeSec)
        assertEquals(TransferRisk.SAFE, (updated.legs[1] as ItineraryLeg.TransitLeg).transferRisk)
    }

    @Test
    fun `HomeSearchViewModel saves and routes address-based Domov shortcut as CoordinatePlace`() = runTest {
        val repo = FakeSearchRepository()
        val locProvider = object : UserLocationProvider {
            override suspend fun getLastKnownLocation(): LocationSnapshot = LocationSnapshot(49.190, 16.612)
        }
        val vm = HomeSearchViewModel(repo, locProvider, fixedClock, pragueZone)
        advanceUntilIdle()

        vm.openPlacePicker(PlacePickerTarget.SHORTCUT_HOME)
        vm.onPlaceSelected(
            RoutePlace.CoordinatePlace(
                lat = 49.1726612,
                lon = 16.6846889,
                label = "Ponětovická, Brno",
            )
        )
        advanceUntilIdle()

        val savedHome = vm.uiState.value.homeShortcut
        assertNotNull(savedHome)
        assertEquals("Ponětovická, Brno", savedHome!!.stopName)
        assertTrue(savedHome.stopId.startsWith("coord_"))

        val launched = vm.triggerPinnedShortcut(ShortcutType.HOME)
        assertNotNull(launched)
        val destCoord = launched!!.destination as? RoutePlace.CoordinatePlace
        assertNotNull("Address shortcut must route as CoordinatePlace, not StopPlace", destCoord)
        assertEquals("Ponětovická, Brno", destCoord!!.label)
        assertEquals(49.1726612, destCoord.lat, 1e-6)
        assertEquals(16.6846889, destCoord.lon, 1e-6)
    }

    @Test
    fun `HomeSearchViewModel computes Domov and Praca live shortcut previews with realtime overlay and skips when within 140m`() = runTest {
        val repo = FakeSearchRepository()
        // fixedClock = 2026-12-30 10:00:00 Europe/Prague (nowSec = 36_000)
        // User at Hlavni nadrazi (49.190, 16.612)
        val locProvider = object : UserLocationProvider {
            override suspend fun getLastKnownLocation(): LocationSnapshot = LocationSnapshot(49.1900, 16.6120)
        }
        repo.shortcutsFlow.value = listOf(
            PinnedShortcut(1L, ShortcutType.HOME, "Domov", "cz_brno_jmk", "S_HOME", "Bystrc", 49.2200, 16.5200),
            PinnedShortcut(2L, ShortcutType.WORK, "Práca", "cz_brno_jmk", "coord_49.210_16.600", "Technologický park", 49.2100, 16.6000),
        )
        repo.liveVehicles = listOf(
            VehiclePosition(
                vehicleId = "V_HOME_1",
                regionId = "cz_brno_jmk",
                routeShortName = "1",
                tripId = "T_HOME_LIVE",
                lat = 49.191,
                lon = 16.611,
                delaySeconds = 120, // +2 min live delay
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 1_000L,
            )
        )
        repo.routeHandler = { q ->
            when (val dest = q.destination) {
                is RoutePlace.StopPlace -> {
                    // Includes an already-departed trip (35_900 < nowSec - 45) which must be skipped in favor of T_HOME_LIVE
                    val departed = Itinerary(
                        legs = listOf(
                            ItineraryLeg.TransitLeg(
                                tripId = "T_OLD",
                                routeId = "R1",
                                routeShortName = "1",
                                routeType = RouteType.TRAM,
                                headsign = "Bystrc",
                                fromStopId = "S1",
                                fromStopName = "Hlavní nádraží",
                                toStopId = "S_HOME",
                                toStopName = "Bystrc",
                                startTimeSec = 35_900,
                                endTimeSec = 37_100,
                            )
                        ),
                        departureTimeSec = 35_900,
                        arrivalTimeSec = 37_100,
                        totalWalkMeters = 0,
                        transferCount = 0,
                        source = RoutingSource.LOCAL_RAPTOR,
                    )
                    val upcoming = Itinerary(
                        legs = listOf(
                            ItineraryLeg.TransitLeg(
                                tripId = "T_HOME_LIVE",
                                routeId = "R1",
                                routeShortName = "1",
                                routeType = RouteType.TRAM,
                                routeColor = "#D32F2F",
                                headsign = "Bystrc",
                                fromStopId = "S1",
                                fromStopName = "Hlavní nádraží",
                                toStopId = "S_HOME",
                                toStopName = "Bystrc",
                                startTimeSec = 36_300, // 10:05 scheduled -> 10:07 live (+7 min from 10:00)
                                endTimeSec = 37_500,   // 20 min ride
                            )
                        ),
                        departureTimeSec = 36_300,
                        arrivalTimeSec = 37_500,
                        totalWalkMeters = 0,
                        transferCount = 0,
                        source = RoutingSource.LOCAL_RAPTOR,
                    )
                    RoutingResult.Success(listOf(departed, upcoming), RoutingSource.LOCAL_RAPTOR, 5L)
                }
                is RoutePlace.CoordinatePlace -> {
                    val workItin = Itinerary(
                        legs = listOf(
                            ItineraryLeg.TransitLeg(
                                tripId = "T_WORK_SCHED",
                                routeId = "R12",
                                routeShortName = "12",
                                routeType = RouteType.TRAM,
                                headsign = "Technologický park",
                                fromStopId = "S1",
                                fromStopName = "Hlavní nádraží",
                                toStopId = "S_TP",
                                toStopName = "Technologický park",
                                startTimeSec = 36_600, // 10:10 scheduled (+10 min)
                                endTimeSec = 37_500,   // 15 min ride
                            )
                        ),
                        departureTimeSec = 36_600,
                        arrivalTimeSec = 37_500,
                        totalWalkMeters = 100,
                        transferCount = 1,
                        source = RoutingSource.LOCAL_RAPTOR,
                    )
                    RoutingResult.Success(listOf(workItin), RoutingSource.LOCAL_RAPTOR, 5L)
                }
                else -> RoutingResult.NoRouteFound("none", RoutingSource.LOCAL_RAPTOR)
            }
        }

        val vm = HomeSearchViewModel(repo, locProvider, fixedClock, pragueZone)
        advanceUntilIdle()

        val homePreview = vm.uiState.value.homeShortcutPreview
        assertNotNull("Expected live preview for Home shortcut", homePreview)
        assertEquals("1", homePreview!!.firstRouteShortName)
        assertEquals(RouteType.TRAM, homePreview.firstRouteType)
        assertEquals("#D32F2F", homePreview.firstRouteColor)
        assertEquals(7, homePreview.departInMinutes)
        assertEquals(20, homePreview.totalDurationMinutes)
        assertEquals(0, homePreview.transferCount)
        assertTrue("Home preview must reflect live GPS overlay", homePreview.isRealtime)

        val workPreview = vm.uiState.value.workShortcutPreview
        assertNotNull("Expected scheduled preview for address-based Work shortcut", workPreview)
        assertEquals("12", workPreview!!.firstRouteShortName)
        assertEquals(10, workPreview.departInMinutes)
        assertEquals(15, workPreview.totalDurationMinutes)
        assertEquals(1, workPreview.transferCount)
        assertFalse(workPreview.isRealtime)

        // When Home shortcut is within 140m of user location, Home preview is suppressed while Work stays computed
        repo.shortcutsFlow.value = listOf(
            PinnedShortcut(1L, ShortcutType.HOME, "Domov", "cz_brno_jmk", "S_HOME_NEAR", "Hlavní nádraží", 49.1902, 16.6121),
            PinnedShortcut(2L, ShortcutType.WORK, "Práca", "cz_brno_jmk", "coord_49.210_16.600", "Technologický park", 49.2100, 16.6000),
        )
        advanceUntilIdle()
        assertNull("Preview must be suppressed when user is already within 140m of Home", vm.uiState.value.homeShortcutPreview)
        assertNotNull("Work preview must remain active", vm.uiState.value.workShortcutPreview)
    }

    @Test
    fun `HomeSearchViewModel ignores cross-region shortcuts and handles routing errors in previews safely`() = runTest {
        val repo = FakeSearchRepository()
        val locProvider = object : UserLocationProvider {
            override suspend fun getLastKnownLocation(): LocationSnapshot = LocationSnapshot(49.1900, 16.6120)
        }
        // Home belongs to a different region; Work triggers a routing exception
        repo.shortcutsFlow.value = listOf(
            PinnedShortcut(1L, ShortcutType.HOME, "Domov", "sk_trencin_tsk", "S_TN", "Trenčín", 48.894, 18.044),
            PinnedShortcut(2L, ShortcutType.WORK, "Práca", "cz_brno_jmk", "S_WORK", "Česká", 49.220, 16.520),
        )
        repo.routeHandler = { throw IllegalStateException("Simulated router error") }

        val vm = HomeSearchViewModel(repo, locProvider, fixedClock, pragueZone)
        advanceUntilIdle()

        assertNull(vm.uiState.value.homeShortcutPreview)
        assertNull(vm.uiState.value.workShortcutPreview)
        // Cross-region Home shortcut must not even be queried
        assertEquals(1, repo.lastPlannedQueries.size)
        assertEquals("S_WORK", (repo.lastPlannedQueries.single().destination as RoutePlace.StopPlace).stopId)
    }

    @Test
    fun `HomeSearchViewModel deduplicates sibling nearby stop platforms, respects clearOrigin, and clears state on null region`() = runTest {
        val repo = FakeSearchRepository()
        repo.nearbyStopsResult = listOf(
            NearbyStop(Stop("U1664Z1", "Česká", "ceska", 49.1976, 16.6056, parentStation = "U1664"), distanceMeters = 120.0),
            NearbyStop(Stop("U1664Z2", "Česká", "ceska", 49.1978, 16.6058, parentStation = "U1664"), distanceMeters = 160.0),
            NearbyStop(Stop("U1122Z1", "Hlavní nádraží", "hlavni nadrazi", 49.1905, 16.6129, parentStation = "U1122"), distanceMeters = 350.0),
        )
        val locProvider = object : UserLocationProvider {
            override suspend fun getLastKnownLocation(): LocationSnapshot = LocationSnapshot(49.1960, 16.6056)
        }
        val vm = HomeSearchViewModel(repo, locProvider, fixedClock, pragueZone)
        advanceUntilIdle()

        // Sibling platforms U1664Z1 & U1664Z2 collapse into one station card with closest distance & both sibling IDs
        assertEquals(2, vm.uiState.value.nearbyStops.size)
        val ceskaCard = vm.uiState.value.nearbyStops[0]
        assertEquals("Česká", ceskaCard.stop.stopName)
        assertEquals(120, ceskaCard.distanceMeters)
        assertEquals(listOf("U1664Z1", "U1664Z2"), ceskaCard.siblingStopIds)

        // GPS auto-filled origin initially; clearing origin prevents subsequent nearby refresh from overwriting it
        assertTrue(vm.uiState.value.useMyLocationAsOrigin)
        vm.clearOrigin()
        assertNull(vm.uiState.value.origin)
        assertFalse(vm.uiState.value.useMyLocationAsOrigin)

        vm.refreshNearbyAndFavorites()
        advanceUntilIdle()
        assertNull("User-cleared origin must not be re-filled automatically by GPS refresh", vm.uiState.value.origin)

        // Toggling My Location back on restores GPS origin, and selectDestinationAndSearch launches immediately
        vm.toggleMyLocationAsOrigin()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.useMyLocationAsOrigin)
        val launched = vm.selectDestinationAndSearch(RoutePlace.StopPlace("U1122Z1", "Hlavní nádraží", 49.1905, 16.6129))
        assertNotNull(launched)

        // Switching activeRegion to null clears all region-scoped lists and previews
        repo.activeRegionFlow.value = null
        advanceUntilIdle()
        assertNull(vm.uiState.value.activeRegion)
        assertTrue(vm.uiState.value.nearbyStops.isEmpty())
        assertTrue(vm.uiState.value.favoriteCards.isEmpty())
        assertTrue(vm.uiState.value.pinnedRoutes.isEmpty())
        assertTrue(vm.uiState.value.searchHistory.isEmpty())
    }

    @Test
    fun `PlaceSearchViewModel handles offline geocoder, 1-char route search, and reset cleanly`() = runTest {
        val repo = FakeSearchRepository()
        repo.addressResult = GeocoderResult.OfflineOrError("Offline")
        val vm = PlaceSearchViewModel(repo, debounceMs = 0L)

        // 1-char query matches line "1" & "12" without querying stops or addresses
        vm.onQueryChanged("cz_brno_jmk", "1")
        advanceUntilIdle()
        assertEquals(listOf("1", "12"), vm.uiState.value.matchingRoutes.map { it.shortName })
        assertTrue(vm.uiState.value.stopGroups.isEmpty())
        assertFalse(vm.uiState.value.isAddressesOffline)

        // Offline geocoder still returns offline stopGroups and sets isAddressesOffline = true
        vm.onQueryChanged("cz_brno_jmk", "hlavni")
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.stopGroups.size)
        assertTrue(vm.uiState.value.addresses.isEmpty())
        assertTrue(vm.uiState.value.isAddressesOffline)
        assertFalse(vm.uiState.value.isSearching)

        // Reset clears all fields
        vm.reset()
        assertEquals("", vm.uiState.value.query)
        assertTrue(vm.uiState.value.stopGroups.isEmpty())
        assertFalse(vm.uiState.value.isAddressesOffline)
    }

    @Test
    fun `ConnectionResultsViewModel maps routing failures to localized emptyReason without leaking raw English`() = runTest {
        val repo = FakeSearchRepository()
        val vm = ConnectionResultsViewModel(repo, fixedClock)
        val q = RouteQuery(
            regionId = "cz_brno_jmk",
            origin = RoutePlace.StopPlace("S1", "Česká", 49.19, 16.60),
            destination = RoutePlace.StopPlace("S2", "Hlavní nádraží", 49.19, 16.61),
            serviceDate = LocalDate.of(2026, 6, 10),
            departureTimeSec = 36_000,
        )

        repo.routeHandler = { RoutingResult.NoRouteFound("Origin and destination are the same stop", RoutingSource.LOCAL_RAPTOR) }
        vm.search(q)
        advanceUntilIdle()
        assertEquals(ResultsEmptyReason.SAME_STOP, vm.uiState.value.emptyReason)
        assertNull(vm.uiState.value.errorMessage)

        repo.routeHandler = { RoutingResult.RegionNotInstalled("cz_brno_jmk") }
        vm.search(q)
        advanceUntilIdle()
        assertEquals(ResultsEmptyReason.REGION_NOT_INSTALLED, vm.uiState.value.emptyReason)
        assertNull(vm.uiState.value.errorMessage)

        repo.routeHandler = { RoutingResult.Error("Routing failed unexpectedly") }
        vm.search(q)
        advanceUntilIdle()
        assertEquals(ResultsEmptyReason.GENERIC_ERROR, vm.uiState.value.emptyReason)
        assertNull(vm.uiState.value.errorMessage)

        repo.routeHandler = { RoutingResult.NoRouteFound("No transit connection found matching your criteria", RoutingSource.LOCAL_RAPTOR) }
        vm.search(q)
        advanceUntilIdle()
        assertEquals(ResultsEmptyReason.NO_ROUTE, vm.uiState.value.emptyReason)
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun `HomeSearchViewModel saves GPS shortcut, removes shortcut, and deletes or clears search history`() = runTest {
        val repo = FakeSearchRepository()
        val locProvider = object : UserLocationProvider {
            override suspend fun getLastKnownLocation(): LocationSnapshot = LocationSnapshot(49.1900, 16.6120)
        }
        val vm = HomeSearchViewModel(repo, locProvider, fixedClock, pragueZone)
        advanceUntilIdle()

        // Save GPS CoordinatePlace as SHORTCUT_HOME
        vm.openPlacePicker(PlacePickerTarget.SHORTCUT_HOME)
        vm.onPlaceSelected(RoutePlace.CoordinatePlace(49.201, 16.605, label = "Aktuálna poloha (GPS)"))
        advanceUntilIdle()
        assertEquals("Aktuálna poloha (GPS)", vm.uiState.value.homeShortcut?.stopName)
        assertTrue(vm.uiState.value.homeShortcut?.stopId?.startsWith("coord_") == true)

        // Delete shortcut
        vm.openPlacePicker(PlacePickerTarget.SHORTCUT_HOME)
        vm.clearPinnedShortcut(ShortcutType.HOME)
        advanceUntilIdle()
        assertNull(vm.uiState.value.homeShortcut)
        assertNull(vm.uiState.value.activePickerTarget)

        // Delete single history item and clear remaining region history
        val e1 = SearchHistoryEntry(10L, "cz_brno_jmk", "A → B", "S1", "B", 200L)
        val e2 = SearchHistoryEntry(11L, "cz_brno_jmk", "C → D", "S2", "D", 100L)
        repo.historyFlow.value = listOf(e1, e2)
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.searchHistory.size)

        vm.deleteHistoryEntry(e1)
        advanceUntilIdle()
        assertEquals(listOf(11L), vm.uiState.value.searchHistory.map { it.id })

        vm.clearSearchHistory()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.searchHistory.isEmpty())
    }

    @Test
    fun `ConnectionResultsViewModel reverses direction, shifts time, updates date-time, and toggles direct-only preserving maxTransfers`() = runTest {
        val repo = FakeSearchRepository()
        val seenQueries = mutableListOf<RouteQuery>()
        repo.routeHandler = { q ->
            seenQueries.add(q)
            RoutingResult.NoRouteFound("No transit connection found matching your criteria", RoutingSource.LOCAL_RAPTOR)
        }

        val origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.190, 16.612)
        val destination = RoutePlace.StopPlace("S2", "Česká", 49.197, 16.607)
        val baseDate = LocalDate.of(2026, 12, 30)
        val vm = ConnectionResultsViewModel(repo, fixedClock)

        vm.search(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = origin,
                destination = destination,
                serviceDate = baseDate,
                departureTimeSec = 23 * 3600 + 45 * 60, // 23:45
                isArriveBy = false,
                preferences = RoutingPreferences(maxTransfers = 2),
            )
        )
        advanceUntilIdle()

        // Reverse direction swaps origin and destination
        vm.reverseDirection()
        advanceUntilIdle()
        assertEquals(destination, vm.uiState.value.query?.origin)
        assertEquals(origin, vm.uiState.value.query?.destination)

        // Shift +30 min rolls past midnight onto the next day (00:15)
        vm.shiftQueryTimeByMinutes(30)
        advanceUntilIdle()
        assertEquals(baseDate.plusDays(1), vm.uiState.value.query?.serviceDate)
        assertEquals(15 * 60, vm.uiState.value.query?.departureTimeSec)

        // Explicit date-time update switches to ARRIVE_BY
        val tomorrow = baseDate.plusDays(2)
        vm.updateQueryDateTime(isArriveBy = true, serviceDate = tomorrow, timeSec = 28_800)
        advanceUntilIdle()
        assertEquals(true, vm.uiState.value.query?.isArriveBy)
        assertEquals(tomorrow, vm.uiState.value.query?.serviceDate)
        assertEquals(28_800, vm.uiState.value.query?.departureTimeSec)

        // Direct-only toggle sets maxTransfers=0, then restores previous maxTransfers=2
        vm.toggleDirectOnly()
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.query?.preferences?.maxTransfers)

        vm.toggleDirectOnly()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.query?.preferences?.maxTransfers)
        assertEquals(6, seenQueries.size)
    }

    @Test
    fun `PlaceSearchViewModel searches other installed regions when active region has no exact stop match`() = runTest {
        val repo = FakeSearchRepository()
        val brnoDef = RegionDefinition(
            id = "cz_brno_jmk",
            country = CountryCode.CZ,
            name = LocalizedName("Brno (IDS JMK)", "Brno (IDS JMK)"),
            description = LocalizedName("Brno", "Brno"),
            timezone = "Europe/Prague",
            bbox = BoundingBox(48.61, 15.54, 49.65, 17.65),
            enabled = true,
            capabilities = setOf(RegionCapability.OFFLINE_SCHEDULE),
            gtfsSource = GtfsSourceConfig("https://example.com/brno.zip", "cz_brno_jmk"),
            realtimeSource = null,
            smokeTestStop = "Česká",
        )
        val railDef = RegionDefinition(
            id = "cz_national_rail",
            country = CountryCode.CZ,
            name = LocalizedName("ČR – vlaky", "ČR – vlaky"),
            description = LocalizedName("Vlaky ČR", "Vlaky ČR"),
            timezone = "Europe/Prague",
            bbox = BoundingBox(48.55, 12.09, 51.06, 18.87),
            enabled = true,
            capabilities = setOf(RegionCapability.OFFLINE_SCHEDULE),
            gtfsSource = GtfsSourceConfig("https://example.com/rail.zip", "cz_national_rail"),
            realtimeSource = null,
            smokeTestStop = "Praha hl.n.",
        )
        val prahaDef = RegionDefinition(
            id = "cz_praha_pid",
            country = CountryCode.CZ,
            name = LocalizedName("Praha (PID)", "Praha (PID)"),
            description = LocalizedName("Praha", "Praha"),
            timezone = "Europe/Prague",
            bbox = BoundingBox(49.60, 13.70, 50.50, 15.30),
            enabled = true,
            capabilities = setOf(RegionCapability.OFFLINE_SCHEDULE),
            gtfsSource = GtfsSourceConfig("https://example.com/pid.zip", "cz_praha_pid"),
            realtimeSource = null,
            smokeTestStop = "Florenc",
        )
        repo.installedRegionIdsFlow.value = setOf("cz_brno_jmk", "cz_praha_pid", "cz_national_rail")
        repo.regionDefinitionsOverride = listOf(brnoDef, prahaDef, railDef)
        repo.stopsByRegionHandler = { regionId, q ->
            when {
                regionId == "cz_brno_jmk" && q.contains("Česká", ignoreCase = true) -> {
                    val s = Stop("BR_C", "Česká", "ceska", 49.197, 16.605)
                    listOf(StopGroup(s, listOf(s)))
                }
                regionId == "cz_national_rail" && q.contains("Praha", ignoreCase = true) -> {
                    val s = Stop("SR_PH", "Praha hl.n.", "praha hl n", 50.083, 14.435)
                    listOf(StopGroup(s, listOf(s)))
                }
                regionId == "cz_praha_pid" && q.contains("Praha", ignoreCase = true) -> {
                    val s = Stop("PID_PH", "Praha, Florenc", "praha florenc", 50.089, 14.439)
                    listOf(StopGroup(s, listOf(s)))
                }
                else -> emptyList()
            }
        }

        val vm = PlaceSearchViewModel(repo, debounceMs = 0L)
        vm.onQueryChanged("cz_brno_jmk", "Praha")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.stopGroups.isEmpty())
        assertEquals(
            listOf("cz_national_rail", "cz_praha_pid"),
            vm.uiState.value.crossRegionMatches.map { it.regionId },
        )

        // Exact local match skips cross-region fallback
        vm.onQueryChanged("cz_brno_jmk", "Česká")
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.stopGroups.size)
        assertTrue(vm.uiState.value.crossRegionMatches.isEmpty())
    }

    @Test
    fun `HomeSearchViewModel selectCrossRegionPlace switches region, adapts in-bbox origin, clears out-of-bbox origin, and searches immediately`() = runTest {
        val repo = FakeSearchRepository()
        val brnoDef = RegionDefinition(
            id = "cz_brno_jmk",
            country = CountryCode.CZ,
            name = LocalizedName("Brno (IDS JMK)", "Brno (IDS JMK)"),
            description = LocalizedName("Brno", "Brno"),
            timezone = "Europe/Prague",
            bbox = BoundingBox(48.61, 15.54, 49.65, 17.65),
            enabled = true,
            capabilities = setOf(RegionCapability.OFFLINE_SCHEDULE),
            gtfsSource = GtfsSourceConfig("https://example.com/brno.zip", "cz_brno_jmk"),
            realtimeSource = null,
            smokeTestStop = "Česká",
        )
        val railDef = RegionDefinition(
            id = "cz_national_rail",
            country = CountryCode.CZ,
            name = LocalizedName("ČR – vlaky", "ČR – vlaky"),
            description = LocalizedName("Vlaky ČR", "Vlaky ČR"),
            timezone = "Europe/Prague",
            bbox = BoundingBox(48.55, 12.09, 51.06, 18.87),
            enabled = true,
            capabilities = setOf(RegionCapability.OFFLINE_SCHEDULE),
            gtfsSource = GtfsSourceConfig("https://example.com/rail.zip", "cz_national_rail"),
            realtimeSource = null,
            smokeTestStop = "Praha hl.n.",
        )
        val prahaDef = RegionDefinition(
            id = "cz_praha_pid",
            country = CountryCode.CZ,
            name = LocalizedName("Praha (PID)", "Praha (PID)"),
            description = LocalizedName("Praha", "Praha"),
            timezone = "Europe/Prague",
            bbox = BoundingBox(49.60, 13.70, 50.50, 15.30),
            enabled = true,
            capabilities = setOf(RegionCapability.OFFLINE_SCHEDULE),
            gtfsSource = GtfsSourceConfig("https://example.com/pid.zip", "cz_praha_pid"),
            realtimeSource = null,
            smokeTestStop = "Florenc",
        )
        repo.installedRegionIdsFlow.value = setOf("cz_brno_jmk", "cz_national_rail", "cz_praha_pid")
        repo.regionDefinitionsOverride = listOf(brnoDef, railDef, prahaDef)
        repo.nearbyStopsByRegionHandler = { regionId, _, _, _ ->
            if (regionId == "cz_national_rail") {
                listOf(NearbyStop(Stop("SR_BRNO", "Brno hl.n.", "brno hl n", 49.1905, 16.6125), 50.0))
            } else {
                emptyList()
            }
        }
        val locProvider = object : UserLocationProvider {
            override suspend fun getLastKnownLocation(): LocationSnapshot? = null
        }

        // Case 1: In-bbox origin snaps to nearest stop in cz_national_rail and searches immediately
        val vm1 = HomeSearchViewModel(repo, locProvider, fixedClock, pragueZone)
        advanceUntilIdle()
        vm1.prefillOrigin(RoutePlace.StopPlace("BR_HL", "Hlavní nádraží", 49.190, 16.612))
        val railDest = RoutePlace.StopPlace("SR_PH", "Praha hl.n.", 50.083, 14.435)
        vm1.selectCrossRegionPlace(PlacePickerTarget.DESTINATION, "cz_national_rail", railDest)
        advanceUntilIdle()

        assertEquals("cz_national_rail", vm1.uiState.value.activeRegion?.regionId)
        assertEquals("SR_BRNO", (vm1.uiState.value.origin as? RoutePlace.StopPlace)?.stopId)
        assertEquals("SR_PH", (vm1.uiState.value.destination as? RoutePlace.StopPlace)?.stopId)
        assertEquals("cz_national_rail", vm1.uiState.value.activeRouteQuery?.regionId)

        // Case 2: Out-of-bbox origin is cleared when switching to cz_praha_pid
        repo.setActiveRegion("cz_brno_jmk")
        advanceUntilIdle()
        vm1.prefillOrigin(RoutePlace.StopPlace("BR_HL", "Hlavní nádraží", 49.190, 16.612))
        val pidDest = RoutePlace.StopPlace("PID_FL", "Florenc", 50.089, 14.439)
        vm1.selectCrossRegionPlace(PlacePickerTarget.DESTINATION, "cz_praha_pid", pidDest)
        advanceUntilIdle()

        assertEquals("cz_praha_pid", vm1.uiState.value.activeRegion?.regionId)
        assertNull(vm1.uiState.value.origin)
        assertEquals("PID_FL", (vm1.uiState.value.destination as? RoutePlace.StopPlace)?.stopId)
        assertNull(vm1.uiState.value.activeRouteQuery)
    }
}
