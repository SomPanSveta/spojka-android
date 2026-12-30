package dev.spoj.transit.feature.search

import dev.spoj.transit.core.model.RouteType
import dev.spoj.transit.core.routing.IntermediateStop
import dev.spoj.transit.core.routing.Itinerary
import dev.spoj.transit.core.routing.ItineraryLeg
import dev.spoj.transit.core.routing.RoutingSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
}
