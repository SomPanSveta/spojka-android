package dev.spojka.transit.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartTariffAndWearTest {

    private val brnoOptions = listOf(
        SmsTicketOption(
            id = "brno_24",
            phoneNumber = "90206",
            smsCode = "BRNO24",
            titleSk = "DPMB 24 hod",
            titleCs = "DPMB 24 hod",
            durationMinutes = 1440,
            priceLabel = "99 Kč",
            validityMinutes = 1440,
            priceNumeric = 99.0,
        ),
        SmsTicketOption(
            id = "brno_20",
            phoneNumber = "90206",
            smsCode = "BRNO20",
            titleSk = "DPMB 20 min",
            titleCs = "DPMB 20 min",
            durationMinutes = 20,
            priceLabel = "20 Kč",
            validityMinutes = 20,
            priceNumeric = 20.0,
        ),
        SmsTicketOption(
            id = "brno_75",
            phoneNumber = "90206",
            smsCode = "BRNO75",
            titleSk = "DPMB 75 min",
            titleCs = "DPMB 75 min",
            durationMinutes = 75,
            priceLabel = "29 Kč",
            validityMinutes = 75,
            priceNumeric = 29.0,
        ),
    )

    @Test
    fun `OccupancyStatus maps GTFS-RT wire codes 0 through 6 and defaults unknown`() {
        assertEquals(OccupancyStatus.EMPTY, OccupancyStatus.fromGtfsRtCode(0))
        assertEquals(OccupancyStatus.MANY_SEATS_AVAILABLE, OccupancyStatus.fromGtfsRtCode(1))
        assertEquals(OccupancyStatus.FEW_SEATS_AVAILABLE, OccupancyStatus.fromGtfsRtCode(2))
        assertEquals(OccupancyStatus.STANDING_ROOM_ONLY, OccupancyStatus.fromGtfsRtCode(3))
        assertEquals(OccupancyStatus.CRUSHED_STANDING_ROOM_ONLY, OccupancyStatus.fromGtfsRtCode(4))
        assertEquals(OccupancyStatus.FULL, OccupancyStatus.fromGtfsRtCode(5))
        assertEquals(OccupancyStatus.NOT_ACCEPTING_PASSENGERS, OccupancyStatus.fromGtfsRtCode(6))
        assertEquals(OccupancyStatus.UNKNOWN, OccupancyStatus.fromGtfsRtCode(7))
        assertEquals(OccupancyStatus.UNKNOWN, OccupancyStatus.fromGtfsRtCode(-1))
    }

    @Test
    fun `SmartTariffRecommender handles empty options, exact boundaries, ceil rounding, and fallback`() {
        assertNull(SmartTariffRecommender.recommend(600, emptyList()))

        // 15 min exact + 5 min default buffer = 20 min -> BRNO20 fits exactly
        assertEquals(
            "brno_20",
            SmartTariffRecommender.recommend(itineraryDurationSec = 900, options = brnoOptions)?.id,
        )

        // 15 min 1 sec -> ceil = 16 min + 5 min buffer = 21 min -> upgrades to BRNO75
        assertEquals(
            "brno_75",
            SmartTariffRecommender.recommend(itineraryDurationSec = 901, options = brnoOptions)?.id,
        )

        // 70 min exact + 5 min buffer = 75 min -> BRNO75 fits
        assertEquals(
            "brno_75",
            SmartTariffRecommender.recommend(itineraryDurationSec = 4200, options = brnoOptions)?.id,
        )

        // 71 min + 5 min buffer = 76 min -> BRNO24
        assertEquals(
            "brno_24",
            SmartTariffRecommender.recommend(itineraryDurationSec = 4260, options = brnoOptions)?.id,
        )

        // Exceeds all tickets (30 hours) -> falls back to longest-validity option (24h)
        assertEquals(
            "brno_24",
            SmartTariffRecommender.recommend(itineraryDurationSec = 30 * 3600, options = brnoOptions)?.id,
        )

        // Custom safety buffer = 0 allows 20 min exact on BRNO20
        assertEquals(
            "brno_20",
            SmartTariffRecommender.recommend(
                itineraryDurationSec = 1200,
                options = brnoOptions,
                safetyBufferMinutes = 0,
            )?.id,
        )

        // Negative duration clamped to 0 -> cheapest option covering buffer
        assertEquals(
            "brno_20",
            SmartTariffRecommender.recommend(itineraryDurationSec = -120, options = brnoOptions)?.id,
        )
    }

    @Test
    fun `SmartTariffRecommender picks cheaper option when two tickets both cover duration`() {
        val options = listOf(
            SmsTicketOption("promo_60", "90206", "P60", "60m", "60m", 60, "18 Kč", validityMinutes = 60, priceNumeric = 18.0),
            SmsTicketOption("std_30", "90206", "S30", "30m", "30m", 30, "25 Kč", validityMinutes = 30, priceNumeric = 25.0),
        )
        assertEquals("promo_60", SmartTariffRecommender.recommend(10 * 60, options)?.id)
    }

    @Test
    fun `SmartTariffRecommender falls back to durationMinutes when validityMinutes is null`() {
        val legacy = listOf(
            SmsTicketOption("leg_20", "90206", "L20", "20m", "20m", 20, "20 Kč", validityMinutes = null, priceNumeric = 20.0),
            SmsTicketOption("leg_60", "90206", "L60", "60m", "60m", 60, "30 Kč", validityMinutes = null, priceNumeric = 30.0),
        )
        assertEquals("leg_60", SmartTariffRecommender.recommend(25 * 60, legacy)?.id)
    }

    @Test
    fun `WearNotificationFormatter produces concise SK and CS 2-line copy and serializes snapshot`() {
        val delayedItem = WearDepartureItem(
            lineShortName = "1",
            headsign = "Řečkovice",
            countdownMinutes = 4,
            delayMinutes = 2,
            platformCode = "2",
        )
        val onTimeNow = WearDepartureItem(
            lineShortName = "22",
            headsign = "Bílá Hora",
            countdownMinutes = 0,
            delayMinutes = 0,
            platformCode = null,
        )
        val earlyItem = WearDepartureItem(
            lineShortName = "S3",
            headsign = "Tišnov",
            countdownMinutes = 9,
            delayMinutes = -1,
            platformCode = "4B",
        )

        val skDelayed = WearNotificationFormatter.formatDeparture(delayedItem, "sk")
        assertEquals("1 → Řečkovice · 4 min", skDelayed.title)
        assertEquals("Nást. 2 · Meškanie +2 min", skDelayed.body)

        val csDelayed = WearNotificationFormatter.formatDeparture(delayedItem, "cs")
        assertEquals("1 → Řečkovice · 4 min", csDelayed.title)
        assertEquals("Nást. 2 · Zpoždění +2 min", csDelayed.body)

        val skNow = WearNotificationFormatter.formatDeparture(onTimeNow, "sk")
        assertEquals("22 → Bílá Hora · teraz", skNow.title)
        assertEquals("Načas", skNow.body)

        val csNow = WearNotificationFormatter.formatDeparture(onTimeNow, "cs")
        assertEquals("22 → Bílá Hora · teď", csNow.title)
        assertEquals("Včas", csNow.body)

        val csEarly = WearNotificationFormatter.formatDeparture(earlyItem, "cs-CZ")
        assertTrue(csEarly.body.contains("Nást. 4B"))
        assertTrue(csEarly.body.contains("Napřed -1 min"))

        val snapshot = WearDeparturesSnapshot(
            stopName = "Hlavní nádraží",
            regionId = "cz_brno_jmk",
            generatedAtEpochMs = 1_767_100_000_000L,
            departures = listOf(delayedItem, onTimeNow, earlyItem),
        )
        val skSnap = WearNotificationFormatter.formatSnapshot(snapshot, "sk", maxItems = 2)
        assertEquals("Hlavní nádraží", skSnap.title)
        assertEquals("1 Řečkovice 4 min (+2) · 22 Bílá Hora teraz", skSnap.body)

        val emptySnap = snapshot.copy(departures = emptyList())
        assertEquals("Žiadne blízke odchody", WearNotificationFormatter.formatSnapshot(emptySnap, "sk").body)
        assertEquals("Žádné blízké odjezdy", WearNotificationFormatter.formatSnapshot(emptySnap, "cs").body)

        // JSON serialization round-trip
        val encoded = Json.encodeToString(WearDeparturesSnapshot.serializer(), snapshot)
        val decoded = Json.decodeFromString(WearDeparturesSnapshot.serializer(), encoded)
        assertEquals(snapshot, decoded)
    }
}
