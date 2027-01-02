package dev.spojka.transit.feature.search

import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.FavoriteStop
import dev.spojka.transit.core.model.InstalledRegionInfo
import dev.spojka.transit.core.model.NearbyStop
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.PinnedShortcut
import dev.spojka.transit.core.model.RegionDefinition
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.SearchHistoryEntry
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.TripDelayUpdate
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.network.GeocoderResult
import dev.spojka.transit.core.routing.IntermediateStop
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.RealtimeTripStatus
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.routing.RouteQuery
import dev.spojka.transit.core.routing.RoutingResult
import dev.spojka.transit.core.routing.RoutingSource
import dev.spojka.transit.core.routing.TransferRisk
import dev.spojka.transit.data.gtfs.RegionRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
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
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class GpsRegionAndSilentRefreshTest {

    private val testDispatcher = StandardTestDispatcher()
    private val pragueZone = ZoneId.of("Europe/Prague")
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-30T09:00:00Z"), pragueZone)
    private val registry = RegionRegistry()
    private val allDefs: List<RegionDefinition> = registry.enabledRegions().map { it.definition }

    private fun makeInstalledInfo(regionId: String, isActive: Boolean = true): InstalledRegionInfo =
        InstalledRegionInfo(
            regionId = regionId,
            version = "v1",
            dbPath = "/tmp/region_$regionId.db",
            schemaVersion = 1,
            validFrom = 20261201,
            validTo = 20270601,
            installedAtEpochMs = 1_000L,
            sourceEtag = null,
            sourceLastModified = null,
            sourceContentLength = null,
            dbSha256 = null,
            sizeBytes = 10_000L,
            isActive = isActive,
        )

    private inner class MultiRegionFakeSearchRepository(
        initialActiveId: String = RegionRegistry.REGION_BRNO_JMK,
        initialInstalledIds: Set<String> = setOf(
            RegionRegistry.REGION_BRNO_JMK,
            RegionRegistry.REGION_TRENCIN_TSK,
        ),
    ) : SearchRepository {
        val activeRegionFlow = MutableStateFlow<InstalledRegionInfo?>(makeInstalledInfo(initialActiveId))
        val installedIdsFlow = MutableStateFlow(initialInstalledIds)
        val settingsFlow = MutableStateFlow(AppSettings(appLanguage = "sk"))
        val setActiveRegionCalls = mutableListOf<String>()

        var routeResult: RoutingResult = RoutingResult.NoRouteFound("none", RoutingSource.LOCAL_RAPTOR)
        var liveVehicles: List<VehiclePosition> = emptyList()
        var tripUpdates: List<TripDelayUpdate> = emptyList()
        var alerts: List<ServiceAlert> = emptyList()
        var realtimeDelayMs: Long = 0L
        var adjacentLegsProvider: ((ItineraryLeg.TransitLeg, Int, Int) -> List<ItineraryLeg.TransitLeg>)? = null
        val stopNamesById = mutableMapOf(
            "U1664Z1" to "Česká",
            "S1" to "Hlavní nádraží",
        )

        override fun observeActiveRegion(): Flow<InstalledRegionInfo?> = activeRegionFlow
        override fun observeInstalledRegionIds(): Flow<Set<String>> = installedIdsFlow
        override fun observeSettings(): Flow<AppSettings> = settingsFlow
        override fun observeFavorites(regionId: String): Flow<List<FavoriteStop>> = MutableStateFlow(emptyList())
        override fun observePinnedShortcuts(): Flow<List<PinnedShortcut>> = MutableStateFlow(emptyList())
        override fun observePinnedRoutes(regionId: String): Flow<List<PinnedRoute>> = MutableStateFlow(emptyList())
        override fun observeIsRoutePinned(regionId: String, originId: String, destId: String): Flow<Boolean> =
            MutableStateFlow(false)
        override fun observeSearchHistory(regionId: String): Flow<List<SearchHistoryEntry>> =
            MutableStateFlow(emptyList())

        override fun getAllRegionDefinitions(): List<RegionDefinition> = allDefs
        override fun getRegionBoundingBox(regionId: String): BoundingBox? =
            registry.getById(regionId)?.definition?.bbox
        override fun getRegionTimezone(regionId: String): String =
            registry.getById(regionId)?.definition?.timezone ?: "Europe/Prague"

        override suspend fun setActiveRegion(regionId: String) {
            setActiveRegionCalls.add(regionId)
            activeRegionFlow.value = makeInstalledInfo(regionId)
        }

        override suspend fun savePinnedShortcut(
            type: ShortcutType,
            label: String,
            regionId: String,
            stopId: String,
            stopName: String,
            lat: Double,
            lon: Double,
        ) = Unit

        override suspend fun pinRoute(route: PinnedRoute) = Unit
        override suspend fun unpinRoute(regionId: String, originId: String, destId: String) = Unit
        override suspend fun unpinRouteById(id: Long) = Unit
        override suspend fun recordSearchHistory(
            regionId: String,
            queryLabel: String,
            destStopId: String?,
            destStopName: String?,
        ) = Unit

        override suspend fun searchStopsGrouped(regionId: String, query: String, limit: Int): List<StopGroup> =
            emptyList()
        override suspend fun searchAddresses(query: String, bbox: BoundingBox?, limit: Int): GeocoderResult =
            GeocoderResult.OfflineOrError("offline")
        override suspend fun loadAllRoutes(regionId: String): List<Route> = emptyList()
        override suspend fun loadNearbyStops(
            regionId: String,
            lat: Double,
            lon: Double,
            radiusMeters: Double,
            limit: Int,
        ): List<NearbyStop> = listOf(
            NearbyStop(
                stop = Stop("ST_$regionId", "Stanica $regionId", "stanica", lat + 0.001, lon),
                distanceMeters = 110.0,
            )
        )

        override suspend fun loadDeparturesForStop(
            regionId: String,
            stopId: String,
            serviceDate: LocalDate,
            nowSec: Int,
            limit: Int,
        ): List<Departure> = emptyList()

        override suspend fun resolveStopName(regionId: String, rawStopId: String): String? {
            for (candidate in StopIdNormalizer.candidateIds(rawStopId)) {
                stopNamesById[candidate]?.let { return it }
            }
            return null
        }

        override suspend fun loadRealtimeVehicles(
            regionId: String,
            routeShortNames: Set<String>?,
        ): Result<List<VehiclePosition>> {
            if (realtimeDelayMs > 0L) delay(realtimeDelayMs)
            return Result.success(liveVehicles)
        }

        override suspend fun loadTripUpdates(regionId: String): Result<List<TripDelayUpdate>> {
            if (realtimeDelayMs > 0L) delay(realtimeDelayMs)
            return Result.success(tripUpdates)
        }

        override suspend fun loadServiceAlerts(regionId: String): Result<List<ServiceAlert>> {
            if (realtimeDelayMs > 0L) delay(realtimeDelayMs)
            return Result.success(alerts)
        }

        override suspend fun planRoute(query: RouteQuery): RoutingResult = routeResult

        override suspend fun findAdjacentTransitLegs(
            regionId: String,
            serviceDate: LocalDate,
            leg: ItineraryLeg.TransitLeg,
            direction: Int,
            limit: Int,
        ): List<ItineraryLeg.TransitLeg> =
            adjacentLegsProvider?.invoke(leg, direction, limit).orEmpty()
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // --- GpsRegionMatcher tests ---

    @Test
    fun `GpsRegionMatcher auto-switches from Brno to installed Trencin preferring regional pack over national packs`() {
        val installed = setOf(
            RegionRegistry.REGION_BRNO_JMK,
            RegionRegistry.REGION_TRENCIN_TSK,
            RegionRegistry.REGION_SK_NATIONAL_RAIL,
            RegionRegistry.REGION_CZ_NATIONAL_RAIL,
        )
        // Trenčín GPS (48.8945, 18.0444) is outside Brno's bbox (maxLon = 17.65)
        val decision = GpsRegionMatcher.evaluate(
            lat = 48.8945,
            lon = 18.0444,
            allRegions = allDefs,
            installedRegionIds = installed,
            activeRegionId = RegionRegistry.REGION_BRNO_JMK,
        )

        assertTrue("Expected AutoSwitchToInstalled, got $decision", decision is GpsRegionMatchDecision.AutoSwitchToInstalled)
        val target = (decision as GpsRegionMatchDecision.AutoSwitchToInstalled).targetRegion
        assertEquals(RegionRegistry.REGION_TRENCIN_TSK, target.id)
    }

    @Test
    fun `GpsRegionMatcher stays in manually selected national pack while GPS remains within same country bbox`() {
        val installed = setOf(
            RegionRegistry.REGION_BRNO_JMK,
            RegionRegistry.REGION_CZ_NATIONAL_RAIL,
        )
        // User is physically in Brno (49.1951, 16.6068) and intentionally switched to cz_national_rail
        val decision = GpsRegionMatcher.evaluate(
            lat = 49.1951,
            lon = 16.6068,
            allRegions = allDefs,
            installedRegionIds = installed,
            activeRegionId = RegionRegistry.REGION_CZ_NATIONAL_RAIL,
        )

        assertEquals(GpsRegionMatchDecision.KeepActive, decision)
    }

    @Test
    fun `GpsRegionMatcher suggests uninstalled city-regional pack when GPS leaves active region bbox`() {
        val installed = setOf(RegionRegistry.REGION_BRNO_JMK)

        // User travels from Brno to Bratislava (48.1486, 17.1077 where Brno minLat = 48.61)
        val baDecision = GpsRegionMatcher.evaluate(
            lat = 48.1486,
            lon = 17.1077,
            allRegions = allDefs,
            installedRegionIds = installed,
            activeRegionId = RegionRegistry.REGION_BRNO_JMK,
        )
        assertTrue(baDecision is GpsRegionMatchDecision.SuggestUninstalled)
        assertEquals(
            RegionRegistry.REGION_SK_BRATISLAVA_IDSBK,
            (baDecision as GpsRegionMatchDecision.SuggestUninstalled).suggestedRegion.id,
        )

        // User travels from Brno to Prague (50.0755, 14.4378) where PID is not installed
        val prgDecision = GpsRegionMatcher.evaluate(
            lat = 50.0755,
            lon = 14.4378,
            allRegions = allDefs,
            installedRegionIds = installed,
            activeRegionId = RegionRegistry.REGION_BRNO_JMK,
        )
        assertTrue(prgDecision is GpsRegionMatchDecision.SuggestUninstalled)
        assertEquals(
            RegionRegistry.REGION_CZ_PRAHA_PID,
            (prgDecision as GpsRegionMatchDecision.SuggestUninstalled).suggestedRegion.id,
        )

        // Invalid sentinel coordinates never switch
        assertEquals(
            GpsRegionMatchDecision.KeepActive,
            GpsRegionMatcher.evaluate(0.0, 0.0, allDefs, installed, RegionRegistry.REGION_BRNO_JMK),
        )
        assertEquals(
            GpsRegionMatchDecision.KeepActive,
            GpsRegionMatcher.evaluate(-1.0, -1.0, allDefs, installed, RegionRegistry.REGION_BRNO_JMK),
        )
    }

    // --- HomeSearchViewModel GPS Auto-Switch Integration tests ---

    @Test
    fun `HomeSearchViewModel auto-switches Brno to Trencin and back on GPS move, respects manual override, and suggests uninstalled region`() = runTest {
        val repo = MultiRegionFakeSearchRepository(
            initialActiveId = RegionRegistry.REGION_BRNO_JMK,
            initialInstalledIds = setOf(
                RegionRegistry.REGION_BRNO_JMK,
                RegionRegistry.REGION_TRENCIN_TSK,
            ),
        )
        var mockGps = LocationSnapshot(49.1951, 16.6068) // Start in Brno
        val locProvider = object : UserLocationProvider {
            override suspend fun getLastKnownLocation(): LocationSnapshot = mockGps
        }

        val vm = HomeSearchViewModel(repo, locProvider, fixedClock, pragueZone)
        advanceUntilIdle()

        assertEquals(RegionRegistry.REGION_BRNO_JMK, vm.uiState.value.activeRegion?.regionId)
        assertNull(vm.uiState.value.autoSwitchedRegionBanner)

        // Simulate en-US system locale with SYSTEM appLanguage and a pre-selected Brno StopPlace destination
        val prevLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            repo.settingsFlow.value = AppSettings(appLanguage = "SYSTEM")
            advanceUntilIdle()
            vm.prefillDestination(RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.190, 16.612))

            // 1. Travel from Brno to Trenčín -> auto-switches active region, clears stale Brno StopPlace destination,
            // resets origin to Trenčín GPS, and clamps region banner name to Slovak ("Trenčiansky kraj")
            mockGps = LocationSnapshot(48.8945, 18.0444)
            vm.onUserLocationUpdated(48.8945, 18.0444)
            advanceUntilIdle()

            assertEquals(RegionRegistry.REGION_TRENCIN_TSK, vm.uiState.value.activeRegion?.regionId)
            assertEquals(listOf(RegionRegistry.REGION_TRENCIN_TSK), repo.setActiveRegionCalls)
            assertEquals("Trenčín a Trenčiansky kraj (MHD Trenčín + SAD Trenčín)", vm.uiState.value.autoSwitchedRegionBanner)
            assertNull("Stale cross-region StopPlace destination must be cleared on auto-switch", vm.uiState.value.destination)
            assertTrue(vm.uiState.value.useMyLocationAsOrigin)
            val originInTrencin = vm.uiState.value.origin as RoutePlace.CoordinatePlace
            assertEquals(48.8945, originInTrencin.lat, 1e-4)
            assertEquals(18.0444, originInTrencin.lon, 1e-4)
        } finally {
            Locale.setDefault(prevLocale)
        }

        vm.dismissAutoSwitchedRegionBanner()
        assertNull(vm.uiState.value.autoSwitchedRegionBanner)

        // 2. While still physically in Trenčín, user manually switches active region back to Brno in Regions
        repo.activeRegionFlow.value = makeInstalledInfo(RegionRegistry.REGION_BRNO_JMK)
        advanceUntilIdle()
        assertEquals(RegionRegistry.REGION_BRNO_JMK, vm.uiState.value.activeRegion?.regionId)
        // Must NOT fight the user in an auto-switch loop while still at Trenčín GPS
        vm.refreshNearbyAndFavorites()
        advanceUntilIdle()
        assertEquals(RegionRegistry.REGION_BRNO_JMK, vm.uiState.value.activeRegion?.regionId)
        assertEquals(1, repo.setActiveRegionCalls.size)

        // 3. User moves to uninstalled Bratislava (48.1486, 17.1077) -> exposes 1-tap uninstalled region suggestion
        mockGps = LocationSnapshot(48.1486, 17.1077)
        vm.onUserLocationUpdated(48.1486, 17.1077)
        advanceUntilIdle()
        assertEquals(RegionRegistry.REGION_SK_BRATISLAVA_IDSBK, vm.uiState.value.suggestedUninstalledRegionId)
        assertTrue(vm.uiState.value.suggestedUninstalledRegionName!!.contains("Bratislava"))

        vm.dismissSuggestedUninstalledRegion()
        assertNull(vm.uiState.value.suggestedUninstalledRegionName)

        // 4. User returns from Trenčín back to Brno -> auto-switches cleanly back to Brno
        repo.activeRegionFlow.value = makeInstalledInfo(RegionRegistry.REGION_TRENCIN_TSK)
        advanceUntilIdle()
        mockGps = LocationSnapshot(49.1951, 16.6068)
        vm.onUserLocationUpdated(49.1951, 16.6068)
        advanceUntilIdle()
        assertEquals(RegionRegistry.REGION_BRNO_JMK, vm.uiState.value.activeRegion?.regionId)
        assertTrue(vm.uiState.value.autoSwitchedRegionBanner!!.contains("Brno"))
    }

    // --- ConnectionResultsViewModel.refreshRealtimeSilently() tests ---

    @Test
    fun `ConnectionResultsViewModel refreshRealtimeSilently updates list and swiped detail itinerary with zero flicker and no delay double-counting`() = runTest {
        val repo = MultiRegionFakeSearchRepository()

        val leg1 = ItineraryLeg.TransitLeg(
            tripId = "T1",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            headsign = "Česká",
            fromStopId = "S1",
            fromStopName = "Hlavní nádraží",
            toStopId = "U1664Z1",
            toStopName = "Česká",
            startTimeSec = 36_000, // 10:00
            endTimeSec = 36_300,   // 10:05
            scheduledStartTimeSec = 36_000,
            scheduledEndTimeSec = 36_300,
            intermediateStops = listOf(
                IntermediateStop("M1", "Malinovského náměstí", 49.193, 16.614, 36_150, 36_150),
            ),
        )
        val leg2Default = ItineraryLeg.TransitLeg(
            tripId = "T2_1009",
            routeId = "R67",
            routeShortName = "67",
            routeType = RouteType.BUS,
            headsign = "Avion",
            fromStopId = "U1664Z1",
            fromStopName = "Česká",
            toStopId = "S3",
            toStopName = "Avion",
            startTimeSec = 36_540, // 10:09 (4 min margin)
            endTimeSec = 37_200,
            scheduledStartTimeSec = 36_540,
            scheduledEndTimeSec = 37_200,
        )
        val leg2LaterCarousel = leg2Default.copy(
            tripId = "T2_1011",
            startTimeSec = 36_660, // 10:11 (6 min margin)
            endTimeSec = 37_320,
            scheduledStartTimeSec = 36_660,
            scheduledEndTimeSec = 37_320,
        )

        val baseItinerary = Itinerary(
            legs = listOf(leg1, leg2Default),
            departureTimeSec = 36_000,
            arrivalTimeSec = 37_200,
            totalWalkMeters = 0,
            transferCount = 1,
            source = RoutingSource.LOCAL_RAPTOR,
            serviceDateIso = "2026-12-30",
        )
        repo.routeResult = RoutingResult.Success(listOf(baseItinerary), RoutingSource.LOCAL_RAPTOR, 5L)
        repo.adjacentLegsProvider = { anchor, direction, _ ->
            if (anchor.routeId == "R67" && direction > 0) listOf(leg2LaterCarousel) else emptyList()
        }

        val vm = ConnectionResultsViewModel(repo, clock = fixedClock)
        val query = RouteQuery(
            regionId = RegionRegistry.REGION_BRNO_JMK,
            origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.190, 16.612),
            destination = RoutePlace.StopPlace("S3", "Avion", 49.150, 16.630),
            serviceDate = LocalDate.of(2026, 12, 30),
            departureTimeSec = 36_000,
        )
        vm.search(query)
        advanceUntilIdle()

        val initialResultKey = ConnectionResultsViewModel.itineraryStableKey(vm.uiState.value.itineraries.single())

        // User opens detail and swipes leg 2 in the carousel to T2_1011
        vm.selectItinerary(vm.uiState.value.itineraries.single())
        advanceUntilIdle()
        vm.selectTransitLegFromCarousel(legIndex = 1, replacementLeg = leg2LaterCarousel)
        advanceUntilIdle()

        val swipedSelectedKey = ConnectionResultsViewModel.itineraryStableKey(vm.uiState.value.selectedItinerary!!)
        assertEquals("T2_1011", vm.uiState.value.selectedItinerary!!.transitLegs[1].tripId)
        assertEquals(TransferRisk.SAFE, vm.uiState.value.selectedItinerary!!.transitLegs[1].transferRisk)

        // Track every state emission during silent refreshes to guarantee ZERO flicker
        val observedEmissions = mutableListOf<ConnectionResultsUiState>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect { observedEmissions.add(it) }
        }

        // Tick 1 (25s later): T1 picks up a +7 min (+420s) live delay -> arrives 10:12, missing BOTH 10:09 & swiped 10:11!
        repo.liveVehicles = listOf(
            VehiclePosition(
                vehicleId = "V1",
                regionId = RegionRegistry.REGION_BRNO_JMK,
                routeShortName = "1",
                tripId = "T1",
                lat = 49.1976,
                lon = 16.6056,
                delaySeconds = 420,
                lastStopId = "U01664Z01",
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 25_000L,
            )
        )
        repo.alerts = listOf(
            ServiceAlert("A1", RegionRegistry.REGION_BRNO_JMK, "Výluka 1", "Zdržení", affectedRouteShortNames = listOf("1")),
        )

        vm.refreshRealtimeSilently()
        advanceUntilIdle()

        // Zero flicker assertions: isLoading never became true, itineraries never became empty, stable keys unchanged
        assertTrue(observedEmissions.none { it.isLoading })
        assertTrue(observedEmissions.none { it.itineraries.isEmpty() })

        val listItinAfterTick1 = vm.uiState.value.itineraries.single()
        assertEquals(initialResultKey, ConnectionResultsViewModel.itineraryStableKey(listItinAfterTick1))
        assertEquals(36_420, listItinAfterTick1.departureTimeSec)
        assertEquals(36_150 + 420, listItinAfterTick1.transitLegs[0].intermediateStops.single().arrivalSec)
        assertEquals(TransferRisk.MISSED, listItinAfterTick1.transitLegs[1].transferRisk)

        val selectedAfterTick1 = vm.uiState.value.selectedItinerary!!
        assertEquals(swipedSelectedKey, ConnectionResultsViewModel.itineraryStableKey(selectedAfterTick1))
        assertEquals("T2_1011", selectedAfterTick1.transitLegs[1].tripId) // User-swiped carousel leg preserved!
        assertEquals(420, selectedAfterTick1.transitLegs[0].delaySeconds)
        assertEquals(TransferRisk.MISSED, selectedAfterTick1.transitLegs[1].transferRisk)
        assertEquals("Česká", vm.uiState.value.liveVehicleStopsByTripId["T1"]?.stopName)
        assertEquals(7, vm.uiState.value.liveVehicleStopsByTripId["T1"]?.delayMinutes)
        assertEquals(listOf("A1"), vm.uiState.value.relevantAlerts.map { it.id })

        // Tick 2 (50s later): T1 recovers delay down to +1 min (+60s) -> intermediate stop must be 36_150 + 60 (NOT +420+60!), transfer SAFE again!
        repo.liveVehicles = listOf(
            VehiclePosition(
                vehicleId = "V1",
                regionId = RegionRegistry.REGION_BRNO_JMK,
                routeShortName = "1",
                tripId = "T1",
                lat = 49.1976,
                lon = 16.6056,
                delaySeconds = 60,
                lastStopId = "U01664Z01",
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 50_000L,
            )
        )
        repo.alerts = emptyList()

        vm.refreshRealtimeSilently()
        advanceUntilIdle()

        assertTrue(observedEmissions.none { it.isLoading })
        val listItinAfterTick2 = vm.uiState.value.itineraries.single()
        assertEquals(36_060, listItinAfterTick2.departureTimeSec)
        assertEquals(36_210, listItinAfterTick2.transitLegs[0].intermediateStops.single().arrivalSec)
        assertEquals(TransferRisk.SAFE, listItinAfterTick2.transitLegs[1].transferRisk)

        val selectedAfterTick2 = vm.uiState.value.selectedItinerary!!
        assertEquals("T2_1011", selectedAfterTick2.transitLegs[1].tripId)
        assertEquals(60, selectedAfterTick2.transitLegs[0].delaySeconds)
        assertEquals(36_210, selectedAfterTick2.transitLegs[0].intermediateStops.single().arrivalSec)
        assertEquals(TransferRisk.SAFE, selectedAfterTick2.transitLegs[1].transferRisk)
        assertEquals(1, vm.uiState.value.liveVehicleStopsByTripId["T1"]?.delayMinutes)
        assertTrue(vm.uiState.value.relevantAlerts.isEmpty())

        collectJob.cancel()
    }

    @Test
    fun `ConnectionResultsViewModel emits offline RAPTOR results immediately on slow EDGE signal and propagates CANCELED trips`() = runTest {
        val repo = MultiRegionFakeSearchRepository()
        val leg = ItineraryLeg.TransitLeg(
            tripId = "T_CANCEL_1",
            routeId = "R_S2",
            routeShortName = "S2",
            routeType = RouteType.RAIL,
            headsign = "Blansko",
            fromStopId = "S1",
            fromStopName = "Hlavní nádraží",
            toStopId = "S2",
            toStopName = "Blansko",
            startTimeSec = 36_000,
            endTimeSec = 37_200,
            fromLat = 49.190,
            fromLon = 16.612,
            toLat = 49.363,
            toLon = 16.644,
        )
        val offlineItinerary = Itinerary(
            legs = listOf(leg),
            departureTimeSec = 36_000,
            arrivalTimeSec = 37_200,
            totalWalkMeters = 0,
            transferCount = 0,
            source = RoutingSource.LOCAL_RAPTOR,
            serviceDateIso = "2026-12-30",
        )
        repo.routeResult = RoutingResult.Success(
            itineraries = listOf(offlineItinerary),
            source = RoutingSource.LOCAL_RAPTOR,
            computeTimeMs = 8L,
        )
        repo.realtimeDelayMs = 30_000L // Simulate hanging EDGE network

        val query = RouteQuery(
            regionId = RegionRegistry.REGION_BRNO_JMK,
            origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.190, 16.612),
            destination = RoutePlace.StopPlace("S2", "Blansko", 49.363, 16.644),
            serviceDate = LocalDate.of(2026, 12, 30),
            departureTimeSec = 35_700,
        )

        val vm = ConnectionResultsViewModel(repo, fixedClock)
        vm.search(query)
        runCurrent()

        // Offline RAPTOR results MUST emit immediately without blocking on network
        assertFalse(vm.uiState.value.isLoading)
        assertEquals(1, vm.uiState.value.itineraries.size)
        assertFalse(vm.uiState.value.itineraries.single().hasCanceledLeg)

        // Advance past 4_500ms timeout -> stalled EDGE overlay cancels cleanly without losing offline results
        advanceTimeBy(ConnectionResultsViewModel.REALTIME_OVERLAY_TIMEOUT_MS + 100L)
        runCurrent()
        assertFalse(vm.uiState.value.isLoading)
        assertEquals(1, vm.uiState.value.itineraries.size)

        // Now network recovers and reports T_CANCEL_1 as CANCELED via GTFS-RT TripUpdate
        repo.realtimeDelayMs = 0L
        repo.tripUpdates = listOf(
            TripDelayUpdate(
                tripId = "T_CANCEL_1",
                routeShortName = "S2",
                delaySeconds = 0,
                timestampEpochMs = 5_000L,
                isCanceled = true,
            )
        )
        vm.refreshRealtimeSilently()
        advanceUntilIdle()

        val updated = vm.uiState.value.itineraries.single()
        assertTrue("Itinerary must reflect GTFS-RT CANCELED", updated.hasCanceledLeg)
        assertTrue(updated.transitLegs.single().isCanceled)
        assertEquals(RealtimeTripStatus.CANCELED, updated.transitLegs.single().realtimeStatus)
    }
}
