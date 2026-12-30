package dev.spojka.transit.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CoreModelUtilsTest {

    @Test
    fun `parseToSeconds handles standard and post-midnight GTFS times`() {
        assertEquals(0, GtfsTime.parseToSeconds("00:00:00"))
        assertEquals(25_530, GtfsTime.parseToSeconds("7:05:30"))
        assertEquals(86_400, GtfsTime.parseToSeconds("24:00:00"))
        assertEquals(90_900, GtfsTime.parseToSeconds("25:15:00"))
        assertEquals("25:15:00", GtfsTime.formatToGtfsTime(90_900))
        assertEquals("01:15", GtfsTime.formatToDisplayTime(90_900))
        assertTrue(GtfsTime.isNextServiceDay(90_900))
        assertFalse(GtfsTime.isNextServiceDay(86_399))
    }

    @Test
    fun `parseToSecondsOrNull rejects malformed times`() {
        assertNull(GtfsTime.parseToSecondsOrNull(""))
        assertNull(GtfsTime.parseToSecondsOrNull("12:60:00"))
        assertNull(GtfsTime.parseToSecondsOrNull("12:00"))
        assertNull(GtfsTime.parseToSecondsOrNull("-01:00:00"))
    }

    @Test
    fun `TextNormalizer strips Czech and Slovak diacritics`() {
        assertEquals("ceska", TextNormalizer.toAsciiLowercase("Česká"))
        assertEquals("trencin, zeleznicna stanica", TextNormalizer.toAsciiLowercase("Trenčín, Železničná stanica"))
        assertEquals("mendlovo namesti", TextNormalizer.toAsciiLowercase("Mendlovo náměstí"))
    }

    @Test
    fun `TextNormalizer expands CZ and SK transit abbreviations`() {
        val hlNVariants = TextNormalizer.expandSearchVariants("hl. n.")
        assertTrue(hlNVariants.contains("hlavni nadrazi"))
        assertTrue(hlNVariants.contains("hlavna stanica"))

        val zstVariants = TextNormalizer.expandSearchVariants("Žel. st.")
        assertTrue(zstVariants.contains("zeleznicna stanica"))
        assertTrue(zstVariants.contains("zeleznicni stanice"))

        val fts = TextNormalizer.buildFts5MatchQuery("hl. n.")!!
        assertTrue(fts.contains("\"hlavni\"* AND \"nadrazi\"*"))
        assertTrue(fts.contains("\"hlavna\"* AND \"stanica\"*"))
    }

    @Test
    fun `ServiceCalendarResolver handles weekdays exceptions and midnight spillover`() {
        val calendars = listOf(
            ServiceCalendar(
                serviceId = "WEEKDAY",
                monday = true,
                tuesday = true,
                wednesday = true,
                thursday = true,
                friday = true,
                saturday = false,
                sunday = false,
                startDate = 20261201,
                endDate = 20261231,
            ),
            ServiceCalendar(
                serviceId = "WEEKEND",
                monday = false,
                tuesday = false,
                wednesday = false,
                thursday = false,
                friday = false,
                saturday = true,
                sunday = true,
                startDate = 20261201,
                endDate = 20261231,
            ),
        )
        // 2026-12-26 is Saturday; assume Friday 2026-12-25 was a holiday (WEEKDAY removed, HOLIDAY added)
        val exceptions = listOf(
            CalendarDateException("WEEKDAY", 20261225, CalendarDateException.REMOVED),
            CalendarDateException("HOLIDAY", 20261225, CalendarDateException.ADDED),
        )

        val fridayActive = ServiceCalendarResolver.resolveActiveServiceIds(
            LocalDate.of(2026, 12, 25),
            calendars,
            exceptions,
        )
        assertEquals(setOf("HOLIDAY"), fridayActive)

        val window = ServiceCalendarResolver.resolveWithMidnightSpillover(
            date = LocalDate.of(2026, 12, 26),
            calendars = calendars,
            exceptions = exceptions,
        )
        assertEquals(20261226, window.todayDate)
        assertEquals(setOf("WEEKEND"), window.todayServiceIds)
        assertEquals(20261225, window.yesterdayDate)
        assertEquals(setOf("HOLIDAY"), window.yesterdaySpilloverServiceIds)
    }

    @Test
    fun `RegionManifest deserializes both integer and ISO date strings`() {
        val json = Json { ignoreUnknownKeys = true }
        val payload = """
            {
              "schema_version": 1,
              "generated_at": "2026-12-30T02:00:00Z",
              "regions": {
                "cz_brno_jmk": {
                  "id": "cz_brno_jmk",
                  "country": "CZ",
                  "name": {"cs": "Brno", "sk": "Brno"},
                  "version": "20261230",
                  "db_url": "https://example.com/region_cz_brno_jmk.db.gz",
                  "db_sha256": "abc123",
                  "compressed_size_bytes": 1000,
                  "uncompressed_size_bytes": 4000,
                  "valid_from": "2026-12-23",
                  "valid_to": 20270501,
                  "updated_at": "2026-12-30T02:00:00Z"
                }
              }
            }
        """.trimIndent()

        val manifest = json.decodeFromString<RegionManifest>(payload)
        assertEquals(1, manifest.schemaVersion)
        val brno = manifest.regions["cz_brno_jmk"]!!
        assertEquals(20261223, brno.validFrom)
        assertEquals(20270501, brno.validTo)
    }

    @Test
    fun `PinnedRoute serializes and deserializes cleanly`() {
        val route = PinnedRoute(
            id = 7L,
            regionId = "cz_brno_jmk",
            originType = "STOP",
            originId = "HL_1",
            originLabel = "Hlavní nádraží",
            originLat = 49.190,
            originLon = 16.612,
            destType = "STOP",
            destId = "CESKA_1",
            destLabel = "Česká",
            destLat = 49.197,
            destLon = 16.606,
            createdAtEpochMs = 1_767_100_000_000L,
        )
        val encoded = Json.encodeToString(PinnedRoute.serializer(), route)
        val decoded = Json.decodeFromString(PinnedRoute.serializer(), encoded)
        assertEquals(route, decoded)
    }
}
