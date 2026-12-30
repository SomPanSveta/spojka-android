package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.network.SpojHttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ElevatorOutageProviderTest {

    @Test
    fun `parses JSON outage feeds, skips operational entries, and caches for 5 minutes`() = runTest {
        var nowMs = 5_000_000L
        var requestCount = 0

        val jsonPayload = """
            {
              "outages": [
                {
                  "id": "el_101",
                  "stationName": "Muzeum",
                  "description": "Výtah u výstupu na Václavské náměstí mimo provoz z technických důvodů.",
                  "validFrom": "2026-12-30T08:00:00Z",
                  "validTo": "2026-12-31T20:00:00Z",
                  "status": "out_of_service"
                },
                {
                  "id": "el_102",
                  "station_name": "Hlavní nádraží",
                  "text": "Plošina na nástupiště C v opravě",
                  "valid_from": "2026-12-30T09:00:00Z"
                },
                {
                  "id": "el_ok",
                  "stationName": "Můstek",
                  "description": "V provozu",
                  "status": "operational"
                }
              ]
            }
        """.trimIndent()

        val engine = MockEngine {
            requestCount++
            respond(
                content = jsonPayload,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val provider = ElevatorOutageProvider(
            httpClient = SpojHttpClientFactory.create(engine),
            cacheTtlMs = 5 * 60_000L,
            clockMs = { nowMs },
        )

        val first = provider.fetchOutages("https://example.com/outages.json").getOrThrow()
        assertEquals(1, requestCount)
        assertEquals(2, first.size)
        assertEquals("el_101", first[0].id)
        assertEquals("Muzeum", first[0].stationName)
        assertEquals("2026-12-30T08:00:00Z", first[0].validFromIso)
        assertEquals("2026-12-31T20:00:00Z", first[0].validToIso)
        assertEquals("Hlavní nádraží", first[1].stationName)

        // Within 5-minute TTL -> served from cache
        nowMs += 4 * 60_000L
        val cached = provider.fetchOutages("https://example.com/outages.json").getOrThrow()
        assertEquals(1, requestCount)
        assertEquals(2, cached.size)

        // After 5-minute TTL -> re-fetched
        nowMs += 2 * 60_000L
        val refreshed = provider.fetchOutages("https://example.com/outages.json").getOrThrow()
        assertEquals(2, requestCount)
        assertEquals(2, refreshed.size)
    }

    @Test
    fun `parses official DPP barrier-free HTML page extracting only non-operational elevators`() = runTest {
        val dppHtml = """
            <div class="js-filterName" data-text="Nemocnice Motol do centra">
              <div class="Heading Heading--6"><strong>Nemocnice Motol do centra</strong></div>
              <ul>
                <li class="Liftlist-item Liftlist-item--green">
                  <span class="Liftlist-marker"><svg class="Icon"><use href="#ok"/></svg></span>
                  Výtah 487 (Z / Na nástupiště) je&nbsp;<strong>v&nbsp;provozu</strong>
                </li>
              </ul>
            </div>
            <div class="js-filterName" data-text="Anděl">
              <div class="Heading Heading--6"><strong>Anděl</strong></div>
              <ul>
                <li class="Liftlist-item Liftlist-item--red">
                  <span class="Liftlist-marker"><svg class="Icon"><use href="#err"/></svg></span>
                  Výtah 112 (Na Knížecí) je&nbsp;<strong>mimo&nbsp;provoz</strong> do odvolání
                </li>
              </ul>
            </div>
        """.trimIndent()

        val engine = MockEngine {
            respond(
                content = dppHtml,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/html"),
            )
        }
        val provider = ElevatorOutageProvider(SpojHttpClientFactory.create(engine))
        val outages = provider.fetchOutages("https://www.dpp.cz/cestovani/bezbarierove-cestovani/stav-vytahu-a-plosin").getOrThrow()

        assertEquals(1, outages.size)
        assertEquals("Anděl", outages.first().stationName)
        assertEquals("Výtah 112 (Na Knížecí) je mimo provoz do odvolání", outages.first().description)
    }

    @Test
    fun `fails gracefully on null URL, HTTP errors, and malformed JSON without caching failures`() = runTest {
        var fail = true
        val engine = MockEngine {
            if (fail) {
                respond("Service Unavailable", HttpStatusCode.ServiceUnavailable)
            } else {
                respond("""[{"id":"e1","stationName":"Florenc","description":"Mimo provoz"}]""", HttpStatusCode.OK)
            }
        }
        val provider = ElevatorOutageProvider(SpojHttpClientFactory.create(engine))

        assertTrue(provider.fetchOutages(null).getOrThrow().isEmpty())
        assertTrue(provider.fetchOutages("   ").getOrThrow().isEmpty())
        assertTrue(provider.fetchOutages("https://example.com/e.json").getOrThrow().isEmpty())

        // Subsequent retry succeeds immediately because failed response was not cached
        fail = false
        val recovered = provider.fetchOutages("https://example.com/e.json").getOrThrow()
        assertEquals(1, recovered.size)
        assertEquals("Florenc", recovered.first().stationName)
    }

    @Test
    fun `forStationName matches Czech diacritics and metro platform suffixes accurately`() {
        val outages = listOf(
            ElevatorOutage("1", "Hlavní nádraží", "Výtah mimo provoz"),
            ElevatorOutage("2", "Muzeum", "Výtah u trasy A mimo provoz"),
            ElevatorOutage("3", "Nemocnice Motol do centra", "Výtah 487 mimo provoz"),
            ElevatorOutage("4", "Anděl", "Plošina mimo provoz"),
        )

        assertEquals(listOf("1"), ElevatorOutageProvider.forStationName(outages, "Hlavni nadrazi").map { it.id })
        assertEquals(listOf("1"), ElevatorOutageProvider.forStationName(outages, "Hlavní nádraží (metro C)").map { it.id })
        assertEquals(listOf("2"), ElevatorOutageProvider.forStationName(outages, "Muzeum - A").map { it.id })
        assertEquals(listOf("3"), ElevatorOutageProvider.forStationName(outages, "Nemocnice Motol").map { it.id })
        assertEquals(listOf("4"), ElevatorOutageProvider.forStationName(outages, "andel").map { it.id })
        assertTrue(ElevatorOutageProvider.forStationName(outages, "Můstek").isEmpty())
        assertTrue(ElevatorOutageProvider.forStationName(outages, "  ").isEmpty())
    }
}
