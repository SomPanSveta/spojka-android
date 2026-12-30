package dev.spojka.transit.feature.map

import dev.spojka.transit.core.model.RouteType
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePathGeometryTest {

    @Test
    fun `RoutePathSplitter projects vehicle onto polyline and splits cleanly into passed and upcoming`() {
        val polyline = listOf(
            GeoPoint(49.1700, 16.6800),
            GeoPoint(49.1800, 16.6800),
            GeoPoint(49.1900, 16.6800),
        )

        val split = RoutePathSplitter.splitAtPoint(
            polyline = polyline,
            vehicleLat = 49.1750,
            vehicleLon = 16.6802, // slightly east of first segment midpoint
        )

        assertEquals(2, split.passed.size)
        assertEquals(49.1700, split.passed.first().lat, 1e-4)
        assertEquals(49.1750, split.passed.last().lat, 1e-4)

        assertEquals(3, split.upcoming.size)
        assertEquals(49.1750, split.upcoming.first().lat, 1e-4)
        assertEquals(49.1900, split.upcoming.last().lat, 1e-4)
    }

    @Test
    fun `RouteGeometrySnapper snaps bus stops via OSRM, caches results, and skips rail routes`() = runTest {
        var requestCount = 0
        val mockEngine = MockEngine {
            requestCount++
            respond(
                content = """
                    {
                      "code": "Ok",
                      "routes": [
                        {
                          "geometry": {
                            "type": "LineString",
                            "coordinates": [
                              [16.68437, 49.17216],
                              [16.67800, 49.17550],
                              [16.66350, 49.17950]
                            ]
                          }
                        }
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val snapper = RouteGeometrySnapper(HttpClient(mockEngine), requestTimeoutMs = 0L)
        val stops = listOf(
            GeoPoint(49.17216, 16.68437),
            GeoPoint(49.17950, 16.66350),
        )

        // Rail routes should never hit road routing
        assertNull(snapper.snapToRoad(stops, RouteType.RAIL))
        assertEquals(0, requestCount)

        // Bus routes snap onto real road points
        val first = snapper.snapToRoad(stops, RouteType.BUS)
        assertNotNull(first)
        assertEquals(3, first!!.size)
        assertEquals(49.17550, first[1].lat, 1e-5)
        assertEquals(16.67800, first[1].lon, 1e-5)
        assertEquals(1, requestCount)

        // Second identical request hits in-memory LRU cache (0 extra network calls)
        val cached = snapper.snapToRoad(stops, RouteType.BUS)
        assertEquals(first, cached)
        assertEquals(1, requestCount)
    }

    @Test
    fun `RouteGeometrySnapper returns null safely on HTTP error`() = runTest {
        val failingEngine = MockEngine {
            respond(content = "error", status = HttpStatusCode.ServiceUnavailable)
        }
        val snapper = RouteGeometrySnapper(HttpClient(failingEngine), requestTimeoutMs = 0L)
        val result = snapper.snapToRoad(
            listOf(GeoPoint(49.17216, 16.68437), GeoPoint(49.17950, 16.66350)),
            RouteType.BUS,
        )
        assertNull(result)
        assertTrue(RoutePathSplitter.splitAtPoint(emptyList(), 49.17, 16.68).upcoming.isEmpty())
    }
}
