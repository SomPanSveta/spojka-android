package dev.spojka.transit.feature.departures

import dev.spojka.transit.core.database.region.ServiceDayKind
import dev.spojka.transit.core.database.region.StopTimetableGrid
import dev.spojka.transit.core.database.region.TripTimelineStop
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.OccupancyStatus
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeparturesLogicTest {

    private fun sampleDeparture(
        tripId: String,
        line: String,
        headsign: String,
        platform: String?,
        effectiveSec: Int,
        routeType: RouteType = RouteType.TRAM,
    ) = Departure(
        tripId = tripId,
        routeId = "R_$line",
        routeShortName = line,
        routeType = routeType,
        headsign = headsign,
        stopId = "S_$platform",
        platformCode = platform,
        scheduledDepartureSec = effectiveSec,
        serviceDate = 20261230,
        effectiveTimeSec = effectiveSec,
        wheelchairAccessible = true,
    )

    @Test
    fun `mergeLiveDelays overlays delays without mutating scheduled order unfairly`() {
        val dep1 = sampleDeparture("T1", "1", "Bystrc", "A", 36_000) // 10:00
        val dep2 = sampleDeparture("T2", "12", "Komárov", "B", 36_120) // 10:02
        val dep3 = sampleDeparture("T3", "67", "Avion", "C", 36_240, RouteType.BUS) // 10:04
        val scheduled = listOf(dep1, dep2, dep3)

        val vehicles = listOf(
            // T1 is +4 min late -> 10:04 (36240)
            VehiclePosition(
                vehicleId = "V1",
                regionId = "cz_brno_jmk",
                routeShortName = "1",
                tripId = "T1",
                headsign = "Bystrc",
                lat = 49.19,
                lon = 16.61,
                delaySeconds = 240,
                isLowFloor = true,
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 1_000L,
            ),
            // T2 is -1 min early -> 10:01 (36060)
            VehiclePosition(
                vehicleId = "V2",
                regionId = "cz_brno_jmk",
                routeShortName = "12",
                tripId = "T2",
                headsign = "Komárov",
                lat = 49.19,
                lon = 16.61,
                delaySeconds = -60,
                isLowFloor = false,
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 1_000L,
            ),
            // T3 only has schedule-estimated position (should stay scheduled, not marked realtime delay)
            VehiclePosition(
                vehicleId = "est_T3",
                regionId = "cz_brno_jmk",
                routeShortName = "67",
                tripId = "T3",
                lat = 49.19,
                lon = 16.61,
                delaySeconds = null,
                source = VehiclePositionSource.SCHEDULE_ESTIMATED,
                timestampEpochMs = 1_000L,
            ),
        )

        val nowSec = 35_880 // 09:58:00
        val merged = DeparturesLogic.mergeLiveDelays(scheduled, vehicles, nowSec)

        // Original scheduled list must remain completely unmutated
        assertEquals(listOf("T1", "T2", "T3"), scheduled.map { it.tripId })

        // Merged order by live time: T2 (10:01), then T1 (10:04, earlier scheduled tie-breaker), then T3 (10:04)
        assertEquals(listOf("T2", "T1", "T3"), merged.map { it.departure.tripId })

        val t2Row = merged[0]
        assertTrue(t2Row.isRealtime)
        assertEquals(-60, t2Row.delaySeconds)
        assertEquals("10:01", t2Row.formattedClockTime)
        assertEquals(3, t2Row.countdownMinutes)

        val t1Row = merged[1]
        assertTrue(t1Row.isRealtime)
        assertEquals(240, t1Row.delaySeconds)
        assertEquals("10:04", t1Row.formattedClockTime)
        assertEquals(6, t1Row.countdownMinutes)

        val t3Row = merged[2]
        assertFalse(t3Row.isRealtime)
        assertNull(t3Row.delaySeconds)
        assertEquals(VehiclePositionSource.SCHEDULE_ESTIMATED, t3Row.vehicleSource)
    }

    @Test
    fun `applyFilters filters by line, direction, and platform and resets cleanly`() {
        val rows = DeparturesLogic.mergeLiveDelays(
            scheduled = listOf(
                sampleDeparture("T1", "1", "Bystrc", "1", 36_000),
                sampleDeparture("T2", "1", "Řečkovice", "2", 36_120),
                sampleDeparture("T3", "12", "Komárov", "1", 36_180),
            ),
            vehicles = emptyList(),
            nowSec = 35_900,
        )

        val byLine = DeparturesLogic.applyFilters(rows, DepartureFilterState(selectedLine = "1"))
        assertEquals(listOf("T1", "T2"), byLine.map { it.departure.tripId })

        val byLineAndHeadsign = DeparturesLogic.applyFilters(
            rows,
            DepartureFilterState(selectedLine = "1", selectedHeadsign = "Řečkovice"),
        )
        assertEquals(listOf("T2"), byLineAndHeadsign.map { it.departure.tripId })

        val byPlatform = DeparturesLogic.applyFilters(rows, DepartureFilterState(selectedPlatform = "1"))
        assertEquals(listOf("T1", "T3"), byPlatform.map { it.departure.tripId })

        val reset = DeparturesLogic.applyFilters(rows, DepartureFilterState())
        assertEquals(3, reset.size)
    }

    @Test
    fun `filterRelevantAlerts matches by stopId or departing line short name`() {
        val alerts = listOf(
            ServiceAlert("A1", "cz_brno_jmk", "Výluka 1", "Desc", affectedRouteShortNames = listOf("1", "2")),
            ServiceAlert("A2", "cz_brno_jmk", "Výluka 99", "Desc", affectedRouteShortNames = listOf("99")),
            ServiceAlert("A3", "cz_brno_jmk", "Přesun zastávky", "Desc", affectedStopIds = listOf("S_A")),
        )

        val relevant = DeparturesLogic.filterRelevantAlerts(
            alerts = alerts,
            stopIds = setOf("S_A"),
            departingLines = setOf("1", "12"),
        )
        assertEquals(listOf("A1", "A3"), relevant.map { it.id })
    }

    @Test
    fun `buildTripTimelineRows classifies passed, current, upcoming and propagates live delay`() {
        val stops = listOf(
            TripTimelineStop(1, "S1", "Hlavní nádraží", "1", 36_000, 36_000, 49.190, 16.612, 1),
            TripTimelineStop(2, "S2", "Malinovského náměstí", "2", 36_180, 36_180, 49.194, 16.614, 1),
            TripTimelineStop(3, "S3", "Česká", "1", 36_360, 36_360, 49.198, 16.606, 1),
        )
        val liveVehicle = VehiclePosition(
            vehicleId = "V10",
            regionId = "cz_brno_jmk",
            routeShortName = "1",
            tripId = "T1",
            lat = 49.193,
            lon = 16.613,
            delaySeconds = 180, // +3 min delay
            nextStopId = "S2",
            source = VehiclePositionSource.LIVE_GPS,
            timestampEpochMs = 1_000L,
        )

        val rows = DeparturesLogic.buildTripTimelineRows(
            stops = stops,
            nowSec = 36_200,
            matchedVehicle = liveVehicle,
        )

        assertEquals(3, rows.size)
        assertEquals(TripStopStatus.PASSED, rows[0].status)
        assertEquals(TripStopStatus.CURRENT, rows[1].status)
        assertEquals(TripStopStatus.UPCOMING, rows[2].status)

        // S3 scheduled 10:06:00 (36360) + 3 min (180s) -> 10:09
        assertEquals(36_540, rows[2].liveDepartureSec)
        assertEquals("10:09", rows[2].formattedTime)
        assertTrue(rows[2].isRealtime)
        assertEquals(180, rows[2].delaySeconds)

        // Initial scroll index shows 1 passed stop before CURRENT stop for context
        assertEquals(0, DeparturesLogic.initialTimelineScrollIndex(rows))
        val laterRows = DeparturesLogic.buildTripTimelineRows(
            stops = listOf(
                TripTimelineStop(1, "S1", "Čertova rokle", null, 36_000, 36_000, 49.22, 16.62, 1),
                TripTimelineStop(2, "S2", "Halasovo náměstí", null, 36_060, 36_060, 49.21, 16.62, 1),
                TripTimelineStop(3, "S3", "Fügnerova", null, 36_120, 36_120, 49.21, 16.61, 1),
                TripTimelineStop(4, "S4", "Česká", null, 36_300, 36_300, 49.19, 16.60, 1),
            ),
            nowSec = 36_250,
            matchedVehicle = liveVehicle.copy(nextStopId = null, lastStopId = "S4", isAtStop = false),
        )
        assertEquals(TripStopStatus.CURRENT, laterRows[3].status)
        assertEquals(2, DeparturesLogic.initialTimelineScrollIndex(laterRows))
    }

    @Test
    fun `buildStopPoleGridRows sorts hours and minutes and highlights single next departure`() {
        val grid = StopTimetableGrid(
            stopId = "ST1",
            routeId = "R1",
            directionId = 0,
            serviceDayKind = ServiceDayKind.WORKDAYS,
            departuresByHour = mapOf(
                9 to listOf(35, 5, 20),
                8 to listOf(45, 15),
            ),
            headsign = "Bystrc",
        )

        // Current time 08:50 -> next departure should be 09:05 ONLY
        val rows = DeparturesLogic.buildStopPoleGridRows(grid, nowSec = 8 * 3600 + 50 * 60)
        assertEquals(listOf(8, 9), rows.map { it.hour })
        assertEquals(listOf(15, 45), rows[0].minutes.map { it.minute })
        assertEquals(listOf(5, 20, 35), rows[1].minutes.map { it.minute })

        assertTrue(rows[0].minutes.none { it.isNextDeparture })
        assertTrue(rows[1].minutes[0].isNextDeparture)
        assertFalse(rows[1].minutes[1].isNextDeparture)
        assertFalse(rows[1].minutes[2].isNextDeparture)
    }

    @Test
    fun `mergeLiveDelays propagates occupancyStatus from live GPS vehicles and classifyOccupancy maps all tiers`() {
        val dep1 = sampleDeparture("T1", "1", "Bystrc", "1", 36_000)
        val dep2 = sampleDeparture("T2", "12", "Komárov", "2", 36_120)
        val vehicles = listOf(
            VehiclePosition(
                vehicleId = "V1",
                regionId = "cz_brno_jmk",
                routeShortName = "1",
                tripId = "T1",
                headsign = "Bystrc",
                lat = 49.19,
                lon = 16.61,
                delaySeconds = 60,
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = 1_000L,
                occupancyStatus = OccupancyStatus.FEW_SEATS_AVAILABLE,
            ),
            VehiclePosition(
                vehicleId = "est_T2",
                regionId = "cz_brno_jmk",
                routeShortName = "12",
                tripId = "T2",
                headsign = "Komárov",
                lat = 49.19,
                lon = 16.61,
                source = VehiclePositionSource.SCHEDULE_ESTIMATED,
                timestampEpochMs = 1_000L,
                occupancyStatus = OccupancyStatus.FULL,
            ),
        )

        val merged = DeparturesLogic.mergeLiveDelays(listOf(dep1, dep2), vehicles, nowSec = 35_900)
        val row1 = merged.first { it.departure.tripId == "T1" }
        val row2 = merged.first { it.departure.tripId == "T2" }

        assertEquals(OccupancyStatus.FEW_SEATS_AVAILABLE, row1.occupancyStatus)
        assertEquals(OccupancyStatus.FEW_SEATS_AVAILABLE, row1.departure.occupancyStatus)
        // Schedule-estimated vehicles must not overwrite occupancy status
        assertEquals(OccupancyStatus.UNKNOWN, row2.occupancyStatus)

        assertEquals(DepartureOccupancyLevel.NONE, DeparturesLogic.classifyOccupancy(OccupancyStatus.UNKNOWN))
        assertEquals(DepartureOccupancyLevel.MANY_SEATS, DeparturesLogic.classifyOccupancy(OccupancyStatus.EMPTY))
        assertEquals(DepartureOccupancyLevel.MANY_SEATS, DeparturesLogic.classifyOccupancy(OccupancyStatus.MANY_SEATS_AVAILABLE))
        assertEquals(DepartureOccupancyLevel.FEW_SEATS, DeparturesLogic.classifyOccupancy(OccupancyStatus.FEW_SEATS_AVAILABLE))
        assertEquals(DepartureOccupancyLevel.STANDING, DeparturesLogic.classifyOccupancy(OccupancyStatus.STANDING_ROOM_ONLY))
        assertEquals(DepartureOccupancyLevel.FULL, DeparturesLogic.classifyOccupancy(OccupancyStatus.CRUSHED_STANDING_ROOM_ONLY))
        assertEquals(DepartureOccupancyLevel.FULL, DeparturesLogic.classifyOccupancy(OccupancyStatus.FULL))
        assertEquals(DepartureOccupancyLevel.FULL, DeparturesLogic.classifyOccupancy(OccupancyStatus.NOT_ACCEPTING_PASSENGERS))
    }

    @Test
    fun `filterElevatorOutagesForStop matches diacritic-insensitive metro station names`() {
        val outages = listOf(
            ElevatorOutage("e1", "Můstek", "Výtah směr Můstek B mimo provoz"),
            ElevatorOutage("e2", "Hlavní nádraží", "Plošina směr C mimo provoz"),
        )

        val matched = DeparturesLogic.filterElevatorOutagesForStop(outages, "Mustek - A")
        assertEquals(listOf("e1"), matched.map { it.id })
        assertTrue(DeparturesLogic.filterElevatorOutagesForStop(outages, "Anděl").isEmpty())
    }
}
