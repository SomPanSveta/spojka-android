package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.RouteType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrnoNightHubHelperTest {

    private fun transitLeg(
        tripId: String,
        line: String,
        fromStop: String,
        toStop: String,
        startSec: Int,
        endSec: Int,
    ) = ItineraryLeg.TransitLeg(
        routeId = line,
        routeShortName = line,
        routeType = RouteType.BUS,
        routeColor = null,
        routeTextColor = null,
        tripId = tripId,
        headsign = toStop,
        fromStopId = "s_from_$tripId",
        fromStopName = fromStop,
        fromLat = 49.1905,
        fromLon = 16.6128,
        toStopId = "s_to_$tripId",
        toStopName = toStop,
        toLat = 49.1905,
        toLon = 16.6128,
        startTimeSec = startSec,
        endTimeSec = endSec,
        scheduledStartTimeSec = startSec,
        scheduledEndTimeSec = endSec,
        intermediateStops = emptyList(),
    )

    @Test
    fun `detects Brno night lines N89-N99 and Hlavni nadrazi transfers`() {
        assertTrue(BrnoNightHubHelper.isBrnoNightLine("N89"))
        assertTrue(BrnoNightHubHelper.isBrnoNightLine("N90"))
        assertTrue(BrnoNightHubHelper.isBrnoNightLine("n99"))
        assertFalse(BrnoNightHubHelper.isBrnoNightLine("N88"))
        assertFalse(BrnoNightHubHelper.isBrnoNightLine("N100"))
        assertFalse(BrnoNightHubHelper.isBrnoNightLine("1"))

        assertTrue(BrnoNightHubHelper.isBrnoHlavniNadrazi("Hlavní nádraží"))
        assertTrue(BrnoNightHubHelper.isBrnoHlavniNadrazi("Brno, Hlavní nádraží"))
        assertFalse(BrnoNightHubHelper.isBrnoHlavniNadrazi("Česká"))

        val leg1 = transitLeg("t1", "N90", "Královo Pole", "Hlavní nádraží", 0, 1200)
        val leg2 = transitLeg("t2", "N94", "Hlavní nádraží", "Bystrc", 1320, 2400)
        assertTrue(BrnoNightHubHelper.isSynchronizedBrnoNightTransfer(leg1, leg2, "cz_brno_jmk"))
        assertFalse(BrnoNightHubHelper.isSynchronizedBrnoNightTransfer(leg1, leg2, "cz_praha_pid"))
    }

    @Test
    fun `RealtimeItineraryOverlay keeps 2-minute Brno night rozjezd transfer SAFE unless missed or canceled`() {
        val leg1 = transitLeg("t1", "N90", "Královo Pole", "Hlavní nádraží", 0, 1200)
        val leg2 = transitLeg("t2", "N94", "Hlavní nádraží", "Bystrc", 1320, 2400) // 120s gap (< 180s minTransfer)
        val itinerary = Itinerary(
            departureTimeSec = 0,
            arrivalTimeSec = 2400,
            totalWalkSec = 0,
            totalWalkMeters = 0,
            totalTransitSec = 2280,
            totalWaitSec = 120,
            transferCount = 1,
            legs = listOf(leg1, leg2),
            source = RoutingSource.LOCAL_RAPTOR,
        )

        val evaluated = RealtimeItineraryOverlay.applyDelays(
            itinerary = itinerary,
            delaysByTripId = mapOf("t1" to 0, "t2" to 0),
            minTransferTimeSec = 180,
        )
        assertEquals(TransferRisk.SAFE, (evaluated.legs[1] as ItineraryLeg.TransitLeg).transferRisk)
        assertFalse(evaluated.hasAtRiskTransfer)

        // If the first night bus is delayed past the second bus's departure, it still becomes MISSED.
        val missed = RealtimeItineraryOverlay.applyDelays(
            itinerary = itinerary,
            delaysByTripId = mapOf("t1" to 180, "t2" to 0),
            minTransferTimeSec = 180,
        )
        assertEquals(TransferRisk.MISSED, (missed.legs[1] as ItineraryLeg.TransitLeg).transferRisk)
        assertTrue(missed.hasAtRiskTransfer)
    }

    @Test
    fun `RealtimeItineraryOverlay still marks 2-minute daytime transfer at Hlavni nadrazi as TIGHT`() {
        val leg1 = transitLeg("d1", "1", "Semilasso", "Hlavní nádraží", 0, 1200)
        val leg2 = transitLeg("d2", "8", "Hlavní nádraží", "Stará osada", 1320, 2400)
        val itinerary = Itinerary(
            departureTimeSec = 0,
            arrivalTimeSec = 2400,
            totalWalkSec = 0,
            totalWalkMeters = 0,
            totalTransitSec = 2280,
            totalWaitSec = 120,
            transferCount = 1,
            legs = listOf(leg1, leg2),
            source = RoutingSource.LOCAL_RAPTOR,
        )

        val evaluated = RealtimeItineraryOverlay.applyDelays(
            itinerary = itinerary,
            delaysByTripId = mapOf("d1" to 0, "d2" to 0),
            minTransferTimeSec = 180,
        )
        assertEquals(TransferRisk.TIGHT, (evaluated.legs[1] as ItineraryLeg.TransitLeg).transferRisk)
        assertTrue(evaluated.hasAtRiskTransfer)
    }
}
