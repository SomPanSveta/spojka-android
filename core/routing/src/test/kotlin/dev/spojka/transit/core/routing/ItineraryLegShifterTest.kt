package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.RouteType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ItineraryLegShifterTest {

    private fun transitLeg(
        tripId: String,
        routeShortName: String,
        fromId: String,
        fromName: String,
        toId: String,
        toName: String,
        startSec: Int,
        endSec: Int,
        delaySec: Int? = null,
    ): ItineraryLeg.TransitLeg = ItineraryLeg.TransitLeg(
        tripId = tripId,
        routeId = "R_$routeShortName",
        routeShortName = routeShortName,
        routeType = RouteType.TRAM,
        headsign = toName,
        fromStopId = fromId,
        fromStopName = fromName,
        toStopId = toId,
        toStopName = toName,
        startTimeSec = startSec + (delaySec ?: 0),
        endTimeSec = endSec + (delaySec ?: 0),
        scheduledStartTimeSec = startSec,
        scheduledEndTimeSec = endSec,
        delaySeconds = delaySec,
        realtimeStatus = if (delaySec != null) RealtimeTripStatus.LIVE else RealtimeTripStatus.SCHEDULED,
        fromLat = 49.19,
        fromLon = 16.61,
        toLat = 49.20,
        toLon = 16.60,
        fromZoneId = "100",
        toZoneId = "100",
    )

    @Test
    fun `shifting leg 1 and leg 2 independently updates transfer wait, risk, and walk alignment`() {
        val walkStart = ItineraryLeg.WalkLeg("Home", 49.189, 16.610, "Hlavní nádraží", 49.19, 16.61, 150, 28_680, 28_800) // 2m walk
        val leg1 = transitLeg("T1_0800", "1", "S1", "Hlavní nádraží", "S2", "Česká", 28_800, 29_160) // 08:00 -> 08:06
        val transfer = ItineraryLeg.TransferLeg("S2", "S2B", 40, 29_160, 29_220, "Česká", "Česká", waitDurationSec = 180) // 1m walk
        val leg2 = transitLeg("T2_0810", "67", "S2B", "Česká", "S3", "Avion", 29_400, 30_300) // 08:10 -> 08:25
        val walkEnd = ItineraryLeg.WalkLeg("Avion", 49.20, 16.60, "Office", 49.201, 16.601, 180, 30_300, 30_480) // 3m walk

        val base = Itinerary(
            legs = listOf(walkStart, leg1, transfer, leg2, walkEnd),
            departureTimeSec = 28_680,
            arrivalTimeSec = 30_480,
            totalWalkMeters = 370,
            transferCount = 1,
            source = RoutingSource.LOCAL_RAPTOR,
        )

        // 1. Independently shift leg 2 (index 3) to a later departure (+10 min: 08:20 -> 08:35)
        val leg2Later = transitLeg("T2_0820", "67", "S2B", "Česká", "S3", "Avion", 30_000, 30_900)
        val afterLeg2Shift = ItineraryLegShifter.replaceTransitLeg(base, legIndex = 3, replacementLeg = leg2Later)

        // Leg 1 stayed completely untouched
        assertEquals("T1_0800", (afterLeg2Shift.legs[1] as ItineraryLeg.TransitLeg).tripId)
        assertEquals("T2_0820", (afterLeg2Shift.legs[3] as ItineraryLeg.TransitLeg).tripId)
        // Transfer wait expanded from 3 min to 13 min (30_000 - 29_160 - 60 = 780s), risk SAFE
        val trAfter1 = afterLeg2Shift.legs[2] as ItineraryLeg.TransferLeg
        assertEquals(780, trAfter1.waitDurationSec)
        assertEquals(TransferRisk.SAFE, trAfter1.transferRisk)
        // Trailing walk realigned to 08:35 -> 08:38
        assertEquals(30_900, afterLeg2Shift.legs[4].startTimeSec)
        assertEquals(31_080, afterLeg2Shift.arrivalTimeSec)

        // 2. Independently shift leg 1 (index 1) to a much later departure (08:16 -> 08:22) -> misses leg 2 (08:20)!
        val leg1Late = transitLeg("T1_0816", "1", "S1", "Hlavní nádraží", "S2", "Česká", 29_760, 30_120)
        val afterLeg1Miss = ItineraryLegShifter.replaceTransitLeg(afterLeg2Shift, legIndex = 1, replacementLeg = leg1Late)

        // Leading walk realigned to 08:14 -> 08:16
        assertEquals(29_640, afterLeg1Miss.legs[0].startTimeSec)
        assertEquals(29_760, afterLeg1Miss.legs[0].endTimeSec)
        // Leg 2 stayed untouched at 08:20 -> transfer is now MISSED!
        assertEquals("T2_0820", (afterLeg1Miss.legs[3] as ItineraryLeg.TransitLeg).tripId)
        assertEquals(TransferRisk.MISSED, afterLeg1Miss.legs[2].transferRisk)
        assertTrue(afterLeg1Miss.hasAtRiskTransfer)

        // 3. Now shift leg 2 again to 08:30 -> 08:45 -> connection becomes SAFE again!
        val leg2Catchable = transitLeg("T2_0830", "67", "S2B", "Česká", "S3", "Avion", 30_600, 31_500)
        val afterLeg2Fix = ItineraryLegShifter.replaceTransitLeg(afterLeg1Miss, legIndex = 3, replacementLeg = leg2Catchable)

        assertEquals(TransferRisk.SAFE, afterLeg2Fix.legs[2].transferRisk)
        assertFalse(afterLeg2Fix.hasAtRiskTransfer)
        assertEquals(31_680, afterLeg2Fix.arrivalTimeSec)
    }

    @Test
    fun `shifting one leg preserves live delay already applied on untouched sibling leg`() {
        val leg1 = transitLeg("T1_0800", "1", "S1", "A", "S2", "B", 28_800, 29_100, delaySec = 120) // +2m live delay
        val leg2 = transitLeg("T2_0810", "4", "S2", "B", "S3", "C", 29_400, 29_900)
        val base = Itinerary(
            legs = listOf(leg1, leg2),
            departureTimeSec = 28_920,
            arrivalTimeSec = 29_900,
            totalWalkMeters = 0,
            transferCount = 1,
            source = RoutingSource.LOCAL_RAPTOR,
        )

        val leg2Next = transitLeg("T2_0820", "4", "S2", "B", "S3", "C", 30_000, 30_500)
        val shifted = ItineraryLegShifter.replaceTransitLeg(base, legIndex = 1, replacementLeg = leg2Next)

        val keptLeg1 = shifted.legs[0] as ItineraryLeg.TransitLeg
        assertEquals(120, keptLeg1.delaySeconds)
        assertEquals(RealtimeTripStatus.LIVE, keptLeg1.realtimeStatus)
        assertEquals(28_920, keptLeg1.startTimeSec)
        assertEquals(29_220, keptLeg1.endTimeSec)
        // Same-stop transfer margin accounts for leg 1's live arrival: 30_000 - 29_220 = 780s
        assertEquals(780, (shifted.legs[1] as ItineraryLeg.TransitLeg).transferMarginSec)
    }
}
