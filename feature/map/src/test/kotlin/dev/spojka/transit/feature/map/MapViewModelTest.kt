package dev.spojka.transit.feature.map

import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.database.region.TripTimelineStop
import dev.spojka.transit.core.model.AlertSeverity
import dev.spojka.transit.core.model.BikeshareStation
import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.OccupancyStatus
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.data.gtfs.RegionRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeMapDataRepository : MapDataRepository {
        val activeRegionFlow = MutableStateFlow<String?>(RegionRegistry.REGION_BRNO_JMK)
        val installedRegionsFlow = MutableStateFlow(setOf(RegionRegistry.REGION_BRNO_JMK, RegionRegistry.REGION_TRENCIN_TSK))
        val favoritesFlow = MutableStateFlow<Set<String>>(emptySet())

        var stopsInBounds: List<Stop> = emptyList()
        var nearestStop: Stop? = null
        var departuresByStop: List<Departure> = emptyList()
        var vehicles: List<VehiclePosition> = emptyList()
        var lastVehicleQueryBbox: BoundingBox? = BoundingBox(0.0, 0.0, 0.0, 0.0)
        var alerts: List<ServiceAlert> = emptyList()
        var bikeshareStationsByRegion: MutableMap<String, List<BikeshareStation>> = mutableMapOf()
        var elevatorOutagesByRegion: MutableMap<String, List<ElevatorOutage>> = mutableMapOf()
        var bikeshareFetchCount: Int = 0
        var routeContext: VehicleRouteContext = VehicleRouteContext(emptyList(), emptyList())
        var favoriteRoutes: Set<String> = emptySet()
        var scheduleMismatch: Boolean = false
        var remoteUpdateSizeBytes: Long? = null
        var updateRegionCalledCount: Int = 0
        var stopSearchMatches: List<StopGroup> = emptyList()

        override fun observeActiveRegionId(): Flow<String?> = activeRegionFlow
        override fun observeInstalledRegionIds(): Flow<Set<String>> = installedRegionsFlow
        override fun observeFavoriteStopIds(regionId: String): Flow<Set<String>> = favoritesFlow

        override suspend fun setActiveRegion(regionId: String) {
            activeRegionFlow.value = regionId
        }

        override suspend fun getStopsInBounds(regionId: String, bbox: BoundingBox, limit: Int): List<Stop> =
            stopsInBounds

        override suspend fun getStopById(regionId: String, stopId: String): Stop? =
            stopsInBounds.firstOrNull { it.stopId == stopId } ?: nearestStop?.takeIf { it.stopId == stopId }

        override suspend fun findNearestStop(
            regionId: String,
            lat: Double,
            lon: Double,
            radiusMeters: Double,
        ): Stop? = nearestStop

        override suspend fun getStopPlatforms(regionId: String, stop: Stop): List<Stop> =
            listOf(stop)

        override suspend fun getStopDepartures(
            regionId: String,
            stopIds: Collection<String>,
            serviceDate: LocalDate,
            nowSec: Int,
            limit: Int,
        ): List<Departure> = departuresByStop

        override suspend fun getFavoriteRouteShortNames(
            regionId: String,
            favoriteStopIds: Set<String>,
            serviceDate: LocalDate,
            nowSec: Int,
        ): Set<String> = favoriteRoutes

        override suspend fun getVehicles(
            regionId: String,
            bbox: BoundingBox?,
            routeShortNames: Set<String>?,
        ): Result<List<VehiclePosition>> {
            lastVehicleQueryBbox = bbox
            return Result.success(vehicles)
        }

        override suspend fun getAlerts(regionId: String): List<ServiceAlert> = alerts

        override suspend fun getBikeshareStations(
            regionId: String,
            bbox: BoundingBox?,
        ): Result<List<BikeshareStation>> {
            bikeshareFetchCount++
            return Result.success(bikeshareStationsByRegion[regionId].orEmpty())
        }

        override suspend fun getElevatorOutages(regionId: String): Result<List<ElevatorOutage>> =
            Result.success(elevatorOutagesByRegion[regionId].orEmpty())

        override suspend fun searchStopsGrouped(
            regionId: String,
            query: String,
            limit: Int,
        ): List<StopGroup> = stopSearchMatches

        override fun hasLiveScheduleMismatch(regionId: String): Boolean = scheduleMismatch

        override suspend fun checkRegionUpdateSizeBytes(regionId: String): Long? = remoteUpdateSizeBytes

        override suspend fun updateRegionNow(regionId: String): Boolean {
            updateRegionCalledCount++
            scheduleMismatch = false
            remoteUpdateSizeBytes = null
            return true
        }

        override suspend fun getVehicleRouteContext(
            regionId: String,
            vehicle: VehiclePosition,
            serviceDate: LocalDate,
            nowSec: Int,
        ): VehicleRouteContext = routeContext

        override suspend fun toggleFavoriteStop(regionId: String, stop: Stop, currentlyFavorite: Boolean) {
            favoritesFlow.value = if (currentlyFavorite) {
                favoritesFlow.value - stop.stopId
            } else {
                favoritesFlow.value + stop.stopId
            }
        }
    }

    private fun createViewModel(repo: FakeMapDataRepository): MapViewModel = MapViewModel(
        regionRegistry = RegionRegistry(),
        repository = repo,
        clock = { 10_000L },
        zonedDateTimeProvider = { zone -> ZonedDateTime.of(2026, 4, 15, 8, 30, 0, 0, zone) },
        pollIntervalMs = 6_000L,
        viewportDebounceMs = 0L,
    )

    @Test
    fun `stop selection loads departures overlays live delays attaches alerts and toggles favorite`() = runTest {
        val repo = FakeMapDataRepository()
        val stop = Stop("stop_1", "Hlavní nádraží", "hlavni nadrazi", 49.1905, 16.6130, platformCode = "1")
        repo.stopsInBounds = listOf(stop)
        repo.departuresByStop = listOf(
            Departure(
                tripId = "trip_1",
                routeId = "r1",
                routeShortName = "1",
                routeType = RouteType.TRAM,
                headsign = "Bystrc",
                stopId = "stop_1",
                platformCode = "1",
                scheduledDepartureSec = 8 * 3600 + 35 * 60,
                serviceDate = 20260415,
                effectiveTimeSec = 8 * 3600 + 35 * 60,
            )
        )
        repo.vehicles = listOf(
            VehiclePosition(
                vehicleId = "veh_1",
                regionId = RegionRegistry.REGION_BRNO_JMK,
                routeShortName = "1",
                routeType = RouteType.TRAM,
                tripId = "trip_1",
                headsign = "Bystrc",
                lat = 49.19,
                lon = 16.61,
                delaySeconds = 180,
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 10_000L,
            )
        )
        repo.alerts = listOf(
            ServiceAlert(
                id = "a1",
                regionId = RegionRegistry.REGION_BRNO_JMK,
                title = "Výluka linky 1",
                description = "Odklon",
                severity = AlertSeverity.WARNING,
                affectedRouteShortNames = listOf("1"),
            )
        )

        val vm = createViewModel(repo)
        vm.refreshVehiclesOnce()
        vm.onViewportChanged(BoundingBox(49.1, 16.5, 49.3, 16.7), zoom = 15.0)
        advanceUntilIdle()

        vm.onStopClicked("stop_1")
        advanceUntilIdle()

        val selected = vm.uiState.value.selectedStop
        assertNotNull(selected)
        assertEquals("stop_1", selected!!.stop.stopId)
        assertFalse(selected.isFavorite)
        assertEquals(1, selected.departures.size)
        assertTrue(selected.departures.first().isRealtime)
        assertEquals(180, selected.departures.first().delaySeconds)
        assertEquals(1, selected.alerts.size)

        vm.onToggleFavoriteStop(stop)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.selectedStop!!.isFavorite)
        assertTrue("stop_1" in vm.uiState.value.favoriteStopIds)
    }

    @Test
    fun `vehicle selection loads polyline fallback and stop ETAs then clearPolyline clears it`() = runTest {
        val repo = FakeMapDataRepository()
        val vehicle = VehiclePosition(
            vehicleId = "veh_10",
            regionId = RegionRegistry.REGION_BRNO_JMK,
            routeShortName = "12",
            routeType = RouteType.TRAM,
            tripId = "trip_12",
            headsign = "Komárov",
            lat = 49.195,
            lon = 16.605,
            delaySeconds = 120,
            nextStopId = "s2",
            nextStopName = "Česká",
            source = VehiclePositionSource.LIVE_GPS,
            timestampEpochMs = 10_000L,
        )
        repo.vehicles = listOf(vehicle)
        val fallbackPolyline = listOf(
            GeoPoint(49.200, 16.600),
            GeoPoint(49.195, 16.605),
            GeoPoint(49.190, 16.613),
        )
        repo.routeContext = VehicleRouteContext(
            polyline = fallbackPolyline,
            timelineStops = listOf(
                TripTimelineStop(1, "s1", "Grohova", null, 8 * 3600 + 25 * 60, 8 * 3600 + 25 * 60, 49.200, 16.600, 1),
                TripTimelineStop(2, "s2", "Česká", "3", 8 * 3600 + 30 * 60, 8 * 3600 + 30 * 60, 49.195, 16.605, 1),
                TripTimelineStop(3, "s3", "Hlavní nádraží", "2", 8 * 3600 + 35 * 60, 8 * 3600 + 35 * 60, 49.190, 16.613, 1),
            ),
            routeColorHex = "#D32F2F",
        )

        val vm = createViewModel(repo)
        vm.refreshVehiclesOnce()
        advanceUntilIdle()

        vm.onVehicleClicked("veh_10")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNotNull(state.selectedVehicle)
        assertEquals(fallbackPolyline, state.highlightedPolyline)
        assertEquals("#D32F2F", state.highlightedPolylineColorHex)

        val stops = state.selectedVehicle!!.stops
        assertEquals(3, stops.size)
        assertTrue(stops[0].isPassed)
        assertTrue(stops[1].isNextStop)
        assertEquals(8 * 3600 + 32 * 60, stops[1].estimatedDepartureSec) // +120s live delay applied
        assertFalse(stops[2].isPassed)

        vm.onClearPolyline()
        assertNull(vm.uiState.value.selectedVehicle)
        assertTrue(vm.uiState.value.highlightedPolyline.isEmpty())
    }

    @Test
    fun `filter changes and region switch update state and counts accurately`() = runTest {
        val repo = FakeMapDataRepository()
        repo.vehicles = listOf(
            VehiclePosition("v_tram", RegionRegistry.REGION_BRNO_JMK, "1", routeType = RouteType.TRAM, lat = 49.19, lon = 16.61, source = VehiclePositionSource.LIVE_GPS, timestampEpochMs = 1L),
            VehiclePosition("v_bus", RegionRegistry.REGION_BRNO_JMK, "44", routeType = RouteType.BUS, lat = 49.20, lon = 16.62, source = VehiclePositionSource.SCHEDULE_ESTIMATED, timestampEpochMs = 1L),
        )

        val vm = createViewModel(repo)
        vm.refreshVehiclesOnce()
        advanceUntilIdle()

        assertEquals(2, vm.uiState.value.filteredVehicles.size)
        assertEquals(1, vm.uiState.value.liveVehicleCount)
        assertEquals(1, vm.uiState.value.estimatedVehicleCount)

        vm.onSelectFilterCategory(MapFilterCategory.TRAM)
        assertEquals(listOf("v_tram"), vm.uiState.value.filteredVehicles.map { it.vehicleId })
        assertEquals(1, vm.uiState.value.liveVehicleCount)
        assertEquals(0, vm.uiState.value.estimatedVehicleCount)

        vm.onSelectFilterCategory(MapFilterCategory.ALL)
        vm.onSelectRouteFilter("44")
        assertEquals(listOf("v_bus"), vm.uiState.value.filteredVehicles.map { it.vehicleId })

        vm.onClearRouteFilter()
        assertEquals(2, vm.uiState.value.filteredVehicles.size)

        // Switch region viewport to Trenčín
        vm.onSwitchRegion(RegionRegistry.REGION_TRENCIN_TSK)
        advanceUntilIdle()
        assertEquals(RegionRegistry.REGION_TRENCIN_TSK, vm.uiState.value.activeRegionId)
        val cam = vm.uiState.value.cameraTarget!!
        assertTrue(cam.lat in 48.49..49.32)
        assertTrue(cam.lon in 17.35..18.80)
    }

    @Test
    fun `applyNavArgs handles highlightRoutePolyline focusStopId and trackTripId`() = runTest {
        val repo = FakeMapDataRepository()
        val stop = Stop("stop_hl", "Hlavní nádraží", "hlavni nadrazi", 49.1905, 16.6130)
        repo.stopsInBounds = listOf(stop)
        val trackedVehicle = VehiclePosition(
            vehicleId = "veh_tracked",
            regionId = RegionRegistry.REGION_BRNO_JMK,
            routeShortName = "8",
            routeType = RouteType.TRAM,
            tripId = "trip_8",
            headsign = "Líšeň",
            lat = 49.198,
            lon = 16.625,
            source = VehiclePositionSource.LIVE_GPS,
            timestampEpochMs = 10_000L,
        )
        repo.vehicles = listOf(trackedVehicle)
        repo.routeContext = VehicleRouteContext(
            polyline = listOf(GeoPoint(49.19, 16.61), GeoPoint(49.198, 16.625)),
            timelineStops = emptyList(),
        )

        val vm = createViewModel(repo)
        val navPolyline = listOf(GeoPoint(49.19, 16.61), GeoPoint(49.20, 16.62), GeoPoint(49.21, 16.63))
        vm.applyNavArgs(
            MapNavArgs(
                regionId = RegionRegistry.REGION_BRNO_JMK,
                filterRouteShortName = "8",
                highlightRoutePolyline = navPolyline,
            )
        )
        advanceUntilIdle()
        assertEquals("8", vm.uiState.value.filter.routeShortName)
        assertEquals(navPolyline, vm.uiState.value.highlightedPolyline)

        vm.applyNavArgs(MapNavArgs(focusStopId = "stop_hl"))
        advanceUntilIdle()
        assertEquals("stop_hl", vm.uiState.value.selectedStop?.stop?.stopId)
        assertEquals(49.1905, vm.uiState.value.cameraTarget!!.lat, 1e-4)

        vm.applyNavArgs(MapNavArgs(trackTripId = "trip_8"))
        advanceUntilIdle()
        assertEquals("veh_tracked", vm.uiState.value.selectedVehicle?.vehicle?.vehicleId)
        assertEquals(2, vm.uiState.value.highlightedPolyline.size)
    }

    @Test
    fun `buildVehicleStopEtas handles overnight midnight spillover past 24h`() {
        val nightVehicle = VehiclePosition(
            vehicleId = "veh_n99",
            regionId = RegionRegistry.REGION_BRNO_JMK,
            routeShortName = "N99",
            routeType = RouteType.BUS,
            lat = 49.19,
            lon = 16.61,
            delaySeconds = 0,
            source = VehiclePositionSource.LIVE_GPS,
            timestampEpochMs = 10_000L,
        )
        val timeline = listOf(
            TripTimelineStop(1, "s1", "Hlavní nádraží", null, 86_700, 86_700, 49.19, 16.61, 1), // 24:05
            TripTimelineStop(2, "s2", "Česká", null, 87_600, 87_600, 49.195, 16.605, 1),       // 24:20
            TripTimelineStop(3, "s3", "Technologický park", null, 88_200, 88_200, 49.22, 16.58, 1), // 24:30
        )

        // Wall-clock time 00:15 (900s) -> effective 87_300s (24:15), so s1 is passed and s2 is next
        val etas = MapViewModel.buildVehicleStopEtas(timeline, nightVehicle, nowSec = 900)
        assertTrue(etas[0].isPassed)
        assertTrue(etas[1].isNextStop)
        assertFalse(etas[2].isPassed)
    }

    @Test
    fun `fresh install with zero installed regions reports isRegionInstalled false`() = runTest {
        val repo = FakeMapDataRepository()
        repo.installedRegionsFlow.value = emptySet()

        val vm = createViewModel(repo)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isRegionInstalled)

        repo.installedRegionsFlow.value = setOf(RegionRegistry.REGION_BRNO_JMK)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isRegionInstalled)

        vm.onSwitchRegion(RegionRegistry.REGION_TRENCIN_TSK)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isRegionInstalled)
    }

    @Test
    fun `tapping map near a stop opens its departures and tapping empty space dismisses sheet`() = runTest {
        val repo = FakeMapDataRepository()
        val ceska = Stop("stop_ceska", "Česká", "ceska", 49.1976, 16.6056, platformCode = "1")
        repo.nearestStop = ceska
        repo.departuresByStop = listOf(
            Departure(
                tripId = "trip_12",
                routeId = "r12",
                routeShortName = "12",
                routeType = RouteType.TRAM,
                headsign = "Technologický park",
                stopId = "stop_ceska",
                platformCode = "1",
                scheduledDepartureSec = 8 * 3600 + 34 * 60,
                serviceDate = 20260415,
                effectiveTimeSec = 8 * 3600 + 34 * 60,
            )
        )

        val vm = createViewModel(repo)
        advanceUntilIdle()

        // Tap near Česká on the basemap at zoom 15.0 -> snaps & loads departures
        vm.onMapCoordinateClicked(49.1977, 16.6057, zoom = 15.0)
        advanceUntilIdle()

        val selected = vm.uiState.value.selectedStop
        assertNotNull(selected)
        assertEquals("Česká", selected!!.stop.stopName)
        assertEquals(1, selected.departures.size)
        assertEquals("12", selected.departures.first().routeShortName)

        // Subsequent vehicle poll refreshes live delay on the open stop departure sheet
        repo.vehicles = listOf(
            VehiclePosition(
                vehicleId = "veh_12",
                regionId = RegionRegistry.REGION_BRNO_JMK,
                routeShortName = "12",
                routeType = RouteType.TRAM,
                tripId = "trip_12",
                headsign = "Technologický park",
                lat = 49.196,
                lon = 16.606,
                delaySeconds = 120,
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 16_000L,
            )
        )
        vm.refreshVehiclesOnce()
        advanceUntilIdle()

        val refreshedDep = vm.uiState.value.selectedStop!!.departures.first()
        assertEquals(120, refreshedDep.delaySeconds)
        assertTrue(refreshedDep.isRealtime)

        // Tapping empty space with no nearby stop dismisses the bottom sheet
        repo.nearestStop = null
        vm.onMapCoordinateClicked(49.1500, 16.5000, zoom = 15.0)
        advanceUntilIdle()
        assertNull(vm.uiState.value.selectedStop)
    }

    @Test
    fun `onUserLocationUpdated updates blue dot with optional camera centering and rejects sentinel coords`() = runTest {
        val repo = FakeMapDataRepository()
        val vm = createViewModel(repo)
        val initialCameraId = vm.uiState.value.cameraTarget?.requestId

        // Invalid sentinel (0, 0) must be ignored
        vm.onUserLocationUpdated(0.0, 0.0, moveCamera = true)
        assertNull(vm.uiState.value.userLocation)
        assertEquals(initialCameraId, vm.uiState.value.cameraTarget?.requestId)

        // First GPS fix with moveCamera = true updates both userLocation and cameraTarget
        vm.onUserLocationUpdated(49.1976, 16.6056, moveCamera = true)
        assertEquals(GeoPoint(49.1976, 16.6056), vm.uiState.value.userLocation)
        val centeredCamera = vm.uiState.value.cameraTarget!!
        assertEquals(49.1976, centeredCamera.lat, 1e-4)
        assertEquals(16.6056, centeredCamera.lon, 1e-4)
        assertEquals(MapViewModel.USER_LOCATION_ZOOM, centeredCamera.zoom, 1e-4)

        // Subsequent passive GPS updates refresh dot without hijacking the user's panned camera
        val afterCenterCameraId = centeredCamera.requestId
        vm.onUserLocationUpdated(49.1982, 16.6061, moveCamera = false)
        assertEquals(GeoPoint(49.1982, 16.6061), vm.uiState.value.userLocation)
        assertEquals(afterCenterCameraId, vm.uiState.value.cameraTarget?.requestId)
    }

    @Test
    fun `bikeshare layer toggle fetches stations, selects station dismissing stop sheet, and updates on region switch`() = runTest {
        val repo = FakeMapDataRepository()
        val brnoStation = BikeshareStation(
            stationId = "nb_brno_1",
            providerName = "nextbike Brno",
            name = "Česká",
            lat = 49.1976,
            lon = 16.6056,
            bikesAvailable = 9,
            docksAvailable = 4,
        )
        val prahaStation = BikeshareStation(
            stationId = "nb_praha_1",
            providerName = "nextbike Praha",
            name = "Muzeum",
            lat = 50.0797,
            lon = 14.4302,
            bikesAvailable = 5,
            docksAvailable = 8,
        )
        repo.bikeshareStationsByRegion[RegionRegistry.REGION_BRNO_JMK] = listOf(brnoStation)
        repo.bikeshareStationsByRegion[RegionRegistry.REGION_CZ_PRAHA_PID] = listOf(prahaStation)
        repo.stopsInBounds = listOf(Stop("s1", "Česká", "ceska", 49.1976, 16.6056))

        val vm = createViewModel(repo)
        advanceUntilIdle()

        // Brno has GBFS configured; layer starts off
        assertTrue(vm.uiState.value.hasBikeshareInRegion)
        assertFalse(vm.uiState.value.showBikeshareLayer)
        assertTrue(vm.uiState.value.bikeshareStations.isEmpty())

        // Open a stop sheet first, then toggle bikeshare ON and select a station
        vm.onStopClicked("s1")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.selectedStop)

        vm.onToggleBikeshareLayer()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.showBikeshareLayer)
        assertEquals(listOf("nb_brno_1"), vm.uiState.value.bikeshareStations.map { it.stationId })

        vm.onBikeshareStationClicked("nb_brno_1")
        assertEquals("nb_brno_1", vm.uiState.value.selectedBikeshareStation?.stationId)
        assertNull(vm.uiState.value.selectedStop)
        assertNull(vm.uiState.value.selectedVehicle)

        // Switching to Praha keeps layer enabled and reloads Prague stations
        vm.onSwitchRegion(RegionRegistry.REGION_CZ_PRAHA_PID)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.hasBikeshareInRegion)
        assertNull(vm.uiState.value.selectedBikeshareStation)
        assertEquals(listOf("nb_praha_1"), vm.uiState.value.bikeshareStations.map { it.stationId })

        // Switching to Trenčín (no GBFS) hides the bikeshare filter chip and clears stations
        vm.onSwitchRegion(RegionRegistry.REGION_TRENCIN_TSK)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.hasBikeshareInRegion)
        assertTrue(vm.uiState.value.bikeshareStations.isEmpty())

        // Toggling OFF clears selection cleanly
        vm.onToggleBikeshareLayer()
        assertFalse(vm.uiState.value.showBikeshareLayer)
        assertNull(vm.uiState.value.selectedBikeshareStation)
    }

    @Test
    fun `occupancyStatus propagates from live vehicle to stop departures and maps to badge levels`() = runTest {
        val repo = FakeMapDataRepository()
        val stop = Stop("stop_occ", "Hlavní nádraží", "hlavni nadrazi", 49.1905, 16.6130)
        repo.stopsInBounds = listOf(stop)
        repo.departuresByStop = listOf(
            Departure(
                tripId = "trip_occ_1",
                routeId = "r1",
                routeShortName = "1",
                routeType = RouteType.TRAM,
                headsign = "Bystrc",
                stopId = "stop_occ",
                scheduledDepartureSec = 8 * 3600 + 35 * 60,
                serviceDate = 20260415,
                effectiveTimeSec = 8 * 3600 + 35 * 60,
            ),
            Departure(
                tripId = "trip_occ_2",
                routeId = "r2",
                routeShortName = "2",
                routeType = RouteType.TRAM,
                headsign = "Stará osada",
                stopId = "stop_occ",
                scheduledDepartureSec = 8 * 3600 + 40 * 60,
                serviceDate = 20260415,
                effectiveTimeSec = 8 * 3600 + 40 * 60,
            ),
        )
        repo.vehicles = listOf(
            VehiclePosition(
                vehicleId = "v1",
                regionId = RegionRegistry.REGION_BRNO_JMK,
                routeShortName = "1",
                routeType = RouteType.TRAM,
                tripId = "trip_occ_1",
                headsign = "Bystrc",
                lat = 49.19,
                lon = 16.61,
                delaySeconds = 60,
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 10_000L,
                occupancyStatus = OccupancyStatus.STANDING_ROOM_ONLY,
            ),
            // Live vehicle with occupancy even when delaySeconds is null
            VehiclePosition(
                vehicleId = "v2",
                regionId = RegionRegistry.REGION_BRNO_JMK,
                routeShortName = "2",
                routeType = RouteType.TRAM,
                tripId = "trip_occ_2",
                headsign = "Stará osada",
                lat = 49.191,
                lon = 16.612,
                delaySeconds = null,
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 10_000L,
                occupancyStatus = OccupancyStatus.FULL,
            ),
        )

        val vm = createViewModel(repo)
        vm.refreshVehiclesOnce()
        advanceUntilIdle()

        vm.onStopClicked("stop_occ")
        advanceUntilIdle()

        val deps = vm.uiState.value.selectedStop!!.departures
        assertEquals(OccupancyStatus.STANDING_ROOM_ONLY, deps.first { it.tripId == "trip_occ_1" }.occupancyStatus)
        assertEquals(OccupancyStatus.FULL, deps.first { it.tripId == "trip_occ_2" }.occupancyStatus)

        // Verify complete OccupancyStatus -> OccupancyBadgeLevel mapping
        assertEquals(OccupancyBadgeLevel.NONE, OccupancyStatus.UNKNOWN.toBadgeLevel())
        assertEquals(OccupancyBadgeLevel.MANY_SEATS, OccupancyStatus.EMPTY.toBadgeLevel())
        assertEquals(OccupancyBadgeLevel.MANY_SEATS, OccupancyStatus.MANY_SEATS_AVAILABLE.toBadgeLevel())
        assertEquals(OccupancyBadgeLevel.FEW_SEATS, OccupancyStatus.FEW_SEATS_AVAILABLE.toBadgeLevel())
        assertEquals(OccupancyBadgeLevel.STANDING, OccupancyStatus.STANDING_ROOM_ONLY.toBadgeLevel())
        assertEquals(OccupancyBadgeLevel.FULL, OccupancyStatus.CRUSHED_STANDING_ROOM_ONLY.toBadgeLevel())
        assertEquals(OccupancyBadgeLevel.FULL, OccupancyStatus.FULL.toBadgeLevel())
        assertEquals(OccupancyBadgeLevel.FULL, OccupancyStatus.NOT_ACCEPTING_PASSENGERS.toBadgeLevel())
    }

    @Test
    fun `stop selection matches PID metro elevator outages diacritic-insensitively`() = runTest {
        val repo = FakeMapDataRepository()
        val muzeumStop = Stop("pid_muzeum_a", "Muzeum - A", "muzeum a", 50.0797, 14.4302)
        val florencStop = Stop("pid_florenc", "Florenc", "florenc", 50.0903, 14.4394)
        repo.stopsInBounds = listOf(muzeumStop, florencStop)
        repo.elevatorOutagesByRegion[RegionRegistry.REGION_CZ_PRAHA_PID] = listOf(
            ElevatorOutage(
                id = "dpp_muzeum_0",
                stationName = "Muzeum",
                description = "Výtah z nástupiště A do vestibulu mimo provoz",
                validToIso = "2026-12-31",
            ),
            ElevatorOutage(
                id = "dpp_mustek_0",
                stationName = "Můstek",
                description = "Výtah směr Václavské náměstí mimo provoz",
            ),
        )

        val vm = createViewModel(repo)
        vm.onSwitchRegion(RegionRegistry.REGION_CZ_PRAHA_PID)
        advanceUntilIdle()

        assertEquals(2, vm.uiState.value.elevatorOutages.size)

        vm.onStopClicked("pid_muzeum_a")
        advanceUntilIdle()
        val muzeumOutages = vm.uiState.value.selectedStop!!.elevatorOutages
        assertEquals(listOf("dpp_muzeum_0"), muzeumOutages.map { it.id })

        vm.onStopClicked("pid_florenc")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.selectedStop!!.elevatorOutages.isEmpty())
    }

    @Test
    fun `vehicle polling keeps full region scope without viewport bbox clipping so icons never disappear on pan`() = runTest {
        val repo = FakeMapDataRepository()
        repo.vehicles = listOf(
            VehiclePosition("v_near", RegionRegistry.REGION_BRNO_JMK, "21", routeType = RouteType.TROLLEYBUS, lat = 49.180, lon = 16.650, source = VehiclePositionSource.LIVE_GPS, timestampEpochMs = 1L),
            VehiclePosition("v_far", RegionRegistry.REGION_BRNO_JMK, "1", routeType = RouteType.TRAM, lat = 49.225, lon = 16.580, source = VehiclePositionSource.LIVE_GPS, timestampEpochMs = 1L),
        )

        val vm = createViewModel(repo)
        vm.onViewportChanged(BoundingBox(49.175, 16.645, 49.185, 16.655), zoom = 16.0)
        advanceUntilIdle()
        vm.refreshVehiclesOnce()
        advanceUntilIdle()

        assertNull("Vehicle polling must pass bbox = null to keep pan/zoom instant and glitch-free", repo.lastVehicleQueryBbox)
        assertEquals(2, vm.uiState.value.filteredVehicles.size)
    }

    @Test
    fun `dismissing vehicle sheet keeps highlighted route and vehicle metadata and reopen restores sheet`() = runTest {
        val repo = FakeMapDataRepository()
        repo.vehicles = listOf(
            VehiclePosition(
                vehicleId = "veh_33",
                regionId = RegionRegistry.REGION_BRNO_JMK,
                routeShortName = "33",
                routeType = RouteType.TROLLEYBUS,
                tripId = "trip_33",
                headsign = "Slatina, sídliště",
                lat = 49.182,
                lon = 16.685,
                delaySeconds = 120,
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 10_000L,
            )
        )
        val poly = listOf(GeoPoint(49.182, 16.685), GeoPoint(49.185, 16.695))
        repo.routeContext = VehicleRouteContext(polyline = poly, timelineStops = emptyList(), routeColorHex = "#2E7D32")

        val vm = createViewModel(repo)
        vm.refreshVehiclesOnce()
        advanceUntilIdle()

        vm.onVehicleClicked("veh_33")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.selectedVehicle)
        assertEquals("veh_33", vm.uiState.value.highlightedVehicleId)
        assertEquals("33", vm.uiState.value.highlightedRouteShortName)
        assertEquals("Slatina, sídliště", vm.uiState.value.highlightedRouteHeadsign)

        // Swiping down the bottom sheet closes the sheet while preserving the highlighted route & vehicle id
        vm.onDismissBottomSheet()
        assertNull(vm.uiState.value.selectedVehicle)
        assertEquals(poly, vm.uiState.value.highlightedPolyline)
        assertEquals("veh_33", vm.uiState.value.highlightedVehicleId)
        assertEquals("33", vm.uiState.value.highlightedRouteShortName)

        // Tapping the mini-pill reopens the vehicle detail sheet
        vm.onReopenHighlightedVehicle()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.selectedVehicle)
        assertEquals("veh_33", vm.uiState.value.selectedVehicle!!.vehicle.vehicleId)
    }

    @Test
    fun `map quick search ranks exact line match first and 1-tap schedule update banner clears on update`() = runTest {
        val repo = FakeMapDataRepository()
        repo.scheduleMismatch = true
        repo.remoteUpdateSizeBytes = 22L * 1_048_576L
        repo.vehicles = listOf(
            VehiclePosition("v33_a", RegionRegistry.REGION_BRNO_JMK, "33", routeType = RouteType.TROLLEYBUS, headsign = "Slatina", lat = 49.18, lon = 16.68, source = VehiclePositionSource.LIVE_GPS, timestampEpochMs = 1L),
            VehiclePosition("v33_b", RegionRegistry.REGION_BRNO_JMK, "33", routeType = RouteType.TROLLEYBUS, headsign = "Hlavní nádraží", lat = 49.19, lon = 16.62, source = VehiclePositionSource.LIVE_GPS, timestampEpochMs = 1L),
            VehiclePosition("v3", RegionRegistry.REGION_BRNO_JMK, "3", routeType = RouteType.TRAM, headsign = "Bystrc", lat = 49.20, lon = 16.60, source = VehiclePositionSource.LIVE_GPS, timestampEpochMs = 1L),
        )

        val vm = createViewModel(repo)
        vm.refreshVehiclesOnce()
        advanceUntilIdle()

        // Mismatch triggers 1-tap schedule update banner
        assertTrue(vm.uiState.value.hasScheduleUpdateBanner)
        assertEquals(22L * 1_048_576L, vm.uiState.value.scheduleUpdateSizeBytes)

        // Quick search ranks exact line "3" ahead of prefix "33" even though "33" has 2 vehicles
        vm.onOpenMapSearch()
        vm.onMapSearchQueryChanged("3")
        assertEquals(listOf("3", "33"), vm.uiState.value.mapSearchRouteMatches.map { it.routeShortName })

        vm.onMapSearchSelectRoute("33")
        assertFalse(vm.uiState.value.isMapSearchOpen)
        assertEquals("33", vm.uiState.value.filter.routeShortName)
        assertEquals(2, vm.uiState.value.filteredVehicles.size)

        // Triggering 1-tap update clears banner and refreshes live vehicles
        vm.onTriggerScheduleUpdateFromMap()
        advanceUntilIdle()
        assertEquals(1, repo.updateRegionCalledCount)
        assertFalse(vm.uiState.value.hasScheduleUpdateBanner)
    }

    @Test
    fun `map quick search loads stop matches, selects stop focusing camera, and banner dismissal persists across polls`() = runTest {
        val repo = FakeMapDataRepository()
        val ceskaStop = Stop("U1664Z1", "Česká", "ceska", 49.1976, 16.6056, platformCode = "1")
        val ceskaGroup = StopGroup(ceskaStop, listOf(ceskaStop))
        repo.stopsInBounds = listOf(ceskaStop)
        repo.stopSearchMatches = listOf(ceskaGroup)
        repo.scheduleMismatch = true
        repo.remoteUpdateSizeBytes = 15L * 1_048_576L
        repo.vehicles = listOf(
            VehiclePosition("v1", RegionRegistry.REGION_BRNO_JMK, "1", routeType = RouteType.TRAM, headsign = "Bystrc", lat = 49.19, lon = 16.61, source = VehiclePositionSource.LIVE_GPS, timestampEpochMs = 1L),
        )

        val vm = createViewModel(repo)
        vm.refreshVehiclesOnce()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.hasScheduleUpdateBanner)

        // Dismissing the update banner keeps it hidden even after subsequent vehicle polls
        vm.onDismissScheduleUpdateBanner()
        assertFalse(vm.uiState.value.hasScheduleUpdateBanner)
        vm.refreshVehiclesOnce()
        advanceUntilIdle()
        assertFalse("Dismissed schedule update banner must not reappear on subsequent polls", vm.uiState.value.hasScheduleUpdateBanner)

        // Quick search debounces and returns stop matches; selecting a stop closes search and focuses camera
        vm.onOpenMapSearch()
        vm.onMapSearchQueryChanged("Čes")
        advanceUntilIdle()
        assertEquals(listOf("U1664Z1"), vm.uiState.value.mapSearchStopMatches.map { it.primaryStop.stopId })

        vm.onMapSearchSelectStop(ceskaGroup)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isMapSearchOpen)
        assertEquals("", vm.uiState.value.mapSearchQuery)
        assertTrue(vm.uiState.value.mapSearchStopMatches.isEmpty())
        assertEquals("U1664Z1", vm.uiState.value.selectedStop?.stop?.stopId)
        assertEquals(49.1976, vm.uiState.value.cameraTarget!!.lat, 1e-4)
    }

    @Test
    fun `onUserLocationUpdated auto-switches installed region from Brno to Trencin and back while respecting explicit override`() = runTest {
        val repo = FakeMapDataRepository()
        repo.installedRegionsFlow.value = setOf(
            RegionRegistry.REGION_BRNO_JMK,
            RegionRegistry.REGION_TRENCIN_TSK,
            RegionRegistry.REGION_SK_NATIONAL_RAIL,
            RegionRegistry.REGION_CZ_NATIONAL_RAIL,
        )
        val vm = createViewModel(repo)
        advanceUntilIdle()
        assertEquals(RegionRegistry.REGION_BRNO_JMK, vm.uiState.value.activeRegionId)

        // GPS moves outside Brno bbox into Trenčín -> prefers sk_trencin_tsk over sk_national_rail
        vm.onUserLocationUpdated(lat = 48.8945, lon = 18.0444, moveCamera = true)
        advanceUntilIdle()
        assertEquals(RegionRegistry.REGION_TRENCIN_TSK, vm.uiState.value.activeRegionId)
        assertEquals(RegionRegistry.REGION_TRENCIN_TSK, repo.activeRegionFlow.value)
        assertEquals(48.8945, vm.uiState.value.cameraTarget!!.lat, 1e-4)
        assertEquals(18.0444, vm.uiState.value.cameraTarget!!.lon, 1e-4)

        // GPS moves back to Brno -> prefers cz_brno_jmk over cz_national_rail
        vm.onUserLocationUpdated(lat = 49.1951, lon = 16.6068, moveCamera = false)
        advanceUntilIdle()
        assertEquals(RegionRegistry.REGION_BRNO_JMK, vm.uiState.value.activeRegionId)
        assertEquals(RegionRegistry.REGION_BRNO_JMK, repo.activeRegionFlow.value)

        // Manual region switch on Map sets explicit override -> passive GPS does not yank region away
        vm.onSwitchRegion(RegionRegistry.REGION_TRENCIN_TSK)
        advanceUntilIdle()
        vm.onUserLocationUpdated(lat = 49.1951, lon = 16.6068, moveCamera = false)
        advanceUntilIdle()
        assertEquals(RegionRegistry.REGION_TRENCIN_TSK, vm.uiState.value.activeRegionId)

        // Explicit recenter on user clears manual override and switches back to user's installed region
        vm.onRecenterToUserLocation(lat = 49.1951, lon = 16.6068)
        advanceUntilIdle()
        assertEquals(RegionRegistry.REGION_BRNO_JMK, vm.uiState.value.activeRegionId)
    }
}
