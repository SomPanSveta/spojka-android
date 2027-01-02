package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.StopTime
import dev.spojka.transit.core.model.Transfer
import dev.spojka.transit.core.model.Trip
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LocalRaptorRoutingEngineTest {

    private val testDate = LocalDate.of(2026, 3, 18) // Wednesday

    private fun stop(
        id: String,
        name: String,
        lat: Double,
        lon: Double,
        parentStation: String? = null,
        platformCode: String? = null,
        zoneId: String? = null,
        locationType: Int = 0,
    ) = Stop(
        stopId = id,
        stopName = name,
        stopNameAscii = name.lowercase(),
        lat = lat,
        lon = lon,
        locationType = locationType,
        parentStation = parentStation,
        platformCode = platformCode,
        zoneId = zoneId,
    )

    private fun tripSchedule(
        tripId: String,
        routeId: String,
        headsign: String,
        stopsAndTimes: List<Pair<String, String>>,
        wheelchairAccessible: Int = 1,
        bikesAllowed: Int = 0,
        timeOffsetSec: Int = 0,
        pickupOverrides: Map<Int, Int> = emptyMap(),
        dropOffOverrides: Map<Int, Int> = emptyMap(),
    ): RaptorTripSchedule {
        val stopTimes = stopsAndTimes.mapIndexed { idx, (stopId, timeStr) ->
            val sec = GtfsTime.parseToSeconds(timeStr)
            StopTime(
                tripId = tripId,
                stopSequence = idx + 1,
                stopId = stopId,
                arrivalSec = sec,
                departureSec = sec,
                pickupType = pickupOverrides[idx] ?: 0,
                dropOffType = dropOffOverrides[idx] ?: 0,
            )
        }
        return RaptorTripSchedule(
            trip = Trip(
                tripId = tripId,
                routeId = routeId,
                serviceId = "WKDAY",
                headsign = headsign,
                wheelchairAccessible = wheelchairAccessible,
                bikesAllowed = bikesAllowed,
            ),
            stopTimes = stopTimes,
            timeOffsetSec = timeOffsetSec,
        )
    }

    @Test
    fun `direct trip and multi-departure window sweep return distinct Pareto-optimal itineraries`() = runTest {
        val stops = listOf(
            stop("S1", "Hlavní nádraží", 49.1906, 16.6128, platformCode = "1", zoneId = "100"),
            stop("S2", "Malinovského náměstí", 49.1956, 16.6143, zoneId = "100"),
            stop("S3", "Česká", 49.1977, 16.6056, platformCode = "2", zoneId = "100"),
            stop("S4", "Semilasso", 49.2244, 16.5944, platformCode = "1", zoneId = "100"),
        )
        val routes = listOf(
            Route("R1", shortName = "1", routeType = RouteType.TRAM, color = "E30613"),
        )
        val trips = listOf(
            tripSchedule("T1", "R1", "Řečkovice", listOf("S1" to "08:05:00", "S2" to "08:08:00", "S3" to "08:11:00", "S4" to "08:20:00"), bikesAllowed = 1),
            tripSchedule("T2", "R1", "Řečkovice", listOf("S1" to "08:15:00", "S2" to "08:18:00", "S3" to "08:21:00", "S4" to "08:30:00")),
            tripSchedule("T3", "R1", "Řečkovice", listOf("S1" to "08:25:00", "S2" to "08:28:00", "S3" to "08:31:00", "S4" to "08:40:00")),
            tripSchedule("T4", "R1", "Řečkovice", listOf("S1" to "08:35:00", "S2" to "08:38:00", "S3" to "08:41:00", "S4" to "08:50:00")),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        val result = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.1906, 16.6128),
                destination = RoutePlace.StopPlace("S4", "Semilasso", 49.2244, 16.5944),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("08:00:00"),
                maxItineraries = 4,
            )
        )

        assertTrue("Expected Success, got $result", result is RoutingResult.Success)
        val itineraries = (result as RoutingResult.Success).itineraries
        assertEquals(4, itineraries.size)
        assertEquals(
            listOf("08:05", "08:15", "08:25", "08:35"),
            itineraries.map { GtfsTime.formatToDisplayTime(it.departureTimeSec) },
        )

        val first = itineraries.first()
        assertEquals(0, first.transferCount)
        assertEquals(listOf("100"), first.zoneIds)
        assertEquals(900, first.totalDurationSec)
        assertEquals(900, first.totalTransitSec)
        assertEquals(0, first.totalWalkSec)
        assertTrue(first.timelineSegments.isNotEmpty())
        assertEquals(1.0f, first.timelineSegments.sumOf { it.proportion.toDouble() }.toFloat(), 0.01f)

        val leg = first.transitLegs.single()
        assertEquals("T1", leg.tripId)
        assertEquals("1", leg.routeShortName)
        assertEquals("1", leg.fromPlatformCode)
        assertEquals("1", leg.toPlatformCode)
        assertEquals(2, leg.intermediateStopCount)
        assertEquals(listOf("S2", "S3"), leg.intermediateStops.map { it.stopId })
        assertTrue(leg.wheelchairAccessible)
        assertTrue(leg.bikesAllowed)
        assertEquals(4, leg.polylineCoordinates.size)
    }

    @Test
    fun `Brno IDS JMK tram to bus transfer with zones 100 and 101 and min transfer enforcement`() = runTest {
        val stops = listOf(
            stop("HLN", "Hlavní nádraží", 49.1906, 16.6128, platformCode = "3", zoneId = "100"),
            stop("KRP_T", "Královo Pole, nádraží", 49.2292, 16.6097, parentStation = "KRP_P", platformCode = "1", zoneId = "100"),
            stop("KRP_B", "Královo Pole, nádraží", 49.2296, 16.6102, parentStation = "KRP_P", platformCode = "4", zoneId = "100"),
            stop("KUR_1", "Česká u Brna", 49.2750, 16.5650, zoneId = "101"),
            stop("KUR_2", "Kuřim, železniční stanice", 49.2981, 16.5333, zoneId = "101"),
        )
        val routes = listOf(
            Route("TRAM6", shortName = "6", routeType = RouteType.TRAM, color = "009FE3"),
            Route("BUS302", shortName = "302", routeType = RouteType.BUS, color = "00A651"),
        )
        val trips = listOf(
            tripSchedule("TR6_1", "TRAM6", "Královo Pole, nádraží", listOf("HLN" to "08:00:00", "KRP_T" to "08:16:00")),
            // Too tight for 180s minTransferTimeSec (only 90s gap)
            tripSchedule("B302_TOO_EARLY", "BUS302", "Kuřim", listOf("KRP_B" to "08:17:30", "KUR_1" to "08:28:00", "KUR_2" to "08:35:00")),
            // Catchable: 240s gap (>= 180s)
            tripSchedule("B302_OK", "BUS302", "Kuřim", listOf("KRP_B" to "08:20:00", "KUR_1" to "08:31:00", "KUR_2" to "08:38:00")),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        val res = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("HLN", "Hlavní nádraží", 49.1906, 16.6128),
                destination = RoutePlace.StopPlace("KUR_2", "Kuřim, železniční stanice", 49.2981, 16.5333),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("07:55:00"),
                preferences = RoutingPreferences(minTransferTimeSec = 180),
            )
        )

        assertTrue(res is RoutingResult.Success)
        val itinerary = (res as RoutingResult.Success).itineraries.first()
        assertEquals(1, itinerary.transferCount)
        assertEquals(listOf("100", "101"), itinerary.zoneIds)
        assertEquals(listOf("TR6_1", "B302_OK"), itinerary.transitLegs.map { it.tripId })
        assertTrue(itinerary.legs.any { it is ItineraryLeg.TransferLeg && it.isSameStation })
        assertEquals("08:00", GtfsTime.formatToDisplayTime(itinerary.departureTimeSec))
        assertEquals("08:38", GtfsTime.formatToDisplayTime(itinerary.arrivalTimeSec))
    }

    @Test
    fun `two-transfer route works and respects maxTransfers direct-only filter`() = runTest {
        val stops = listOf(
            stop("A", "Stop A", 49.1900, 16.6000),
            stop("B", "Stop B", 49.1950, 16.6050),
            stop("C", "Stop C", 49.2000, 16.6100),
            stop("D", "Stop D", 49.2100, 16.6200),
        )
        val routes = listOf(
            Route("R1", shortName = "1", routeType = RouteType.TRAM),
            Route("R2", shortName = "25", routeType = RouteType.TROLLEYBUS),
            Route("R3", shortName = "44", routeType = RouteType.BUS),
        )
        val trips = listOf(
            tripSchedule("T_AB", "R1", "B", listOf("A" to "09:00:00", "B" to "09:10:00")),
            tripSchedule("T_BC", "R2", "C", listOf("B" to "09:15:00", "C" to "09:25:00")),
            tripSchedule("T_CD", "R3", "D", listOf("C" to "09:30:00", "D" to "09:42:00")),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        val twoTransferRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("A", "Stop A", 49.1900, 16.6000),
                destination = RoutePlace.StopPlace("D", "Stop D", 49.2100, 16.6200),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("08:55:00"),
                preferences = RoutingPreferences(maxTransfers = 3),
            )
        )
        assertTrue(twoTransferRes is RoutingResult.Success)
        val it = (twoTransferRes as RoutingResult.Success).itineraries.first()
        assertEquals(2, it.transferCount)
        assertEquals(listOf("T_AB", "T_BC", "T_CD"), it.transitLegs.map { it.tripId })

        // With maxTransfers = 0 (direct only), must return NoRouteFound!
        val directOnlyRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("A", "Stop A", 49.1900, 16.6000),
                destination = RoutePlace.StopPlace("D", "Stop D", 49.2100, 16.6200),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("08:55:00"),
                preferences = RoutingPreferences(maxTransfers = 0),
            )
        )
        assertTrue("Direct-only query should fail for 2-transfer route", directOnlyRes is RoutingResult.NoRouteFound)

        // With maxTransfers = 1, still unreachable!
        val oneTransferRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("A", "Stop A", 49.1900, 16.6000),
                destination = RoutePlace.StopPlace("D", "Stop D", 49.2100, 16.6200),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("08:55:00"),
                preferences = RoutingPreferences(maxTransfers = 1),
            )
        )
        assertTrue("1-transfer limit should fail for 2-transfer route", oneTransferRes is RoutingResult.NoRouteFound)
    }

    @Test
    fun `wheelchairOnly and allowedRouteTypes filters exclude non-matching trips`() = runTest {
        val stops = listOf(
            stop("A", "Česká", 49.1977, 16.6056),
            stop("B", "Technologický park", 49.2266, 16.5750),
        )
        val routes = listOf(
            Route("TRAM12", shortName = "12", routeType = RouteType.TRAM),
            Route("BUS53", shortName = "53", routeType = RouteType.BUS),
        )
        val trips = listOf(
            // Faster tram, NOT wheelchair accessible
            tripSchedule("TR12_HIGHFLOOR", "TRAM12", "Tech Park", listOf("A" to "10:00:00", "B" to "10:12:00"), wheelchairAccessible = 2),
            // Slightly later tram, wheelchair accessible
            tripSchedule("TR12_LOWFLOOR", "TRAM12", "Tech Park", listOf("A" to "10:05:00", "B" to "10:17:00"), wheelchairAccessible = 1),
            // Bus, wheelchair accessible
            tripSchedule("BUS53_LOWFLOOR", "BUS53", "Tech Park", listOf("A" to "10:08:00", "B" to "10:22:00"), wheelchairAccessible = 1),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        // Wheelchair-only skips TR12_HIGHFLOOR
        val wcRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("A", "Česká", 49.1977, 16.6056),
                destination = RoutePlace.StopPlace("B", "Technologický park", 49.2266, 16.5750),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("09:58:00"),
                preferences = RoutingPreferences(wheelchairOnly = true),
            )
        )
        assertTrue(wcRes is RoutingResult.Success)
        val wcTrips = (wcRes as RoutingResult.Success).itineraries.map { it.transitLegs.single().tripId }
        assertFalse("High-floor trip must be excluded", "TR12_HIGHFLOOR" in wcTrips)
        assertEquals("TR12_LOWFLOOR", wcTrips.first())

        // Bus-only skips both trams
        val busOnlyRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("A", "Česká", 49.1977, 16.6056),
                destination = RoutePlace.StopPlace("B", "Technologický park", 49.2266, 16.5750),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("09:58:00"),
                preferences = RoutingPreferences(allowedRouteTypes = setOf(RouteType.BUS)),
            )
        )
        assertTrue(busOnlyRes is RoutingResult.Success)
        val busOnlyTrips = (busOnlyRes as RoutingResult.Success).itineraries.map { it.transitLegs.single().tripId }
        assertEquals(listOf("BUS53_LOWFLOOR"), busOnlyTrips)
    }

    @Test
    fun `footpath transfer and GPS coordinate access and egress produce WalkLegs and TransferLegs`() = runTest {
        // S2 and S3 are ~220m apart (within 600m maxWalkDistanceMeters)
        val stops = listOf(
            stop("S1", "Origin Stop", 49.1900, 16.6000),
            stop("S2", "Transfer West", 49.2000, 16.6000),
            stop("S3", "Transfer East", 49.2000, 16.6030), // ~218m east
            stop("S4", "Dest Stop", 49.2100, 16.6030),
        )
        val routes = listOf(
            Route("R1", shortName = "10", routeType = RouteType.TRAM),
            Route("R2", shortName = "40", routeType = RouteType.BUS),
        )
        val trips = listOf(
            tripSchedule("T1", "R1", "Transfer West", listOf("S1" to "08:10:00", "S2" to "08:20:00")),
            tripSchedule("T2", "R2", "Dest Stop", listOf("S3" to "08:26:00", "S4" to "08:36:00")),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        // GPS origin ~110m south of S1, GPS destination ~110m north of S4 (with walking time enabled)
        val res = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.CoordinatePlace(49.1890, 16.6000, "Moja poloha"),
                destination = RoutePlace.CoordinatePlace(49.2110, 16.6030, "Kancelária"),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("08:00:00"),
                preferences = RoutingPreferences(
                    maxWalkDistanceMeters = 600,
                    minTransferTimeSec = 180,
                    includeWalkingTime = true,
                ),
            )
        )

        assertTrue("Expected Success, got $res", res is RoutingResult.Success)
        val it = (res as RoutingResult.Success).itineraries.first()
        assertEquals(1, it.transferCount)
        assertTrue("First leg should be WalkLeg", it.legs.first() is ItineraryLeg.WalkLeg)
        assertTrue("Last leg should be WalkLeg", it.legs.last() is ItineraryLeg.WalkLeg)
        assertTrue("Should contain TransferLeg between S2 and S3", it.legs.any {
            it is ItineraryLeg.TransferLeg && it.fromStopId == "S2" && it.toStopId == "S3" && it.distanceMeters in 180..260
        })
        assertTrue(it.totalWalkMeters > 350)
        // First WalkLeg should be right-shifted to end right at 08:10:00!
        val firstWalk = it.legs.first() as ItineraryLeg.WalkLeg
        assertEquals(GtfsTime.parseToSeconds("08:10:00"), firstWalk.endTimeSec)
        assertTrue(firstWalk.startTimeSec > GtfsTime.parseToSeconds("08:05:00"))

        // With default includeWalkingTime = false, GPS origin/destination must show exact transit times without WalkLegs
        val resNoWalk = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.CoordinatePlace(49.1890, 16.6000, "Moja poloha"),
                destination = RoutePlace.CoordinatePlace(49.2110, 16.6030, "Kancelária"),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("08:00:00"),
                preferences = RoutingPreferences(maxWalkDistanceMeters = 600, minTransferTimeSec = 180),
            )
        )
        assertTrue("Expected Success without walking time, got $resNoWalk", resNoWalk is RoutingResult.Success)
        val itNoWalk = (resNoWalk as RoutingResult.Success).itineraries.first()
        assertTrue("First leg should be TransitLeg when includeWalkingTime=false", itNoWalk.legs.first() is ItineraryLeg.TransitLeg)
        assertTrue("Last leg should be TransitLeg when includeWalkingTime=false", itNoWalk.legs.last() is ItineraryLeg.TransitLeg)
        assertEquals(GtfsTime.parseToSeconds("08:10:00"), itNoWalk.departureTimeSec)
        assertEquals(GtfsTime.parseToSeconds("08:36:00"), itNoWalk.arrivalTimeSec)
    }

    @Test
    fun `CoordinatePlace skips unserved ghost stops with zero trips and expands to nearest served stop`() = runTest {
        val stops = listOf(
            stop("GHOST", "Unserved Stop", 48.9000, 18.0750), // ~200m from origin, 0 trips!
            stop("SERVED", "Served Stop", 48.8940, 18.0750),  // ~740m from origin, has trip
            stop("DEST", "Destination", 48.8870, 18.0350),
        )
        val routes = listOf(Route("R1", shortName = "309401", routeType = RouteType.BUS))
        val trips = listOf(
            tripSchedule("T1", "R1", "Destination", listOf("SERVED" to "15:20:00", "DEST" to "15:32:00")),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("sk_trencin_tsk", testDate, "Europe/Bratislava", stops, routes, trips, emptyList())
            )
        )

        val res = engine.planRoute(
            RouteQuery(
                regionId = "sk_trencin_tsk",
                origin = RoutePlace.CoordinatePlace(48.9006, 18.0778, "Armádna, Trenčín"),
                destination = RoutePlace.StopPlace("DEST", "Destination", 48.8870, 18.0350),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("15:15:00"),
                preferences = RoutingPreferences(maxWalkDistanceMeters = 600),
            )
        )

        assertTrue("Expected Success via nearest served stop, got $res", res is RoutingResult.Success)
        val first = (res as RoutingResult.Success).itineraries.first()
        assertEquals("SERVED", first.transitLegs.first().fromStopId)
        assertEquals(GtfsTime.parseToSeconds("15:20:00"), first.departureTimeSec)
    }

    @Test
    fun `explicit GTFS forbidden transfer type 3 prevents walking transfer`() = runTest {
        val stops = listOf(
            stop("S1", "A", 49.1900, 16.6000),
            stop("S2", "Bridge North", 49.2000, 16.6000),
            stop("S3", "Bridge South", 49.2005, 16.6000), // 55m away, but highway divider -> transfer_type=3
            stop("S4", "D", 49.2100, 16.6000),
        )
        val routes = listOf(
            Route("R1", shortName = "1", routeType = RouteType.BUS),
            Route("R2", shortName = "2", routeType = RouteType.BUS),
        )
        val trips = listOf(
            tripSchedule("T1", "R1", "North", listOf("S1" to "08:00:00", "S2" to "08:10:00")),
            tripSchedule("T2", "R2", "D", listOf("S3" to "08:20:00", "S4" to "08:30:00")),
        )
        val transfers = listOf(Transfer("S2", "S3", transferType = 3))

        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("test", testDate, "Europe/Prague", stops, routes, trips, transfers)
            )
        )

        val res = engine.planRoute(
            RouteQuery(
                regionId = "test",
                origin = RoutePlace.StopPlace("S1", "A", 49.1900, 16.6000),
                destination = RoutePlace.StopPlace("S4", "D", 49.2100, 16.6000),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("07:55:00"),
            )
        )
        assertTrue("Forbidden transfer_type=3 must block S2->S3 transfer", res is RoutingResult.NoRouteFound)
    }

    @Test
    fun `arrive-by mode finds latest-departing itineraries arriving on or before deadline`() = runTest {
        val stops = listOf(
            stop("A", "Hlavní nádraží", 49.1906, 16.6128),
            stop("B", "Česká", 49.1977, 16.6056),
            stop("C", "Bystrc", 49.2250, 16.5250),
        )
        val routes = listOf(
            Route("R1", shortName = "1", routeType = RouteType.TRAM),
            Route("R3", shortName = "3", routeType = RouteType.TRAM),
        )
        val trips = listOf(
            // Earlier connection arriving 08:35
            tripSchedule("T1_A", "R1", "Česká", listOf("A" to "08:00:00", "B" to "08:10:00")),
            tripSchedule("T3_A", "R3", "Bystrc", listOf("B" to "08:15:00", "C" to "08:35:00")),
            // Optimal latest connection arriving 08:55 (before 09:00 deadline!)
            tripSchedule("T1_B", "R1", "Česká", listOf("A" to "08:20:00", "B" to "08:30:00")),
            tripSchedule("T3_B", "R3", "Bystrc", listOf("B" to "08:35:00", "C" to "08:55:00")),
            // Too late: arrives 09:05 (> 09:00 deadline!)
            tripSchedule("T1_C", "R1", "Česká", listOf("A" to "08:30:00", "B" to "08:40:00")),
            tripSchedule("T3_C", "R3", "Bystrc", listOf("B" to "08:45:00", "C" to "09:05:00")),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        val deadlineSec = GtfsTime.parseToSeconds("09:00:00")
        val res = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("A", "Hlavní nádraží", 49.1906, 16.6128),
                destination = RoutePlace.StopPlace("C", "Bystrc", 49.2250, 16.5250),
                serviceDate = testDate,
                departureTimeSec = deadlineSec,
                isArriveBy = true,
                maxItineraries = 3,
            )
        )

        assertTrue("Expected Success, got $res", res is RoutingResult.Success)
        val itineraries = (res as RoutingResult.Success).itineraries
        assertEquals(2, itineraries.size)
        assertTrue(itineraries.all { it.arrivalTimeSec <= deadlineSec })
        // #1 should be latest-departing (08:20 -> 08:55), #2 earlier (08:00 -> 08:35)
        assertEquals("08:20", GtfsTime.formatToDisplayTime(itineraries[0].departureTimeSec))
        assertEquals("08:55", GtfsTime.formatToDisplayTime(itineraries[0].arrivalTimeSec))
        assertEquals("08:00", GtfsTime.formatToDisplayTime(itineraries[1].departureTimeSec))
        assertEquals("08:35", GtfsTime.formatToDisplayTime(itineraries[1].arrivalTimeSec))
    }

    @Test
    fun `midnight rollover seamlessly handles 23-50 boarding transferring to 24-15 and next-day 00-15 trips`() = runTest {
        val stops = listOf(
            stop("H", "Hlavní nádraží", 49.1906, 16.6128, zoneId = "100"),
            stop("M", "Mendlovo náměstí", 49.1901, 16.5939, zoneId = "100"),
            stop("K", "Kohoutovice", 49.1920, 16.5450, zoneId = "100"),
        )
        val routes = listOf(
            Route("N90", shortName = "N90", routeType = RouteType.BUS),
            Route("N95", shortName = "N95", routeType = RouteType.BUS),
        )
        val trips = listOf(
            // Late-evening bus crossing midnight (23:50 -> 24:05)
            tripSchedule("T_LATE", "N90", "Mendlovo náměstí", listOf("H" to "23:50:00", "M" to "24:05:00")),
            // Post-midnight GTFS >= 86400 trip on same service day (24:15 -> 24:32)
            tripSchedule("T_POST_MID", "N95", "Kohoutovice", listOf("M" to "24:15:00", "K" to "24:32:00")),
            // Next-day trip shifted by +86400 (00:35 on D+1 -> 24:35 on D)
            tripSchedule("T_NEXT_DAY", "N95", "Kohoutovice", listOf("M" to "00:35:00", "K" to "00:52:00"), timeOffsetSec = 86_400),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        val res = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("H", "Hlavní nádraží", 49.1906, 16.6128),
                destination = RoutePlace.StopPlace("K", "Kohoutovice", 49.1920, 16.5450),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("23:45:00"),
            )
        )

        assertTrue("Expected Success across midnight, got $res", res is RoutingResult.Success)
        val first = (res as RoutingResult.Success).itineraries.first()
        assertEquals(1, first.transferCount)
        assertEquals(listOf("T_LATE", "T_POST_MID"), first.transitLegs.map { it.tripId })
        assertEquals(GtfsTime.parseToSeconds("23:50:00"), first.departureTimeSec)
        assertEquals(GtfsTime.parseToSeconds("24:32:00"), first.arrivalTimeSec)
        assertEquals(42 * 60, first.totalDurationSec)
        assertEquals("23:50", GtfsTime.formatToDisplayTime(first.departureTimeSec))
        assertEquals("00:32", GtfsTime.formatToDisplayTime(first.arrivalTimeSec))
    }

    @Test
    fun `Trencin TSK regional to town transfer handles sentinel coordinates safely without bogus footpaths`() = runTest {
        val stops = listOf(
            stop("TN_REG", "Nemšová, žel. st.", 48.9672, 18.1180, zoneId = "500"),
            // Sentinel coordinate (-1, -1) as found in real SAD Trenčín GTFS!
            stop("TN_AS", "Trenčín, AS", -1.0, -1.0, zoneId = "500"),
            // Another sentinel stop that must NOT get a 0m Haversine footpath to TN_AS!
            stop("TN_OTHER_SENTINEL", "Púchov, Námestie", -1.0, -1.0, zoneId = "500"),
            stop("TN_TOWN", "Trenčín, Sihoť", 48.9025, 18.0558, zoneId = "500"),
        )
        val routes = listOf(
            Route("SAD309", shortName = "309412", routeType = RouteType.BUS),
            Route("MHD11", shortName = "11", routeType = RouteType.BUS),
            Route("FAKE_PUCHOV", shortName = "309999", routeType = RouteType.BUS),
        )
        val trips = listOf(
            tripSchedule("T_REG", "SAD309", "Trenčín, AS", listOf("TN_REG" to "07:10:00", "TN_AS" to "07:32:00")),
            tripSchedule("T_MHD", "MHD11", "Sihoť", listOf("TN_AS" to "07:38:00", "TN_TOWN" to "07:49:00")),
            // Runs from TN_OTHER_SENTINEL -> TN_TOWN faster; must NOT be reachable via bogus (-1,-1) footpath!
            tripSchedule("T_BOGUS", "FAKE_PUCHOV", "Sihoť", listOf("TN_OTHER_SENTINEL" to "07:35:00", "TN_TOWN" to "07:40:00")),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("sk_trencin_tsk", testDate, "Europe/Bratislava", stops, routes, trips, emptyList())
            )
        )

        val res = engine.planRoute(
            RouteQuery(
                regionId = "sk_trencin_tsk",
                origin = RoutePlace.StopPlace("TN_REG", "Nemšová, žel. st.", 48.9672, 18.1180),
                destination = RoutePlace.StopPlace("TN_TOWN", "Trenčín, Sihoť", 48.9025, 18.0558),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("07:05:00"),
            )
        )

        assertTrue("Expected Success, got $res", res is RoutingResult.Success)
        val it = (res as RoutingResult.Success).itineraries.first()
        // Must take real T_MHD at TN_AS, NOT bogus T_BOGUS via (-1, -1) proximity!
        assertEquals(listOf("T_REG", "T_MHD"), it.transitLegs.map { it.tripId })
        // Polyline must strictly exclude sentinel (-1.0, -1.0) coordinates!
        assertTrue(it.polylineCoordinates.all { GeoUtils.isValidCoordinate(it.lat, it.lon) })
        assertEquals(2, it.polylineCoordinates.size)

        // Querying with sentinel CoordinatePlace returns NoRouteFound safely.
        val badCoordRes = engine.planRoute(
            RouteQuery(
                regionId = "sk_trencin_tsk",
                origin = RoutePlace.CoordinatePlace(-1.0, -1.0),
                destination = RoutePlace.StopPlace("TN_TOWN", "Trenčín, Sihoť", 48.9025, 18.0558),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("07:05:00"),
            )
        )
        assertTrue(badCoordRes is RoutingResult.NoRouteFound)
    }

    @Test
    fun `StationGroupPlace and parent station sibling platform resolution works in Round 0`() = runTest {
        val stops = listOf(
            stop("P_HLN", "Hlavní nádraží", 49.1912, 16.6125, locationType = 1),
            stop("HLN_1", "Hlavní nádraží", 49.1911, 16.6119, parentStation = "P_HLN", platformCode = "1"),
            stop("HLN_2", "Hlavní nádraží", 49.1914, 16.6126, parentStation = "P_HLN", platformCode = "2"),
            stop("DEST", "Zvonařka", 49.1858, 16.6168, platformCode = "1"),
        )
        val routes = listOf(Route("R12", shortName = "12", routeType = RouteType.TRAM))
        // Tram only departs from platform 2 (HLN_2)
        val trips = listOf(
            tripSchedule("T12", "R12", "Komárov", listOf("HLN_2" to "11:05:00", "DEST" to "11:10:00")),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        // Querying by parent station ID P_HLN finds departure on child HLN_2!
        val parentRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("P_HLN", "Hlavní nádraží", 49.1912, 16.6125),
                destination = RoutePlace.StopPlace("DEST", "Zvonařka", 49.1858, 16.6168),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("11:00:00"),
            )
        )
        assertTrue(parentRes is RoutingResult.Success)
        assertEquals("HLN_2", (parentRes as RoutingResult.Success).itineraries.first().transitLegs.single().fromStopId)

        // Querying by sibling platform HLN_1 also reaches HLN_2 in Round 0 (0-60s)!
        val siblingRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("HLN_1", "Hlavní nádraží", 49.1911, 16.6119),
                destination = RoutePlace.StopPlace("DEST", "Zvonařka", 49.1858, 16.6168),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("11:04:00"),
            )
        )
        assertTrue(siblingRes is RoutingResult.Success)
        assertEquals("HLN_2", (siblingRes as RoutingResult.Success).itineraries.first().transitLegs.single().fromStopId)

        // Querying via StationGroupPlace also finds it!
        val groupRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StationGroupPlace("Hlavní nádraží", listOf("HLN_1", "HLN_2"), "P_HLN", 49.1912, 16.6125),
                destination = RoutePlace.StopPlace("DEST", "Zvonařka", 49.1858, 16.6168),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("11:00:00"),
            )
        )
        assertTrue(groupRes is RoutingResult.Success)
        assertNotNull((groupRes as RoutingResult.Success).itineraries.firstOrNull())
    }

    @Test
    fun `missing region returns RegionNotInstalled`() = runTest {
        val engine = LocalRaptorRoutingEngine(InMemoryRoutingDataProvider(emptyMap()))
        val res = engine.planRoute(
            RouteQuery(
                regionId = "sk_bratislava_idsbk",
                origin = RoutePlace.StopPlace("A", "A", 48.14, 17.10),
                destination = RoutePlace.StopPlace("B", "B", 48.15, 17.12),
                serviceDate = testDate,
                departureTimeSec = 28_800,
            )
        )
        assertEquals(RoutingResult.RegionNotInstalled("sk_bratislava_idsbk"), res)
    }

    @Test
    fun `early morning 00-10 catches yesterday midnight-spillover trip with -86400 offset`() = runTest {
        val stops = listOf(
            stop("A", "Hlavní nádraží", 49.1906, 16.6128),
            stop("B", "Bystrc", 49.2250, 16.5250),
        )
        val routes = listOf(Route("N98", shortName = "N98", routeType = RouteType.BUS))
        val trips = listOf(
            // Yesterday's 24:15 -> 24:35 night trip shifted by -86400s onto today's 00:15 -> 00:35
            tripSchedule(
                tripId = "T_YESTERDAY_NIGHT",
                routeId = "N98",
                headsign = "Bystrc",
                stopsAndTimes = listOf("A" to "24:15:00", "B" to "24:35:00"),
                timeOffsetSec = -GtfsTime.SECONDS_PER_DAY,
            ),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        val res = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("A", "Hlavní nádraží", 49.1906, 16.6128),
                destination = RoutePlace.StopPlace("B", "Bystrc", 49.2250, 16.5250),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("00:10:00"),
            )
        )

        assertTrue(res is RoutingResult.Success)
        val it = (res as RoutingResult.Success).itineraries.first()
        assertEquals("00:15", GtfsTime.formatToDisplayTime(it.departureTimeSec))
        assertEquals("00:35", GtfsTime.formatToDisplayTime(it.arrivalTimeSec))
        assertEquals("T_YESTERDAY_NIGHT", it.transitLegs.single().tripId)
    }

    @Test
    fun `RouteQuery fromEpochMillis resolves serviceDate and time in requested timezone`() {
        val zone = java.time.ZoneId.of("Europe/Bratislava")
        val epochMs = LocalDate.of(2026, 3, 18).atTime(8, 15, 30).atZone(zone).toInstant().toEpochMilli()
        val query = RouteQuery.fromEpochMillis(
            regionId = "sk_trencin_tsk",
            origin = RoutePlace.StopPlace("A", "A", 48.89, 18.04),
            destination = RoutePlace.StopPlace("B", "B", 48.90, 18.05),
            queryTimeEpochMillis = epochMs,
            timezone = "Europe/Bratislava",
            isArriveBy = true,
        )
        assertEquals(LocalDate.of(2026, 3, 18), query.serviceDate)
        assertEquals(GtfsTime.parseToSeconds("08:15:30"), query.departureTimeSec)
        assertEquals(epochMs, query.queryTimeEpochMillis)
        assertTrue(query.isArriveBy)
        assertEquals("Europe/Bratislava", query.timezone)
    }

    @Test
    fun `non-FIFO overtaking express trip on same stop pattern is found accurately`() = runTest {
        val stops = listOf(
            stop("S1", "Start", 49.1900, 16.6000),
            stop("S2", "Mid", 49.2000, 16.6000),
            stop("S3", "End", 49.2200, 16.6000),
        )
        val routes = listOf(Route("R_EXP", shortName = "S2", routeType = RouteType.RAIL))
        val trips = listOf(
            // Slow local leaves S1 at 08:00, arrives S3 at 08:35
            tripSchedule("SLOW", "R_EXP", "End", listOf("S1" to "08:00:00", "S2" to "08:18:00", "S3" to "08:35:00")),
            // Express leaves S1 later at 08:05, overtakes and arrives S3 earlier at 08:22!
            tripSchedule("FAST", "R_EXP", "End", listOf("S1" to "08:05:00", "S2" to "08:13:00", "S3" to "08:22:00")),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        val res = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("S1", "Start", 49.1900, 16.6000),
                destination = RoutePlace.StopPlace("S3", "End", 49.2200, 16.6000),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("07:59:00"),
            )
        )

        assertTrue(res is RoutingResult.Success)
        val itineraries = (res as RoutingResult.Success).itineraries
        // FAST strictly dominates SLOW (departs later 08:05 > 08:00 AND arrives earlier 08:22 < 08:35!)
        assertEquals("FAST", itineraries.first().transitLegs.single().tripId)
        assertEquals("08:22", GtfsTime.formatToDisplayTime(itineraries.first().arrivalTimeSec))
    }

    @Test
    fun `concurrent preload and planRoute deduplicate graph load and invalidateCache reloads cleanly`() = runTest {
        val stops = listOf(
            stop("S1", "Start", 49.1900, 16.6000),
            stop("S2", "End", 49.2000, 16.6000),
        )
        val routes = listOf(Route("R1", shortName = "1", routeType = RouteType.TRAM))
        val trips = listOf(
            tripSchedule("T1", "R1", "End", listOf("S1" to "08:00:00", "S2" to "08:10:00")),
        )
        val data = RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
        val loadCount = java.util.concurrent.atomic.AtomicInteger(0)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()

        val countingProvider = object : RoutingDataProvider {
            override suspend fun isRegionAvailable(regionId: String): Boolean = regionId == "cz_brno_jmk"
            override suspend fun loadTimetableData(regionId: String, serviceDate: LocalDate): RaptorTimetableData {
                loadCount.incrementAndGet()
                gate.await()
                return data
            }
        }

        val engine = LocalRaptorRoutingEngine(countingProvider)
        val preloadJob = async { engine.preload("cz_brno_jmk", testDate) }
        val routeJob = async {
            engine.planRoute(
                RouteQuery(
                    regionId = "cz_brno_jmk",
                    origin = RoutePlace.StopPlace("S1", "Start", 49.1900, 16.6000),
                    destination = RoutePlace.StopPlace("S2", "End", 49.2000, 16.6000),
                    serviceDate = testDate,
                    departureTimeSec = GtfsTime.parseToSeconds("07:55:00"),
                )
            )
        }
        kotlinx.coroutines.yield()
        gate.complete(Unit)
        preloadJob.await()
        val res = routeJob.await()

        assertTrue(res is RoutingResult.Success)
        assertEquals("Concurrent preload + planRoute must share one load", 1, loadCount.get())

        engine.invalidateCache("cz_brno_jmk")
        engine.preload("cz_brno_jmk", testDate)
        assertEquals("invalidateCache should force a fresh reload", 2, loadCount.get())
    }

    @Test
    fun `bikesOnly filters to bikesAllowed=1 when feed has bike-allowed trips in both forward and arriveBy search`() = runTest {
        val stops = listOf(
            stop("S1", "Hlavní nádraží", 49.1900, 16.6120),
            stop("S2", "Královo Pole", 49.2250, 16.5950),
        )
        val routes = listOf(Route("R_S3", shortName = "S3", routeType = RouteType.RAIL))
        val trips = listOf(
            // 08:00: explicitly prohibited (bikes_allowed = 2)
            tripSchedule("T_NO_BIKE", "R_S3", "Královo Pole", listOf("S1" to "08:00:00", "S2" to "08:15:00"), bikesAllowed = 2),
            // 08:05: unknown (bikes_allowed = 0)
            tripSchedule("T_UNKNOWN", "R_S3", "Královo Pole", listOf("S1" to "08:05:00", "S2" to "08:20:00"), bikesAllowed = 0),
            // 08:10: explicitly allowed (bikes_allowed = 1)
            tripSchedule("T_BIKE_OK", "R_S3", "Královo Pole", listOf("S1" to "08:10:00", "S2" to "08:25:00"), bikesAllowed = 1),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        val fwdRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.1900, 16.6120),
                destination = RoutePlace.StopPlace("S2", "Královo Pole", 49.2250, 16.5950),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("07:55:00"),
                preferences = RoutingPreferences(bikesOnly = true),
            )
        )
        assertTrue(fwdRes is RoutingResult.Success)
        val fwdLegs = (fwdRes as RoutingResult.Success).itineraries.map { it.transitLegs.single() }
        assertEquals(listOf("T_BIKE_OK"), fwdLegs.map { it.tripId })
        assertTrue(fwdLegs.single().bikesAllowed)
        assertEquals(1, fwdLegs.single().bikesAllowedCode)

        val revRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("S1", "Hlavní nádraží", 49.1900, 16.6120),
                destination = RoutePlace.StopPlace("S2", "Královo Pole", 49.2250, 16.5950),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("08:30:00"),
                isArriveBy = true,
                preferences = RoutingPreferences(bikesOnly = true),
            )
        )
        assertTrue(revRes is RoutingResult.Success)
        assertEquals(
            listOf("T_BIKE_OK"),
            (revRes as RoutingResult.Success).itineraries.map { it.transitLegs.single().tripId },
        )
    }

    @Test
    fun `bikesOnly excludes bikesAllowed=2 while keeping unknown=0 when feed has no explicit bike-allowed trips`() = runTest {
        val stops = listOf(
            stop("S1", "Start", 49.1900, 16.6120),
            stop("S2", "End", 49.2250, 16.5950),
        )
        val routes = listOf(Route("R1", shortName = "1", routeType = RouteType.BUS))
        val trips = listOf(
            tripSchedule("T_FORBIDDEN", "R1", "End", listOf("S1" to "08:00:00", "S2" to "08:10:00"), bikesAllowed = 2),
            tripSchedule("T_UNKNOWN", "R1", "End", listOf("S1" to "08:15:00", "S2" to "08:25:00"), bikesAllowed = 0),
        )
        val engine = LocalRaptorRoutingEngine(
            InMemoryRoutingDataProvider(
                RaptorTimetableData("cz_brno_jmk", testDate, "Europe/Prague", stops, routes, trips, emptyList())
            )
        )

        val res = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = RoutePlace.StopPlace("S1", "Start", 49.1900, 16.6120),
                destination = RoutePlace.StopPlace("S2", "End", 49.2250, 16.5950),
                serviceDate = testDate,
                departureTimeSec = GtfsTime.parseToSeconds("07:55:00"),
                preferences = RoutingPreferences(bikesOnly = true),
            )
        )
        assertTrue(res is RoutingResult.Success)
        val itineraries = (res as RoutingResult.Success).itineraries
        assertEquals(listOf("T_UNKNOWN"), itineraries.map { it.transitLegs.single().tripId })
        assertEquals(0, itineraries.single().transitLegs.single().bikesAllowedCode)
    }
}
