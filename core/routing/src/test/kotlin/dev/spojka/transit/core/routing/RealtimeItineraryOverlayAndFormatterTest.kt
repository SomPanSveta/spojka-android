package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.RouteType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class RealtimeItineraryOverlayAndFormatterTest {

    private fun sampleTransferItinerary(): Itinerary {
        val leg1 = ItineraryLeg.TransitLeg(
            tripId = "TRAM_1",
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            routeColor = "E30613",
            headsign = "Řečkovice",
            fromStopId = "HLN",
            fromStopName = "Hlavní nádraží",
            fromPlatformCode = "2",
            toStopId = "CESKA_1",
            toStopName = "Česká",
            toPlatformCode = "1",
            startTimeSec = GtfsTime.parseToSeconds("08:00:00"),
            endTimeSec = GtfsTime.parseToSeconds("08:10:00"),
            fromLat = 49.1906,
            fromLon = 16.6128,
            toLat = 49.1976,
            toLon = 16.6056,
            fromZoneId = "100",
            toZoneId = "100",
        )
        val transfer = ItineraryLeg.TransferLeg(
            fromStopId = "CESKA_1",
            toStopId = "CESKA_4",
            distanceMeters = 80,
            startTimeSec = GtfsTime.parseToSeconds("08:10:00"),
            endTimeSec = GtfsTime.parseToSeconds("08:11:00"), // 60s walk
            fromStopName = "Česká",
            toStopName = "Česká",
            fromLat = 49.1976,
            fromLon = 16.6056,
            toLat = 49.1981,
            toLon = 16.6050,
            waitDurationSec = 240,
            transferMarginSec = 240,
            isSameStation = true,
        )
        val leg2 = ItineraryLeg.TransitLeg(
            tripId = "BUS_302",
            routeId = "R302",
            routeShortName = "302",
            routeType = RouteType.BUS,
            routeColor = "00A651",
            headsign = "Kuřim",
            fromStopId = "CESKA_4",
            fromStopName = "Česká",
            fromPlatformCode = "4",
            toStopId = "KURIM",
            toStopName = "Kuřim, žel. st.",
            startTimeSec = GtfsTime.parseToSeconds("08:15:00"), // 5 min gap, 4 min after 60s walk
            endTimeSec = GtfsTime.parseToSeconds("08:35:00"),
            fromLat = 49.1981,
            fromLon = 16.6050,
            toLat = 49.2981,
            toLon = 16.5333,
            fromZoneId = "100",
            toZoneId = "101",
            transferMarginSec = 240,
        )
        return Itinerary(
            legs = listOf(leg1, transfer, leg2),
            departureTimeSec = leg1.startTimeSec,
            arrivalTimeSec = leg2.endTimeSec,
            totalWalkMeters = 80,
            transferCount = 1,
            source = RoutingSource.LOCAL_RAPTOR,
            serviceDateIso = "2026-03-18",
            timezone = "Europe/Prague",
            zoneIds = listOf("100", "101"),
        )
    }

    @Test
    fun `realtime delay transitions transfer from SAFE to TIGHT to MISSED`() {
        val base = sampleTransferItinerary()

        // 1. Small delay (+60s -> arrives 08:11, walk 60s -> 08:12, next dep 08:15 -> 240s gap >= 180s -> SAFE)
        val safe = RealtimeItineraryOverlay.applyDelays(
            itinerary = base,
            delaysByTripId = mapOf("TRAM_1" to 60),
            minTransferTimeSec = 180,
        )
        assertFalse(safe.hasAtRiskTransfer)
        assertEquals(TransferRisk.SAFE, (safe.legs[1] as ItineraryLeg.TransferLeg).transferRisk)
        assertEquals(TransferRisk.SAFE, (safe.legs[2] as ItineraryLeg.TransitLeg).transferRisk)
        assertEquals(180, (safe.legs[2] as ItineraryLeg.TransitLeg).transferMarginSec)
        assertEquals(GtfsTime.parseToSeconds("08:01:00"), safe.departureTimeSec)

        // 2. Medium delay (+180s -> arrives 08:13, walk 60s -> 08:14, next dep 08:15 -> 120s gap < 180s, 60s after walk -> TIGHT)
        val tight = RealtimeItineraryOverlay.applyDelays(
            itinerary = base,
            delaysByTripId = mapOf("TRAM_1" to 180),
            minTransferTimeSec = 180,
        )
        assertTrue(tight.hasAtRiskTransfer)
        assertFalse(tight.hasCanceledLeg)
        assertEquals(TransferRisk.TIGHT, (tight.legs[1] as ItineraryLeg.TransferLeg).transferRisk)
        assertEquals(TransferRisk.TIGHT, (tight.legs[2] as ItineraryLeg.TransitLeg).transferRisk)
        assertEquals(60, (tight.legs[2] as ItineraryLeg.TransitLeg).transferMarginSec)

        // 3. Large delay (+300s -> arrives 08:15, walk 60s -> 08:16 > 08:15 -> margin -60s -> MISSED)
        val missed = RealtimeItineraryOverlay.applyDelays(
            itinerary = base,
            delaysByTripId = mapOf("TRAM_1" to 300),
            minTransferTimeSec = 180,
        )
        assertTrue(missed.hasAtRiskTransfer)
        assertEquals(TransferRisk.MISSED, (missed.legs[1] as ItineraryLeg.TransferLeg).transferRisk)
        assertEquals(TransferRisk.MISSED, (missed.legs[2] as ItineraryLeg.TransitLeg).transferRisk)
        assertEquals(-60, (missed.legs[2] as ItineraryLeg.TransitLeg).transferMarginSec)

        // 4. Both legs delayed equally (+300s each -> connection preserved -> SAFE!)
        val bothDelayed = RealtimeItineraryOverlay.applyDelays(
            itinerary = base,
            delaysByTripId = mapOf("TRAM_1" to 300, "BUS_302" to 300),
            minTransferTimeSec = 180,
        )
        assertFalse(bothDelayed.hasAtRiskTransfer)
        assertEquals(TransferRisk.SAFE, (bothDelayed.legs[2] as ItineraryLeg.TransitLeg).transferRisk)
        assertEquals(GtfsTime.parseToSeconds("08:40:00"), bothDelayed.arrivalTimeSec)
    }

    @Test
    fun `canceled trip and skipped stop flag itinerary as canceled and transfer missed`() {
        val base = sampleTransferItinerary()

        val canceled = RealtimeItineraryOverlay.applyUpdates(
            itinerary = base,
            updatesByTripId = mapOf(
                "BUS_302" to RealtimeTripUpdate(
                    tripId = "BUS_302",
                    status = RealtimeTripStatus.CANCELED,
                )
            ),
        )
        assertTrue(canceled.hasCanceledLeg)
        assertTrue(canceled.hasAtRiskTransfer)
        assertEquals(RealtimeTripStatus.CANCELED, (canceled.legs[2] as ItineraryLeg.TransitLeg).realtimeStatus)
        assertEquals(TransferRisk.MISSED, (canceled.legs[2] as ItineraryLeg.TransitLeg).transferRisk)

        val skipped = RealtimeItineraryOverlay.applyUpdates(
            itinerary = base,
            updatesByTripId = mapOf(
                "TRAM_1" to RealtimeTripUpdate(
                    tripId = "TRAM_1",
                    status = RealtimeTripStatus.LIVE,
                    skippedStopIds = setOf("CESKA_1"),
                )
            ),
        )
        assertTrue(skipped.hasCanceledLeg)
        assertTrue(skipped.hasAtRiskTransfer)
        assertEquals(RealtimeTripStatus.SKIPPED, (skipped.legs[0] as ItineraryLeg.TransitLeg).realtimeStatus)

        // Convenience applyDelaysAndCancellations: cancellation takes precedence over delay
        val merged = RealtimeItineraryOverlay.applyDelaysAndCancellations(
            itinerary = base,
            delaysByTripId = mapOf("TRAM_1" to 120, "BUS_302" to 240),
            canceledTripIds = setOf("BUS_302"),
        )
        assertTrue(merged.hasCanceledLeg)
        assertTrue(merged.hasAtRiskTransfer)
        val firstLeg = merged.legs[0] as ItineraryLeg.TransitLeg
        val secondLeg = merged.legs[2] as ItineraryLeg.TransitLeg
        assertEquals(120, firstLeg.delaySeconds)
        assertFalse(firstLeg.isCanceled)
        assertTrue(secondLeg.isCanceled)
        assertEquals(RealtimeTripStatus.CANCELED, secondLeg.realtimeStatus)
        assertEquals(TransferRisk.MISSED, secondLeg.transferRisk)
    }

    @Test
    fun `ItineraryTextFormatter formats SK and CS summaries and CalendarEventSpec handles midnight rollover`() {
        val base = sampleTransferItinerary()
        val tight = RealtimeItineraryOverlay.applyDelays(base, mapOf("TRAM_1" to 180))

        val skText = ItineraryTextFormatter.formatSummary(tight, SummaryLocale.SK)
        assertTrue("SK should use Spoj", skText.contains("Spoj:"))
        assertTrue("SK should use Električka", skText.contains("Električka 1"))
        assertTrue("SK should show 1 prestup", skText.contains("1 prestup"))
        assertTrue("SK should show Zóny", skText.contains("Zóny: 100, 101"))
        assertTrue("SK should show delay", skText.contains("[+3 min]"))
        assertTrue("SK should show tight warning", skText.contains("Tesný prestup"))

        val csText = ItineraryTextFormatter.formatSummary(tight, SummaryLocale.CS)
        assertTrue("CS should use Spojení", csText.contains("Spojení:"))
        assertTrue("CS should use Tramvaj", csText.contains("Tramvaj 1"))
        assertTrue("CS should show 1 přestup", csText.contains("1 přestup"))
        assertTrue("CS should show tight warning", csText.contains("Těsný přestup"))

        // Midnight rollover calendar event: 23:50 on 2026-03-18 -> 24:32 (00:32 on 2026-03-19)
        val nightItinerary = base.copy(
            departureTimeSec = GtfsTime.parseToSeconds("23:50:00"),
            arrivalTimeSec = GtfsTime.parseToSeconds("24:32:00"),
        )
        val serviceDate = LocalDate.of(2026, 3, 18)
        val spec = ItineraryTextFormatter.toCalendarEventSpec(nightItinerary, serviceDate, SummaryLocale.CS)
        val zone = ZoneId.of("Europe/Prague")
        val expectedStart = LocalDate.of(2026, 3, 18).atTime(23, 50).atZone(zone).toInstant().toEpochMilli()
        val expectedEnd = LocalDate.of(2026, 3, 19).atTime(0, 32).atZone(zone).toInstant().toEpochMilli()

        assertEquals(expectedStart, spec.startEpochMillis)
        assertEquals(expectedEnd, spec.endEpochMillis)
        assertEquals(42 * 60 * 1000L, spec.endEpochMillis - spec.startEpochMillis)
        assertEquals("Europe/Prague", spec.timezone)
        assertTrue(spec.title.contains("Hlavní nádraží"))
        assertTrue(spec.title.contains("1 → 302"))
    }
}
