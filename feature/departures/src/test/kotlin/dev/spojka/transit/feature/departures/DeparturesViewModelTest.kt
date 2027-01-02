package dev.spojka.transit.feature.departures

import dev.spojka.transit.core.database.region.RouteDirectionInfo
import dev.spojka.transit.core.database.region.ServiceDayKind
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.database.region.StopTimetableGrid
import dev.spojka.transit.core.database.region.TripTimelineStop
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.FavoriteStop
import dev.spojka.transit.core.model.OccupancyStatus
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.TripDelayUpdate
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.ui.theme.TransportVisualCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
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

@OptIn(ExperimentalCoroutinesApi::class)
class DeparturesViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val pragueZone = ZoneId.of("Europe/Prague")
    // 2026-12-30 10:00:00 Europe/Prague (UTC+1 -> 09:00:00Z)
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-30T09:00:00Z"), pragueZone)

    private class FakeDeparturesRepository : DeparturesRepository {
        val activeRegionFlow = MutableStateFlow<String?>("cz_brno_jmk")
        val favoritesFlow = MutableStateFlow<List<FavoriteStop>>(emptyList())

        val stopPrimary = Stop("HL_STATION", "Hlavní nádraží", "hlavni nadrazi", 49.190, 16.612, locationType = 1)
        val stopP1 = Stop("HL_1", "Hlavní nádraží", "hlavni nadrazi", 49.190, 16.612, parentStation = "HL_STATION", platformCode = "1")
        val stopP2 = Stop("HL_2", "Hlavní nádraží", "hlavni nadrazi", 49.190, 16.613, parentStation = "HL_STATION", platformCode = "2")
        val group = StopGroup(stopPrimary, listOf(stopP1, stopP2))

        var scheduledDepartures = listOf(
            Departure("T1", "R1", "1", RouteType.TRAM, headsign = "Bystrc", stopId = "HL_1", platformCode = "1", scheduledDepartureSec = 36_180, serviceDate = 20261230, effectiveTimeSec = 36_180),
            Departure("T2", "R12", "12", RouteType.TRAM, headsign = "Komárov", stopId = "HL_2", platformCode = "2", scheduledDepartureSec = 36_300, serviceDate = 20261230, effectiveTimeSec = 36_300),
        )

        var realtimeVehicles: List<VehiclePosition> = listOf(
            VehiclePosition(
                vehicleId = "V1",
                regionId = "cz_brno_jmk",
                routeShortName = "1",
                tripId = "T1",
                headsign = "Bystrc",
                lat = 49.19,
                lon = 16.61,
                delaySeconds = 120,
                nextStopId = "HL_1",
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 1_000L,
            )
        )

        var elevatorOutages: List<ElevatorOutage> = emptyList()
        var tripUpdates: List<TripDelayUpdate> = emptyList()
        var realtimeDelayMs: Long = 0L
        var stopGroupById: MutableMap<String, StopGroup?> = mutableMapOf()
        var nearestStopGroup: StopGroup? = null
        var searchResults: List<StopGroup> = listOf(group)
        var searchCallCount: Int = 0
        var throwOnLoadDepartures: Boolean = false
        var routesOverride: List<Route>? = null
        var stopsByDirection: MutableMap<Int, List<Stop>> = mutableMapOf()
        val recordedDepartureQueries = mutableListOf<Pair<LocalDate, Int>>()

        override fun observeActiveRegionId(): Flow<String?> = activeRegionFlow
        override fun observeFavoriteStops(regionId: String): Flow<List<FavoriteStop>> = favoritesFlow
        override fun observeIsFavorite(regionId: String, stopId: String): Flow<Boolean> =
            favoritesFlow.map { list -> list.any { it.regionId == regionId && it.stopId == stopId } }

        override suspend fun toggleFavorite(regionId: String, stop: Stop) {
            val current = favoritesFlow.value
            favoritesFlow.value = if (current.any { it.stopId == stop.stopId }) {
                current.filterNot { it.stopId == stop.stopId }
            } else {
                current + FavoriteStop(regionId, stop.stopId, stop.stopName, stop.lat, stop.lon)
            }
        }

        override suspend fun searchStopGroups(regionId: String, query: String, limit: Int): List<StopGroup> {
            searchCallCount++
            return searchResults
        }

        override suspend fun loadStopGroup(regionId: String, stopId: String): StopGroup? =
            if (stopId in stopGroupById) stopGroupById[stopId] else group
        override suspend fun loadDefaultStopGroup(regionId: String): StopGroup = group
        override suspend fun loadNearestStopGroup(regionId: String, lat: Double, lon: Double): StopGroup? =
            nearestStopGroup

        override suspend fun loadDepartures(
            regionId: String,
            stopIds: Collection<String>,
            serviceDate: LocalDate,
            nowSec: Int,
            windowSec: Int,
            limit: Int,
        ): List<Departure> {
            if (throwOnLoadDepartures) throw IllegalStateException("DB read error")
            recordedDepartureQueries.add(serviceDate to nowSec)
            return scheduledDepartures
        }

        override suspend fun loadRealtimeVehicles(
            regionId: String,
            routeShortNames: Set<String>?,
        ): Result<List<VehiclePosition>> {
            if (realtimeDelayMs > 0L) delay(realtimeDelayMs)
            return Result.success(
                realtimeVehicles.map { it.copy(regionId = regionId) }
            )
        }

        override suspend fun loadTripUpdates(regionId: String): Result<List<TripDelayUpdate>> {
            if (realtimeDelayMs > 0L) delay(realtimeDelayMs)
            return Result.success(tripUpdates)
        }

        override suspend fun loadServiceAlerts(regionId: String): Result<List<ServiceAlert>> {
            if (realtimeDelayMs > 0L) delay(realtimeDelayMs)
            return Result.success(
                listOf(
                    ServiceAlert("A1", regionId, "Výluka linky 1", "Odklon", affectedRouteShortNames = listOf("1")),
                    ServiceAlert("A2", regionId, "Nesouvisející", "Info", affectedRouteShortNames = listOf("78")),
                )
            )
        }

        override suspend fun loadElevatorOutages(regionId: String): Result<List<ElevatorOutage>> =
            Result.success(elevatorOutages)

        override suspend fun loadTripTimeline(regionId: String, tripId: String): List<TripTimelineStop> = listOf(
            TripTimelineStop(1, "S0", "Řečkovice", "1", 35_700, 35_700, 49.23, 16.59, 1),
            TripTimelineStop(2, "HL_1", "Hlavní nádraží", "1", 36_180, 36_180, 49.19, 16.61, 1),
            TripTimelineStop(3, "S3", "Bystrc", "1", 36_600, 36_600, 49.22, 16.52, 1),
        )

        override suspend fun loadAllRoutes(regionId: String): List<Route> = routesOverride ?: listOf(
            Route("R1", "99", "1", "Řečkovice - Bystrc", RouteType.TRAM),
            Route("R67", "99", "67", "Avion - Jundrov", RouteType.BUS),
        )

        override suspend fun loadRouteDirections(regionId: String, routeId: String): List<RouteDirectionInfo> = listOf(
            RouteDirectionInfo(0, "Bystrc", 50),
            RouteDirectionInfo(1, "Řečkovice", 48),
        )

        override suspend fun loadRouteStops(regionId: String, routeId: String, directionId: Int): List<Stop> =
            stopsByDirection[directionId] ?: listOf(stopP1)

        override suspend fun loadStopTimetable(
            regionId: String,
            stopId: String,
            routeId: String,
            directionId: Int,
            dayKind: ServiceDayKind,
        ): StopTimetableGrid = when (dayKind) {
            ServiceDayKind.WORKDAYS -> StopTimetableGrid(stopId, routeId, directionId, dayKind, mapOf(10 to listOf(3, 18, 33)), "Bystrc")
            ServiceDayKind.SATURDAYS -> StopTimetableGrid(stopId, routeId, directionId, dayKind, mapOf(10 to listOf(10, 40)), "Bystrc")
            ServiceDayKind.SUNDAYS_HOLIDAYS -> StopTimetableGrid(stopId, routeId, directionId, dayKind, emptyMap(), "Bystrc")
        }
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
    fun `DeparturesViewModel loads schedule, overlays live delays and alerts, filters, and toggles favorite`() = runTest {
        val repo = FakeDeparturesRepository()
        val vm = DeparturesViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isLoadingInitial)
        assertEquals("Hlavní nádraží", state.selectedStopGroup?.primaryStop?.stopName)
        assertEquals(2, state.filteredDepartures.size)
        // Only alert for line 1 is relevant (line 78 filtered out)
        assertEquals(listOf("A1"), state.relevantAlerts.map { it.id })

        // T1 has +2 min live delay overlaid
        val t1 = state.filteredDepartures.first { it.departure.tripId == "T1" }
        assertTrue(t1.isRealtime)
        assertEquals(120, t1.delaySeconds)

        // Filter by line 12 -> 1 result, then reset -> 2 results
        vm.selectLineFilter("12")
        assertEquals(1, vm.uiState.value.filteredDepartures.size)
        assertEquals("12", vm.uiState.value.filteredDepartures.first().departure.routeShortName)
        vm.resetFilters()
        assertEquals(2, vm.uiState.value.filteredDepartures.size)

        // Favorite toggle persists cleanly
        assertFalse(vm.uiState.value.isFavorite)
        vm.toggleFavorite()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isFavorite)
    }

    @Test
    fun `TripTimelineViewModel and LineTimetableViewModel load timeline and stop-pole grid cleanly`() = runTest {
        val repo = FakeDeparturesRepository()

        val timelineVm = TripTimelineViewModel(repo, fixedClock, pragueZone)
        timelineVm.loadTrip("cz_brno_jmk", repo.scheduledDepartures.first())
        advanceUntilIdle()

        val tState = timelineVm.uiState.value
        assertEquals(3, tState.rows.size)
        assertEquals(VehiclePositionSource.LIVE_GPS, tState.vehicleSource)
        assertEquals(TripStopStatus.PASSED, tState.rows[0].status)
        assertEquals(TripStopStatus.CURRENT, tState.rows[1].status)
        assertEquals(TripStopStatus.UPCOMING, tState.rows[2].status)

        val lineVm = LineTimetableViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()
        assertEquals(2, lineVm.uiState.value.allRoutes.size)

        lineVm.selectRoute(lineVm.uiState.value.allRoutes.first())
        advanceUntilIdle()
        assertEquals(2, lineVm.uiState.value.directions.size)

        lineVm.selectStopForTimetable(repo.stopP1)
        advanceUntilIdle()
        val workRows = lineVm.uiState.value.timetableRows
        assertEquals(1, workRows.size)
        assertEquals(listOf(3, 18, 33), workRows[0].minutes.map { it.minute })
        assertTrue(workRows[0].minutes[0].isNextDeparture)

        lineVm.selectDayKind(ServiceDayKind.SATURDAYS)
        advanceUntilIdle()
        val satRows = lineVm.uiState.value.timetableRows
        assertNotNull(satRows)
        assertEquals(listOf(10, 40), satRows[0].minutes.map { it.minute })
    }

    @Test
    fun `TripTimelineViewModel handles midnight spillover offset and DeparturesViewModel switches regions cleanly`() = runTest {
        val repo = FakeDeparturesRepository()

        // 00:15:00 Europe/Prague (23:15:00Z previous day)
        val nightClock = Clock.fixed(Instant.parse("2026-12-29T23:15:00Z"), pragueZone)
        val nightTimelineRepo = object : DeparturesRepository by repo {
            override suspend fun loadTripTimeline(regionId: String, tripId: String): List<TripTimelineStop> = listOf(
                TripTimelineStop(1, "N1", "Start", "1", 86_700, 86_700, 49.19, 16.61, 1), // 24:05
                TripTimelineStop(2, "N2", "Mid", "1", 87_600, 87_600, 49.20, 16.62, 1),   // 24:20
                TripTimelineStop(3, "N3", "End", "1", 88_200, 88_200, 49.21, 16.63, 1),   // 24:30
            )
            override suspend fun loadRealtimeVehicles(regionId: String, routeShortNames: Set<String>?) =
                Result.success(emptyList<VehiclePosition>())
        }

        val spilloverDeparture = Departure(
            tripId = "T_NIGHT",
            routeId = "RN94",
            routeShortName = "N94",
            routeType = RouteType.BUS,
            headsign = "Modřice",
            stopId = "N2",
            scheduledDepartureSec = 87_600, // 24:20 on yesterday's service day
            serviceDate = 20261229,
            effectiveTimeSec = 1_200,       // 00:20 today
        )

        val timelineVm = TripTimelineViewModel(nightTimelineRepo, nightClock, pragueZone)
        timelineVm.loadTrip("cz_brno_jmk", spilloverDeparture)
        advanceUntilIdle()

        // At 00:15 (87300s on yesterday's service day): N1 (24:05) is PASSED, N2 (24:20) is CURRENT, N3 (24:30) is UPCOMING
        val rows = timelineVm.uiState.value.rows
        assertEquals(TripStopStatus.PASSED, rows[0].status)
        assertEquals(TripStopStatus.CURRENT, rows[1].status)
        assertEquals(TripStopStatus.UPCOMING, rows[2].status)

        // Switching active region clears previous explicit stop pin
        val depVm = DeparturesViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()
        depVm.selectStopGroup(repo.group)
        advanceUntilIdle()
        assertEquals("cz_brno_jmk", depVm.uiState.value.activeRegionId)

        repo.activeRegionFlow.value = "sk_trencin_tsk"
        advanceUntilIdle()
        assertEquals("sk_trencin_tsk", depVm.uiState.value.activeRegionId)
    }

    @Test
    fun `refreshNow updates departures and live delays and clears isRefreshing`() = runTest {
        val repo = FakeDeparturesRepository()
        val vm = DeparturesViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isRefreshing)
        assertEquals(120, vm.uiState.value.filteredDepartures.first { it.departure.tripId == "T1" }.delaySeconds)

        // Simulate live delay increasing to +5 min and a new departure appearing
        repo.scheduledDepartures = repo.scheduledDepartures + Departure(
            tripId = "T3",
            routeId = "R67",
            routeShortName = "67",
            routeType = RouteType.BUS,
            headsign = "Jundrov",
            stopId = "HL_2",
            platformCode = "2",
            scheduledDepartureSec = 36_420,
            serviceDate = 20261230,
            effectiveTimeSec = 36_420,
        )
        repo.realtimeVehicles = listOf(
            VehiclePosition(
                vehicleId = "V1",
                regionId = "cz_brno_jmk",
                routeShortName = "1",
                tripId = "T1",
                headsign = "Bystrc",
                lat = 49.19,
                lon = 16.61,
                delaySeconds = 300,
                nextStopId = "HL_1",
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 2_000L,
            )
        )

        vm.refreshNow()
        advanceUntilIdle()

        val refreshed = vm.uiState.value
        assertFalse("isRefreshing must be cleared after refresh completes", refreshed.isRefreshing)
        assertFalse(refreshed.isRefreshingRealtime)
        assertEquals(3, refreshed.filteredDepartures.size)
        val t1 = refreshed.filteredDepartures.first { it.departure.tripId == "T1" }
        assertTrue(t1.isRealtime)
        assertEquals(300, t1.delaySeconds)

        // Silent refresh also updates delays without leaving isRefreshing stuck
        repo.realtimeVehicles = listOf(
            repo.realtimeVehicles.first().copy(delaySeconds = 60)
        )
        vm.refreshSilently()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isRefreshing)
        assertEquals(60, vm.uiState.value.filteredDepartures.first { it.departure.tripId == "T1" }.delaySeconds)
    }

    @Test
    fun `DeparturesViewModel and TripTimelineViewModel surface live occupancy and matching elevator outages`() = runTest {
        val repo = FakeDeparturesRepository()
        repo.realtimeVehicles = listOf(
            VehiclePosition(
                vehicleId = "V1",
                regionId = "cz_brno_jmk",
                routeShortName = "1",
                tripId = "T1",
                headsign = "Bystrc",
                lat = 49.19,
                lon = 16.61,
                delaySeconds = 120,
                nextStopId = "HL_1",
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 1_000L,
                occupancyStatus = OccupancyStatus.MANY_SEATS_AVAILABLE,
            )
        )
        repo.elevatorOutages = listOf(
            ElevatorOutage(
                id = "elev_hlavni",
                stationName = "Hlavni nadrazi",
                description = "Výtah k nástupišti 1 mimo provoz",
            ),
            ElevatorOutage(
                id = "elev_other",
                stationName = "Česká",
                description = "Plošina mimo provoz",
            ),
        )

        val vm = DeparturesViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()

        val state = vm.uiState.value
        val t1Row = state.filteredDepartures.first { it.departure.tripId == "T1" }
        assertEquals(OccupancyStatus.MANY_SEATS_AVAILABLE, t1Row.occupancyStatus)
        assertEquals(OccupancyStatus.MANY_SEATS_AVAILABLE, t1Row.departure.occupancyStatus)
        assertEquals(listOf("elev_hlavni"), state.elevatorOutages.map { it.id })

        val timelineVm = TripTimelineViewModel(repo, fixedClock, pragueZone)
        timelineVm.loadTrip("cz_brno_jmk", t1Row.departure)
        advanceUntilIdle()
        assertEquals(OccupancyStatus.MANY_SEATS_AVAILABLE, timelineVm.uiState.value.occupancyStatus)
    }

    @Test
    fun `DeparturesViewModel handles openStop, stop search threshold, toggle filters, and timeline modal`() = runTest {
        val repo = FakeDeparturesRepository()
        val ceskaStop = Stop("CESKA_P", "Česká", "ceska", 49.197, 16.605, locationType = 1)
        val ceskaGroup = StopGroup(ceskaStop, listOf(ceskaStop))
        repo.stopGroupById["CESKA_P"] = ceskaGroup
        repo.stopGroupById["MISSING_STOP"] = null
        repo.searchResults = listOf(ceskaGroup)

        val vm = DeparturesViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()

        // Short query (< 2 chars) must not query repo
        vm.updateStopSearchQuery("C")
        advanceUntilIdle()
        assertEquals(0, repo.searchCallCount)
        assertTrue(vm.uiState.value.searchResults.isEmpty())

        // Valid query (>= 2 chars) populates searchResults
        vm.updateStopSearchQuery("Čes")
        advanceUntilIdle()
        assertEquals(1, repo.searchCallCount)
        assertEquals(listOf("CESKA_P"), vm.uiState.value.searchResults.map { it.primaryStop.stopId })

        // Selecting a filter and selecting it again toggles it OFF
        vm.selectHeadsignFilter("Bystrc")
        assertEquals(1, vm.uiState.value.filteredDepartures.size)
        vm.selectHeadsignFilter("Bystrc")
        assertEquals(2, vm.uiState.value.filteredDepartures.size)

        vm.selectPlatformFilter("2")
        assertEquals(listOf("T2"), vm.uiState.value.filteredDepartures.map { it.departure.tripId })

        // Selecting a new stop group clears searchQuery, searchResults, and active filters
        vm.selectStopGroup(ceskaGroup)
        advanceUntilIdle()
        assertEquals("", vm.uiState.value.searchQuery)
        assertTrue(vm.uiState.value.searchResults.isEmpty())
        assertEquals(DepartureFilterState(), vm.uiState.value.filter)
        assertEquals("Česká", vm.uiState.value.selectedStopGroup?.primaryStop?.stopName)

        // Deep-link openStop with missing stopId stops loading gracefully
        vm.openStop("cz_brno_jmk", "MISSING_STOP")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingInitial)

        // Tab switch and timeline modal open/dismiss
        vm.selectTab(DeparturesModeTab.LINES)
        assertEquals(DeparturesModeTab.LINES, vm.uiState.value.selectedTab)
        val row = vm.uiState.value.filteredDepartures.first()
        vm.openTripTimeline(row)
        assertEquals(row, vm.uiState.value.selectedDepartureForTimeline)
        vm.dismissTripTimeline()
        assertNull(vm.uiState.value.selectedDepartureForTimeline)
    }

    @Test
    fun `DeparturesViewModel recovers from repository exception and clears state on null region`() = runTest {
        val repo = FakeDeparturesRepository()
        repo.throwOnLoadDepartures = true

        val vm = DeparturesViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()

        assertFalse("isLoadingInitial must clear on DB exception", vm.uiState.value.isLoadingInitial)
        assertFalse(vm.uiState.value.isRefreshing)
        assertFalse(vm.uiState.value.isRefreshingRealtime)

        // Recover once repository works again
        repo.throwOnLoadDepartures = false
        vm.refreshNow()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.filteredDepartures.size)

        // Active region becoming null clears stop & departures
        repo.activeRegionFlow.value = null
        advanceUntilIdle()
        assertNull(vm.uiState.value.activeRegionId)
        assertNull(vm.uiState.value.selectedStopGroup)
        assertTrue(vm.uiState.value.allDepartures.isEmpty())
        assertTrue(vm.uiState.value.filteredDepartures.isEmpty())
        assertTrue(vm.uiState.value.elevatorOutages.isEmpty())
    }

    @Test
    fun `LineTimetableViewModel filters categories, switches direction, and navigates back cleanly`() = runTest {
        val repo = FakeDeparturesRepository()
        repo.stopsByDirection[0] = listOf(repo.stopP1)
        repo.stopsByDirection[1] = listOf(repo.stopP2)

        val vm = LineTimetableViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()

        assertEquals(2, vm.uiState.value.filteredRoutes.size)
        vm.selectCategory(TransportVisualCategory.CITY_BUS)
        assertEquals(listOf("67"), vm.uiState.value.filteredRoutes.map { it.shortName })

        // Tapping same category toggles it off
        vm.selectCategory(TransportVisualCategory.CITY_BUS)
        assertNull(vm.uiState.value.selectedCategory)
        assertEquals(2, vm.uiState.value.filteredRoutes.size)

        // Select route -> switch direction -> select stop -> back from timetable -> back from route
        vm.selectRoute(vm.uiState.value.allRoutes.first())
        advanceUntilIdle()
        assertEquals(listOf("HL_1"), vm.uiState.value.routeStops.map { it.stopId })

        vm.selectDirection(1)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.selectedDirectionId)
        assertEquals(listOf("HL_2"), vm.uiState.value.routeStops.map { it.stopId })

        vm.selectStopForTimetable(repo.stopP2)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.selectedStop)
        assertEquals(1, vm.uiState.value.timetableRows.size)

        vm.navigateBackFromTimetable()
        assertNull(vm.uiState.value.selectedStop)
        assertTrue(vm.uiState.value.timetableRows.isEmpty())
        assertNotNull(vm.uiState.value.selectedRoute)

        vm.navigateBackFromRoute()
        assertNull(vm.uiState.value.selectedRoute)
        assertTrue(vm.uiState.value.directions.isEmpty())
        assertTrue(vm.uiState.value.routeStops.isEmpty())

        // Null region resets state
        repo.activeRegionFlow.value = null
        advanceUntilIdle()
        assertNull(vm.uiState.value.activeRegionId)
        assertTrue(vm.uiState.value.allRoutes.isEmpty())
    }

    @Test
    fun `onUserLocationAvailable selects nearest GPS stop when no favorites or explicit stop exist`() = runTest {
        val repo = FakeDeparturesRepository()
        val langrova = Stop("LANG_1", "Langrova", "langrova", 49.1802, 16.6835)
        val langrovaGroup = StopGroup(langrova, listOf(langrova))
        repo.nearestStopGroup = langrovaGroup

        val vm = DeparturesViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()
        assertEquals("HL_STATION", vm.uiState.value.selectedStopGroup?.primaryStop?.stopId)

        // GPS fix arrives -> switches auto-default stop to nearest stop Langrova
        vm.onUserLocationAvailable(49.1802, 16.6835)
        advanceUntilIdle()
        assertEquals("LANG_1", vm.uiState.value.selectedStopGroup?.primaryStop?.stopId)

        // Once user explicitly picks another stop, subsequent GPS updates must NOT override it
        vm.selectStopGroup(repo.group)
        advanceUntilIdle()
        assertEquals("HL_STATION", vm.uiState.value.selectedStopGroup?.primaryStop?.stopId)

        vm.onUserLocationAvailable(49.1805, 16.6840)
        advanceUntilIdle()
        assertEquals("HL_STATION", vm.uiState.value.selectedStopGroup?.primaryStop?.stopId)
    }

    @Test
    fun `LineTimetableViewModel filters routes by shortName and diacritics-insensitive longName and resets on region switch`() = runTest {
        val repo = FakeDeparturesRepository()
        repo.routesOverride = listOf(
            Route(routeId = "R1", shortName = "1", longName = "Řečkovice – Bystrc", routeType = RouteType.TRAM),
            Route(routeId = "R44", shortName = "44", longName = "Mendlovo náměstí – Lesná", routeType = RouteType.BUS),
            Route(routeId = "RS2", shortName = "S2", longName = "Křenovice – Blansko", routeType = RouteType.RAIL),
        )
        val vm = LineTimetableViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.filteredRoutes.size)

        // Match by shortName
        vm.updateSearchQuery("44")
        assertEquals(listOf("44"), vm.uiState.value.filteredRoutes.map { it.shortName })

        // Match by diacritics-insensitive longName
        vm.updateSearchQuery("reckovice")
        assertEquals(listOf("1"), vm.uiState.value.filteredRoutes.map { it.shortName })

        // Combined with category filter
        vm.selectCategory(TransportVisualCategory.CITY_BUS)
        assertTrue(vm.uiState.value.filteredRoutes.isEmpty())

        vm.selectCategory(null)
        vm.updateSearchQuery("s2")
        assertEquals(listOf("S2"), vm.uiState.value.filteredRoutes.map { it.shortName })

        // Region reload clears searchQuery cleanly
        vm.loadRoutesForRegion("sk_trencin_tsk")
        advanceUntilIdle()
        assertEquals("", vm.uiState.value.searchQuery)
        assertEquals(3, vm.uiState.value.filteredRoutes.size)
    }

    @Test
    fun `DeparturesViewModel supports custom date-time browsing, +60m shift with midnight rollover, skips live delays in custom mode, and resets to now`() = runTest {
        val repo = FakeDeparturesRepository()
        val vm = DeparturesViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isCustomTime)
        assertTrue(vm.uiState.value.allDepartures.any { it.isRealtime })

        // Shift +60 min enters custom mode, queries +3600s, and skips live GPS delay overlay
        vm.shiftBoardTimeMinutes(60)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isCustomTime)
        assertEquals(LocalDate.of(2026, 12, 30) to 39_600, repo.recordedDepartureQueries.last())
        assertTrue(vm.uiState.value.allDepartures.none { it.isRealtime })
        assertTrue(vm.uiState.value.allDepartures.all { it.delaySeconds == null })

        // Shifting +60 min past midnight rolls over to next day 00:30 (1800s)
        vm.setCustomDateTime(LocalDate.of(2026, 12, 30), 23 * 3600 + 30 * 60)
        advanceUntilIdle()
        vm.shiftBoardTimeMinutes(60)
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 12, 31) to 1_800, repo.recordedDepartureQueries.last())
        assertEquals(LocalDate.of(2026, 12, 31), vm.uiState.value.customDate)
        assertEquals(1_800, vm.uiState.value.customTimeSec)

        // Reset to now clears custom mode and restores live GPS delays
        vm.resetToNow()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isCustomTime)
        assertNull(vm.uiState.value.customDate)
        assertNull(vm.uiState.value.customTimeSec)
        assertTrue(vm.uiState.value.allDepartures.any { it.isRealtime })
    }

    @Test
    fun `DeparturesViewModel propagates GTFS-RT CANCELED trips from TripUpdates without blocking other trips`() = runTest {
        val repo = FakeDeparturesRepository()
        repo.tripUpdates = listOf(
            TripDelayUpdate(
                tripId = "T2",
                routeShortName = "12",
                delaySeconds = 0,
                timestampEpochMs = 2_000L,
                isCanceled = true,
            )
        )

        val vm = DeparturesViewModel(repo, fixedClock, pragueZone)
        advanceUntilIdle()

        val rows = vm.uiState.value.filteredDepartures
        val t1 = rows.first { it.departure.tripId == "T1" }
        val t2 = rows.first { it.departure.tripId == "T2" }

        assertFalse("Running trip T1 must not be canceled", t1.isCanceled)
        assertEquals(120, t1.delaySeconds)
        assertTrue("Canceled trip T2 must be flagged isCanceled", t2.isCanceled)
        assertTrue(t2.departure.isCanceled)
        assertTrue(t2.isRealtime)
        assertNull("Canceled trip should not show a live delay offset", t2.delaySeconds)
    }

    @Test
    fun `DeparturesViewModel emits offline departures immediately and times out slow EDGE realtime after 4500ms`() = runTest {
        val repo = FakeDeparturesRepository()
        repo.realtimeDelayMs = 30_000L // Simulate hanging EDGE mobile data

        val vm = DeparturesViewModel(repo, fixedClock, pragueZone)
        runCurrent()

        // Offline schedule MUST be emitted immediately without waiting for network
        val immediate = vm.uiState.value
        assertFalse("Offline board must not stay in loading skeleton", immediate.isLoadingInitial)
        assertEquals(2, immediate.filteredDepartures.size)
        assertTrue("Realtime overlay runs asynchronously in background", immediate.isRefreshingRealtime)

        // Advance past the 4_500ms weak-signal timeout (well before the 30_000ms stalled request)
        advanceTimeBy(DeparturesViewModel.REALTIME_OVERLAY_TIMEOUT_MS + 100L)
        runCurrent()

        val afterTimeout = vm.uiState.value
        assertFalse("Timed-out realtime overlay must clear isRefreshingRealtime", afterTimeout.isRefreshingRealtime)
        assertFalse("Timed-out realtime overlay must clear isRefreshing", afterTimeout.isRefreshing)
        assertEquals(
            "Offline departures must remain intact after realtime timeout",
            2,
            afterTimeout.filteredDepartures.size,
        )
    }
}
