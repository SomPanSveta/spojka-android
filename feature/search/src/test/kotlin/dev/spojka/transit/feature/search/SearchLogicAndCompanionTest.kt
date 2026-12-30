package dev.spojka.transit.feature.search

import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.routing.IntermediateStop
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.routing.RoutingSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class SearchLogicAndCompanionTest {

    @Test
    fun `CompassHelper computes accurate bearings and 8-point CZ-SK cardinal labels`() {
        val northBearing = CompassHelper.bearingDegrees(49.19, 16.61, 49.20, 16.61)
        assertEquals("S", CompassHelper.cardinalLabel(northBearing))

        val neBearing = CompassHelper.bearingDegrees(49.19, 16.61, 49.20, 16.625)
        assertEquals("SV", CompassHelper.cardinalLabel(neBearing))

        val swBearing = CompassHelper.bearingDegrees(49.20, 16.62, 49.19, 16.605)
        assertEquals("JZ", CompassHelper.cardinalLabel(swBearing))

        assertEquals("V", CompassHelper.cardinalLabel(90f))
        assertEquals("J", CompassHelper.cardinalLabel(180f))
        assertEquals("Z", CompassHelper.cardinalLabel(270f))
    }

    @Test
    fun `SearchTimeSelection supports +15m, +30m, midnight rollover, and tomorrow morning`() {
        val zdt = ZonedDateTime.of(2026, 12, 30, 23, 50, 0, 0, ZoneId.of("Europe/Prague"))
        val nowSel = SearchTimeSelection.now(zdt)

        val plus15 = nowSel.plusMinutes(15)
        assertEquals(SearchTimeMode.DEPART_AT, plus15.mode)
        assertEquals(LocalDate.of(2026, 12, 31), plus15.serviceDate)
        assertEquals(5 * 60, plus15.timeSec) // 00:05 next day

        val tomorrow = SearchTimeSelection.tomorrowMorning(zdt)
        assertEquals(LocalDate.of(2026, 12, 31), tomorrow.serviceDate)
        assertEquals(7 * 3600 + 30 * 60, tomorrow.timeSec) // 07:30
    }

    @Test
    fun `TripCompanionTracker tracks remaining stops, transfer vs final target, and approaching trigger`() {
        val leg1 = ItineraryLeg.TransitLeg(
            tripId = "T1",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            headsign = "Bystrc",
            fromStopId = "S1",
            fromStopName = "Hlavní nádraží",
            toStopId = "S4",
            toStopName = "Česká",
            toLat = 49.1976,
            toLon = 16.6056,
            startTimeSec = 36_000, // 10:00
            endTimeSec = 36_600,   // 10:10
            intermediateStops = listOf(
                IntermediateStop("S2", "Malinovského nám.", 49.193, 16.614, 36_180, 36_180), // 10:03
                IntermediateStop("S3", "Moravské nám.", 49.196, 16.610, 36_360, 36_360),     // 10:06
            ),
        )
        val leg2 = ItineraryLeg.TransitLeg(
            tripId = "T2",
            routeId = "R67",
            routeShortName = "67",
            routeType = RouteType.BUS,
            headsign = "Avion",
            fromStopId = "S4",
            fromStopName = "Česká",
            toStopId = "S6",
            toStopName = "Avion",
            toLat = 49.150,
            toLon = 16.630,
            startTimeSec = 36_900, // 10:15
            endTimeSec = 37_500,   // 10:25
        )
        val itinerary = Itinerary(
            legs = listOf(leg1, leg2),
            departureTimeSec = 36_000,
            arrivalTimeSec = 37_500,
            totalWalkMeters = 0,
            transferCount = 1,
            source = RoutingSource.LOCAL_RAPTOR,
        )

        // At 10:01 -> 2 intermediate stops + target = 3 stops remaining, 9 min left, NOT approaching yet
        val early = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 36_060)
        assertNotNull(early)
        assertEquals(0, early!!.activeTransitLegIndex)
        assertTrue(early.isTransferTarget)
        assertEquals("Česká", early.targetStopName)
        assertEquals(3, early.remainingStopsCount)
        assertEquals(9, early.minutesToTarget)
        assertFalse(early.isApproachingTarget)
        assertFalse(early.isCompleted)

        // At 10:08 -> 0 intermediate stops ahead -> 1 stop remaining (target), 2 min left -> APPROACHING!
        val approaching = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 36_480)
        assertNotNull(approaching)
        assertEquals(1, approaching!!.remainingStopsCount)
        assertTrue(approaching.isApproachingTarget)
        assertTrue(approaching.isTransferTarget)

        // At 10:20 -> on leg 2 (final destination, not transfer)
        val secondLeg = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 37_200)
        assertNotNull(secondLeg)
        assertEquals(1, secondLeg!!.activeTransitLegIndex)
        assertFalse(secondLeg.isTransferTarget)
        assertEquals("Avion", secondLeg.targetStopName)

        // Past arrival (10:30) -> completed
        val done = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 37_800)
        assertTrue(done!!.isCompleted)
    }

    @Test
    fun `TripCompanionTracker computes monotonic completedStops and totalStops for Live Update progress`() {
        val leg = ItineraryLeg.TransitLeg(
            tripId = "T1",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            headsign = "Bystrc",
            fromStopId = "S1",
            fromStopName = "Hlavní nádraží",
            toStopId = "S4",
            toStopName = "Česká",
            startTimeSec = 36_000, // 10:00
            endTimeSec = 36_600,   // 10:10
            intermediateStops = listOf(
                IntermediateStop("S2", "Malinovského nám.", 49.193, 16.614, 36_180, 36_180), // 10:03
                IntermediateStop("S3", "Moravské nám.", 49.196, 16.610, 36_360, 36_360),     // 10:06
            ),
        )
        val itinerary = Itinerary(
            legs = listOf(leg),
            departureTimeSec = 36_000,
            arrivalTimeSec = 36_600,
            totalWalkMeters = 0,
            transferCount = 0,
            source = RoutingSource.LOCAL_RAPTOR,
        )

        // Start of leg (10:01): 0 of 3 stops completed
        val start = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 36_060)!!
        assertEquals(3, start.totalStopsCount)
        assertEquals(0, start.completedStopsCount)
        assertEquals(3, start.remainingStopsCount)

        // Passed 1st intermediate stop (10:04): 1 of 3 completed
        val mid = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 36_240)!!
        assertEquals(3, mid.totalStopsCount)
        assertEquals(1, mid.completedStopsCount)
        assertEquals(2, mid.remainingStopsCount)

        // Passed both intermediate stops (10:07): 2 of 3 completed, 1 stop before alighting
        val approaching = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 36_420)!!
        assertEquals(3, approaching.totalStopsCount)
        assertEquals(2, approaching.completedStopsCount)
        assertEquals(1, approaching.remainingStopsCount)
        assertTrue(approaching.isApproachingTarget)

        // Completed (10:15): 3 of 3 completed
        val completed = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 36_900)!!
        assertTrue(completed.isCompleted)
        assertEquals(3, completed.totalStopsCount)
        assertEquals(3, completed.completedStopsCount)
        assertEquals(0, completed.remainingStopsCount)
    }

    @Test
    fun `TripCompanionAlertGate triggers haptic alight alert strictly once per leg`() {
        val leg1 = ItineraryLeg.TransitLeg(
            tripId = "T1",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            headsign = "Bystrc",
            fromStopId = "S1",
            fromStopName = "Hlavní nádraží",
            toStopId = "S4",
            toStopName = "Česká",
            startTimeSec = 36_000,
            endTimeSec = 36_600,
            intermediateStops = listOf(
                IntermediateStop("S2", "Malinovského nám.", 49.193, 16.614, 36_180, 36_180),
                IntermediateStop("S3", "Moravské nám.", 49.196, 16.610, 36_360, 36_360),
            ),
        )
        val leg2 = ItineraryLeg.TransitLeg(
            tripId = "T2",
            routeId = "R67",
            routeShortName = "67",
            routeType = RouteType.BUS,
            headsign = "Avion",
            fromStopId = "S4",
            fromStopName = "Česká",
            toStopId = "S6",
            toStopName = "Avion",
            startTimeSec = 36_900,
            endTimeSec = 37_500,
            intermediateStops = listOf(
                IntermediateStop("S5", "Úzká", 49.188, 16.613, 37_140, 37_140),
            ),
        )
        val itinerary = Itinerary(
            legs = listOf(leg1, leg2),
            departureTimeSec = 36_000,
            arrivalTimeSec = 37_500,
            totalWalkMeters = 0,
            transferCount = 1,
            source = RoutingSource.LOCAL_RAPTOR,
        )

        val gate = TripCompanionAlertGate()

        // Far from transfer on leg 0 -> must NOT trigger
        val leg0Early = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 36_060)!!
        assertFalse(gate.shouldTriggerAlightAlert(leg0Early))

        // Entering 1 stop before transfer on leg 0 -> MUST trigger once
        val leg0Approaching1 = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 36_420)!!
        assertTrue(gate.shouldTriggerAlightAlert(leg0Approaching1))

        // Subsequent poll ticks while still approaching leg 0 -> must NOT spam
        val leg0Approaching2 = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 36_480)!!
        assertFalse(gate.shouldTriggerAlightAlert(leg0Approaching2))

        // Early on leg 1 -> must NOT trigger
        val leg1Early = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 36_960)!!
        assertFalse(gate.shouldTriggerAlightAlert(leg1Early))

        // Entering 1 stop before final destination on leg 1 -> MUST trigger once
        val leg1Approaching = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 37_260)!!
        assertTrue(gate.shouldTriggerAlightAlert(leg1Approaching))
        assertFalse(gate.shouldTriggerAlightAlert(leg1Approaching))

        // Completed itinerary -> must NOT trigger
        val completed = TripCompanionTracker.evaluateProgress(itinerary, nowSec = 37_800)!!
        assertFalse(gate.shouldTriggerAlightAlert(completed))
    }

    @Test
    fun `ItineraryMiniMapBuilder extracts transit colors, dashed walks, markers, and empty fallback`() {
        val walkLeg = ItineraryLeg.WalkLeg(
            fromName = "Domov",
            fromLat = 49.1900,
            fromLon = 16.6090,
            toName = "Hlavní nádraží",
            toLat = 49.1910,
            toLon = 16.6120,
            distanceMeters = 240,
            startTimeSec = 35_700,
            endTimeSec = 35_940,
        )
        val leg1 = ItineraryLeg.TransitLeg(
            tripId = "T1",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            routeColor = "D32F2F",
            headsign = "Bystrc",
            fromStopId = "S1",
            fromStopName = "Hlavní nádraží",
            fromLat = 49.1910,
            fromLon = 16.6120,
            toStopId = "S4",
            toStopName = "Česká",
            toLat = 49.1976,
            toLon = 16.6056,
            startTimeSec = 36_000,
            endTimeSec = 36_600,
        )
        val leg2 = ItineraryLeg.TransitLeg(
            tripId = "T2",
            routeId = "R67",
            routeShortName = "67",
            routeType = RouteType.BUS,
            headsign = "Avion",
            fromStopId = "S4",
            fromStopName = "Česká",
            fromLat = 49.1976,
            fromLon = 16.6056,
            toStopId = "S6",
            toStopName = "Avion",
            toLat = 49.1500,
            toLon = 16.6300,
            startTimeSec = 36_900,
            endTimeSec = 37_500,
        )
        val itinerary = Itinerary(
            legs = listOf(walkLeg, leg1, leg2),
            departureTimeSec = 35_700,
            arrivalTimeSec = 37_500,
            totalWalkMeters = 240,
            transferCount = 1,
            source = RoutingSource.LOCAL_RAPTOR,
        )

        val geo = ItineraryMiniMapBuilder.build(itinerary)
        assertTrue(geo.hasRenderableGeometry)
        assertEquals(2, geo.transitSegments.size)
        assertEquals("#D32F2F", geo.transitSegments[0].colorHex)
        assertEquals(1, geo.walkSegments.size)
        assertEquals(3, geo.markers.size)
        assertEquals(ItineraryStopMarkerKind.BOARDING, geo.markers[0].kind)
        assertEquals(ItineraryStopMarkerKind.TRANSFER, geo.markers[1].kind)
        assertEquals(ItineraryStopMarkerKind.ALIGHTING, geo.markers[2].kind)

        // Empty itinerary with no coordinates -> graceful fallback
        val emptyItinerary = Itinerary(
            legs = emptyList(),
            departureTimeSec = 36_000,
            arrivalTimeSec = 36_600,
            totalWalkMeters = 0,
            transferCount = 0,
            source = RoutingSource.LOCAL_RAPTOR,
        )
        val emptyGeo = ItineraryMiniMapBuilder.build(emptyItinerary)
        assertFalse(emptyGeo.hasRenderableGeometry)
    }

    @Test
    fun `StopIdNormalizer normalizes zero-padded KORDIS stop IDs and preserves other IDs`() {
        assertEquals("U1664Z1", StopIdNormalizer.normalize("U01664Z01"))
        assertEquals("U42Z5", StopIdNormalizer.normalize("  U00042Z005 "))
        assertEquals(listOf("U01664Z01", "U1664Z1"), StopIdNormalizer.candidateIds("U01664Z01"))
        assertEquals(listOf("U1664Z1"), StopIdNormalizer.candidateIds("U1664Z1"))
        assertEquals("STOP_BRATISLAVA_12", StopIdNormalizer.normalize("STOP_BRATISLAVA_12"))
        assertTrue(StopIdNormalizer.candidateIds("   ").isEmpty())
    }

    @Test
    fun `DepartureReminderScheduler computes exact lead-time triggers, post-midnight rollover, and too-soon guard`() {
        val zone = ZoneId.of("Europe/Prague")
        val serviceDate = LocalDate.of(2026, 12, 30)
        // Departure at 10:30:00 Europe/Prague (37_800s)
        val depZdt = ZonedDateTime.of(2026, 12, 30, 10, 30, 0, 0, zone)
        val nowAt1000 = ZonedDateTime.of(2026, 12, 30, 10, 0, 0, 0, zone).toInstant().toEpochMilli()

        val leg = ItineraryLeg.TransitLeg(
            tripId = "TRIP_1",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            headsign = "Bystrc",
            fromStopId = "U1664Z1",
            fromStopName = "Česká",
            toStopId = "U1000Z1",
            toStopName = "Hlavní nádraží",
            startTimeSec = 37_800,
            endTimeSec = 38_400,
        )
        val itinerary = Itinerary(
            legs = listOf(leg),
            departureTimeSec = 37_800,
            arrivalTimeSec = 38_400,
            totalWalkMeters = 0,
            transferCount = 0,
            source = RoutingSource.LOCAL_RAPTOR,
            timezone = "Europe/Prague",
        )

        val spec5 = DepartureReminderScheduler.computeSpec(itinerary, serviceDate, leadMinutes = 5, nowEpochMillis = nowAt1000)
        assertNotNull(spec5)
        assertEquals(depZdt.minusMinutes(5).toInstant().toEpochMilli(), spec5!!.triggerAtEpochMillis)
        assertEquals(5, spec5.leadMinutes)
        assertEquals("1", spec5.routeShortName)
        assertEquals("Česká", spec5.stopName)

        val spec10 = DepartureReminderScheduler.computeSpec(itinerary, serviceDate, leadMinutes = 10, nowEpochMillis = nowAt1000)
        assertNotNull(spec10)
        assertEquals(depZdt.minusMinutes(10).toInstant().toEpochMilli(), spec10!!.triggerAtEpochMillis)

        // At 10:27, 5-min reminder (10:25) is in the past -> returns null (DepartureTooSoon)
        val nowAt1027 = ZonedDateTime.of(2026, 12, 30, 10, 27, 0, 0, zone).toInstant().toEpochMilli()
        assertNull(DepartureReminderScheduler.computeSpec(itinerary, serviceDate, leadMinutes = 5, nowEpochMillis = nowAt1027))

        // Post-midnight GTFS trip (24:30 = 88_200s -> 2026-12-31 00:30)
        val nightItinerary = itinerary.copy(
            legs = listOf(leg.copy(startTimeSec = 88_200, endTimeSec = 88_800)),
            departureTimeSec = 88_200,
            arrivalTimeSec = 88_800,
        )
        val nightSpec = DepartureReminderScheduler.computeSpec(nightItinerary, serviceDate, leadMinutes = 10, nowEpochMillis = nowAt1000)
        assertNotNull(nightSpec)
        val expectedNightTrigger = ZonedDateTime.of(2026, 12, 31, 0, 20, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(expectedNightTrigger, nightSpec!!.triggerAtEpochMillis)

        // Walk-only itinerary has no transit leg -> null
        val walkOnly = itinerary.copy(
            legs = listOf(
                ItineraryLeg.WalkLeg("A", 49.19, 16.61, "B", 49.20, 16.62, 300, 36_000, 36_240)
            )
        )
        assertNull(DepartureReminderScheduler.computeSpec(walkOnly, serviceDate, leadMinutes = 5, nowEpochMillis = nowAt1000))
    }

    @Test
    fun `ExternalMapsUriBuilder formats geo URI with UTF-8 stop labels and rejects sentinel coordinates`() {
        val uri = ExternalMapsUriBuilder.buildStopGeoUriString(49.190512, 16.612345, "Hlavní nádraží")
        assertEquals(
            "geo:49.190512,16.612345?q=49.190512,16.612345(Hlavn%C3%AD%20n%C3%A1dra%C5%BE%C3%AD)",
            uri,
        )
        assertNull(ExternalMapsUriBuilder.buildStopGeoUriString(0.0, 0.0, "Neplatná"))
        assertNull(ExternalMapsUriBuilder.buildStopGeoUriString(Double.NaN, 16.61, "NaN"))
    }

    @Test
    fun `PinnedRouteMapper round-trips StopPlace, StationGroupPlace, and CoordinatePlace cleanly`() {
        val origin = RoutePlace.StationGroupPlace(
            stationName = "Hlavní nádraží",
            stopIds = listOf("HL_1", "HL_2"),
            parentStationId = "HL",
            lat = 49.190,
            lon = 16.612,
        )
        val dest = RoutePlace.StopPlace(
            stopId = "U1664Z1",
            stopName = "Česká",
            lat = 49.1976,
            lon = 16.6056,
        )
        val pinned = PinnedRouteMapper.toPinnedRoute("cz_brno_jmk", origin, dest, createdAtEpochMs = 5_000L)
        assertEquals("cz_brno_jmk", pinned.regionId)
        assertEquals("HL", pinned.originId)
        assertEquals("U1664Z1", pinned.destId)

        val restoredOrigin = PinnedRouteMapper.toOriginPlace(pinned) as RoutePlace.StationGroupPlace
        assertEquals("Hlavní nádraží", restoredOrigin.stationName)
        assertEquals("HL", restoredOrigin.parentStationId)

        val restoredDest = PinnedRouteMapper.toDestinationPlace(pinned) as RoutePlace.StopPlace
        assertEquals("U1664Z1", restoredDest.stopId)
        assertEquals("Česká", restoredDest.stopName)
    }

    @Test
    fun `ResultTransferExtractor returns empty for direct trip and full details for same-stop and walking transfers`() {
        val directLeg = ItineraryLeg.TransitLeg(
            tripId = "T1",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            headsign = "Bystrc",
            fromStopId = "S1",
            fromStopName = "Hlavní nádraží",
            toStopId = "S2",
            toStopName = "Česká",
            startTimeSec = 36_000,
            endTimeSec = 36_420,
        )
        val directItinerary = Itinerary(
            legs = listOf(directLeg),
            departureTimeSec = 36_000,
            arrivalTimeSec = 36_420,
            totalWalkMeters = 0,
            transferCount = 0,
            source = RoutingSource.LOCAL_RAPTOR,
        )
        assertTrue(ResultTransferExtractor.extract(directItinerary).isEmpty())

        val walkTransfer = ItineraryLeg.TransferLeg(
            fromStopId = "S2",
            toStopId = "S3",
            distanceMeters = 140,
            startTimeSec = 36_420,
            endTimeSec = 36_540,
            fromStopName = "Česká",
            toStopName = "Malinovského náměstí",
            waitDurationSec = 180,
            transferRisk = dev.spojka.transit.core.routing.TransferRisk.TIGHT,
        )
        val secondLeg = ItineraryLeg.TransitLeg(
            tripId = "T2",
            routeId = "R12",
            routeShortName = "12",
            routeType = RouteType.TRAM,
            headsign = "Technologický park",
            fromStopId = "S3",
            fromStopName = "Malinovského náměstí",
            fromPlatformCode = "3",
            toStopId = "S4",
            toStopName = "Klusáčkova",
            startTimeSec = 36_720,
            endTimeSec = 37_200,
        )
        val thirdLeg = ItineraryLeg.TransitLeg(
            tripId = "T3",
            routeId = "R67",
            routeShortName = "67",
            routeType = RouteType.BUS,
            headsign = "Avion",
            fromStopId = "S4",
            fromStopName = "Klusáčkova",
            fromPlatformCode = "2",
            toStopId = "S5",
            toStopName = "Avion",
            startTimeSec = 37_140, // Earlier than secondLeg arrival -> MISSED
            endTimeSec = 37_800,
        )
        val multiTransferItinerary = Itinerary(
            legs = listOf(directLeg, walkTransfer, secondLeg, thirdLeg),
            departureTimeSec = 36_000,
            arrivalTimeSec = 37_800,
            totalWalkMeters = 140,
            transferCount = 2,
            source = RoutingSource.LOCAL_RAPTOR,
        )

        val extracted = ResultTransferExtractor.extract(multiTransferItinerary)
        assertEquals(2, extracted.size)

        // First transfer: walking between two different stops, 5 min total gap, 140 m walk, TIGHT risk
        val t1 = extracted[0]
        assertTrue(t1.isDifferentStop)
        assertEquals("Česká", t1.fromStopName)
        assertEquals("Malinovského náměstí", t1.toStopName)
        assertEquals(5, t1.waitMinutes)
        assertEquals(140, t1.walkMeters)
        assertEquals("3", t1.nextPlatformCode)
        assertEquals(dev.spojka.transit.core.routing.TransferRisk.TIGHT, t1.risk)

        // Second transfer: same-stop transfer that is missed (-1 min)
        val t2 = extracted[1]
        assertFalse(t2.isDifferentStop)
        assertEquals("Klusáčkova", t2.fromStopName)
        assertNull(t2.toStopName)
        assertEquals(-1, t2.waitMinutes)
        assertEquals(0, t2.walkMeters)
        assertEquals("2", t2.nextPlatformCode)
        assertEquals(dev.spojka.transit.core.routing.TransferRisk.MISSED, t2.risk)
    }

    @Test
    fun `QuickSuggestionsBuilder deduplicates sibling platforms and overlapping favorites vs nearby stops`() {
        val fav1 = FavoriteStopCardUiModel(
            favorite = dev.spojka.transit.core.model.FavoriteStop(
                regionId = "cz_brno_jmk",
                stopId = "U1664Z1",
                stopName = "Česká",
                lat = 49.1976,
                lon = 16.6056,
            ),
            nextDepartures = emptyList(),
        )
        val favDuplicatePlatform = FavoriteStopCardUiModel(
            favorite = dev.spojka.transit.core.model.FavoriteStop(
                regionId = "cz_brno_jmk",
                stopId = "U1664Z2",
                stopName = "Česká",
                lat = 49.1977,
                lon = 16.6057,
            ),
            nextDepartures = emptyList(),
        )
        val nearbySameAsFavDifferentPlatform = NearbyStopCardUiModel(
            stop = dev.spojka.transit.core.model.Stop(
                stopId = "U1664Z3",
                stopName = "Ceska", // Different diacritics/platform ID — still same stop!
                stopNameAscii = "ceska",
                lat = 49.1975,
                lon = 16.6055,
            ),
            distanceMeters = 50,
            bearingDegrees = 0f,
            compassLabel = "S",
            nextDepartures = emptyList(),
        )
        val nearbyGrouped = NearbyStopCardUiModel(
            stop = dev.spojka.transit.core.model.Stop(
                stopId = "U1122Z1",
                stopName = "Hlavní nádraží",
                stopNameAscii = "hlavni nadrazi",
                lat = 49.1905,
                lon = 16.6122,
                parentStation = "U1122",
            ),
            distanceMeters = 120,
            bearingDegrees = 90f,
            compassLabel = "V",
            nextDepartures = emptyList(),
            siblingStopIds = listOf("U1122Z1", "U1122Z2", "U1122Z3"),
        )
        val nearbyDuplicateGrouped = nearbyGrouped.copy(
            stop = nearbyGrouped.stop.copy(stopId = "U1122Z4"),
            siblingStopIds = listOf("U1122Z4"),
        )

        val chips = QuickSuggestionsBuilder.build(
            favoriteCards = listOf(fav1, favDuplicatePlatform),
            nearbyStops = listOf(nearbySameAsFavDifferentPlatform, nearbyGrouped, nearbyDuplicateGrouped),
            maxItems = 6,
        )

        assertEquals(2, chips.size)
        assertEquals("Česká", chips[0].first)
        assertEquals("Hlavní nádraží", chips[1].first)
        val secondPlace = chips[1].second
        assertTrue(secondPlace is RoutePlace.StationGroupPlace)
        assertEquals(
            listOf("U1122Z1", "U1122Z2", "U1122Z3"),
            (secondPlace as RoutePlace.StationGroupPlace).stopIds,
        )
    }
}
