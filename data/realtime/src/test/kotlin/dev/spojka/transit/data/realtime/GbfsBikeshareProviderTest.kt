package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.network.SpojHttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GbfsBikeshareProviderTest {

    @Test
    fun `joins station_information, station_status, and free_bike_status while filtering invalid coords and docked duplicates`() = runTest {
        val discoveryJson = """
            {
              "last_updated": 1798652000,
              "ttl": 60,
              "data": {
                "cs": {
                  "feeds": [
                    {"name": "system_information", "url": "https://gbfs.test/cs/system_information.json"},
                    {"name": "station_information", "url": "https://gbfs.test/cs/station_information.json"},
                    {"name": "station_status", "url": "https://gbfs.test/cs/station_status.json"},
                    {"name": "free_bike_status", "url": "https://gbfs.test/cs/free_bike_status.json"}
                  ]
                }
              }
            }
        """.trimIndent()

        val systemInfoJson = """
            { "data": { "system_id": "nextbike_te", "name": "nextbike Brno" } }
        """.trimIndent()

        val stationInfoJson = """
            {
              "data": {
                "stations": [
                  {"station_id": "st_1", "name": "Veselá", "lat": 49.1948, "lon": 16.6065},
                  {"station_id": "st_2", "name": "Česká", "lat": 49.1972, "lon": 16.6050},
                  {"station_id": "st_uninstalled", "name": "Old Dock", "lat": 49.1900, "lon": 16.6100},
                  {"station_id": "st_bad_zero", "name": "Zero", "lat": 0.0, "lon": 0.0},
                  {"station_id": "st_bad_range", "name": "OutOfRange", "lat": 95.0, "lon": 16.6}
                ]
              }
            }
        """.trimIndent()

        val stationStatusJson = """
            {
              "data": {
                "stations": [
                  {"station_id": "st_1", "num_bikes_available": 8, "num_docks_available": 4, "is_installed": true},
                  {"station_id": "st_2", "num_bikes_available": 3, "num_docks_available": null, "is_installed": 1},
                  {"station_id": "st_uninstalled", "num_bikes_available": 1, "num_docks_available": 2, "is_installed": false}
                ]
              }
            }
        """.trimIndent()

        val freeBikeJson = """
            {
              "data": {
                "bikes": [
                  {"bike_id": "docked_dup", "station_id": "st_1", "lat": 49.1948, "lon": 16.6065, "is_reserved": false, "is_disabled": false},
                  {"bike_id": "free_ok", "lat": 49.2010, "lon": 16.6120, "is_reserved": false, "is_disabled": false},
                  {"bike_id": "free_reserved", "lat": 49.2020, "lon": 16.6130, "is_reserved": true, "is_disabled": false},
                  {"bike_id": "free_disabled", "lat": 49.2030, "lon": 16.6140, "is_reserved": false, "is_disabled": true},
                  {"bike_id": "free_bad_coord", "lat": 0.0, "lon": 0.0, "is_reserved": false, "is_disabled": false}
                ]
              }
            }
        """.trimIndent()

        val engine = MockEngine { request ->
            val body = when {
                request.url.encodedPath.endsWith("gbfs.json") -> discoveryJson
                request.url.encodedPath.endsWith("system_information.json") -> systemInfoJson
                request.url.encodedPath.endsWith("station_information.json") -> stationInfoJson
                request.url.encodedPath.endsWith("station_status.json") -> stationStatusJson
                request.url.encodedPath.endsWith("free_bike_status.json") -> freeBikeJson
                else -> "{}"
            }
            respond(
                content = body,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val provider = GbfsBikeshareProvider(SpojHttpClientFactory.create(engine))
        val stations = provider.fetchStations(
            regionId = "cz_brno_jmk",
            discoveryUrls = listOf("https://gbfs.test/gbfs.json"),
        ).getOrThrow()

        assertEquals(3, stations.size)

        val st1 = stations.first { it.stationId == "st_1" }
        assertEquals("nextbike Brno", st1.providerName)
        assertEquals("Veselá", st1.name)
        assertEquals(8, st1.bikesAvailable)
        assertEquals(4, st1.docksAvailable)
        assertFalse(st1.isFreeFloating)

        val st2 = stations.first { it.stationId == "st_2" }
        assertEquals(3, st2.bikesAvailable)
        assertNull(st2.docksAvailable)
        assertFalse(st2.isFreeFloating)

        val free = stations.first { it.stationId == "free_ok" }
        assertEquals("nextbike Brno", free.providerName)
        assertEquals(1, free.bikesAvailable)
        assertNull(free.docksAvailable)
        assertTrue(free.isFreeFloating)

        // Bounding box filter narrows results using cached data
        val filtered = provider.fetchStations(
            regionId = "cz_brno_jmk",
            discoveryUrls = listOf("https://gbfs.test/gbfs.json"),
            bbox = BoundingBox(minLat = 49.200, minLon = 16.610, maxLat = 49.205, maxLon = 16.615),
        ).getOrThrow()
        assertEquals(listOf("free_ok"), filtered.map { it.stationId })
    }

    @Test
    fun `caches per region for 60 seconds and refreshes after TTL expires`() = runTest {
        var currentTimeMs = 1_000_000L
        var discoveryRequests = 0

        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            if (path.endsWith("gbfs.json")) discoveryRequests++
            val body = when {
                path.endsWith("gbfs.json") -> """
                    {"data":{"en":{"feeds":[
                      {"name":"station_information","url":"https://gbfs.test/info.json"},
                      {"name":"station_status","url":"https://gbfs.test/status.json"}
                    ]}}}
                """.trimIndent()
                path.endsWith("info.json") -> """
                    {"data":{"stations":[{"station_id":"1","name":"Main","lat":48.15,"lon":17.11}]}}
                """.trimIndent()
                path.endsWith("status.json") -> """
                    {"data":{"stations":[{"station_id":"1","num_bikes_available":$discoveryRequests}]}}
                """.trimIndent()
                else -> "{}"
            }
            respond(
                content = body,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val provider = GbfsBikeshareProvider(
            httpClient = SpojHttpClientFactory.create(engine),
            cacheTtlMs = 60_000L,
            clockMs = { currentTimeMs },
        )

        val first = provider.fetchStations("sk_bratislava_idsbk", listOf("https://gbfs.test/gbfs.json")).getOrThrow()
        assertEquals(1, discoveryRequests)
        assertEquals(1, first.first().bikesAvailable)

        // 30s later -> served from cache
        currentTimeMs += 30_000L
        val second = provider.fetchStations("sk_bratislava_idsbk", listOf("https://gbfs.test/gbfs.json")).getOrThrow()
        assertEquals(1, discoveryRequests)
        assertEquals(1, second.first().bikesAvailable)

        // 61s after initial fetch -> cache expired, re-fetched
        currentTimeMs += 31_000L
        val third = provider.fetchStations("sk_bratislava_idsbk", listOf("https://gbfs.test/gbfs.json")).getOrThrow()
        assertEquals(2, discoveryRequests)
        assertEquals(2, third.first().bikesAvailable)
    }

    @Test
    fun `fails gracefully on HTTP errors or malformed payloads and merges surviving feeds`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.host) {
                "broken.test" -> respond("Internal Server Error", HttpStatusCode.InternalServerError)
                "badjson.test" -> respond("not-json", HttpStatusCode.OK)
                "ok.test" -> {
                    val body = when {
                        request.url.encodedPath.endsWith("gbfs.json") -> """
                            {"data":{"sk":{"feeds":[
                              {"name":"station_information","url":"https://ok.test/info.json"},
                              {"name":"station_status","url":"https://ok.test/status.json"}
                            ]}}}
                        """.trimIndent()
                        request.url.encodedPath.endsWith("info.json") -> """
                            {"data":{"stations":[{"station_id":"wb_1","name":"Alžbetka","lat":48.149,"lon":17.115}]}}
                        """.trimIndent()
                        else -> """
                            {"data":{"stations":[{"station_id":"wb_1","num_bikes_available":5,"num_docks_available":null}]}}
                        """.trimIndent()
                    }
                    respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val provider = GbfsBikeshareProvider(SpojHttpClientFactory.create(engine))

        // Partial failure: surviving feed still returns stations
        val partial = provider.fetchStations(
            regionId = "sk_bratislava_idsbk",
            discoveryUrls = listOf(
                "https://broken.test/gbfs.json",
                "https://badjson.test/gbfs.json",
                "https://ok.test/gbfs.json",
            ),
        ).getOrThrow()
        assertEquals(1, partial.size)
        assertEquals("wb_1", partial.first().stationId)

        // Total failure returns empty list gracefully
        val allBroken = provider.fetchStations(
            regionId = "broken_region",
            discoveryUrls = listOf("https://broken.test/gbfs.json"),
        ).getOrThrow()
        assertTrue(allBroken.isEmpty())
    }
}
