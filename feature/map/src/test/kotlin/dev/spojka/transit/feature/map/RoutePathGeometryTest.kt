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
    fun `RouteGeometrySnapper snaps buses via OSRM, trains and trams via BRouter rail, caches separately, and skips subway or ferry`() = runTest {
        var roadRequests = 0
        var railRequests = 0
        val mockEngine = MockEngine { request ->
            val url = request.url.toString()
            if (url.contains("profile=rail")) {
                railRequests++
                respond(
                    content = """
                        {
                          "type": "FeatureCollection",
                          "features": [
                            {
                              "type": "Feature",
                              "geometry": {
                                "type": "LineString",
                                "coordinates": [
                                  [16.61278, 49.19062, 206.75],
                                  [16.62500, 49.20500, 212.0],
                                  [16.59927, 49.22751, 218.5]
                                ]
                              }
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/vnd.geo+json"),
                )
            } else {
                roadRequests++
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
        }
        val snapper = RouteGeometrySnapper(
            httpClient = HttpClient(mockEngine),
            requestTimeoutMs = 0L,
            railRequestTimeoutMs = 0L,
        )
        val stops = listOf(
            GeoPoint(49.19062, 16.61278),
            GeoPoint(49.22751, 16.59927),
        )

        // Subway and ferry skip snapping
        assertNull(snapper.snapToRoad(stops, RouteType.SUBWAY))
        assertNull(snapper.snapToRoad(stops, RouteType.FERRY))
        assertEquals(0, roadRequests)
        assertEquals(0, railRequests)

        // Rail routes snap onto real OSM railway tracks via BRouter rail profile
        val railFirst = snapper.snapToRoad(stops, RouteType.RAIL)
        assertNotNull(railFirst)
        assertEquals(3, railFirst!!.size)
        assertEquals(49.20500, railFirst[1].lat, 1e-5)
        assertEquals(16.62500, railFirst[1].lon, 1e-5)
        assertEquals(1, railRequests)
        assertEquals(0, roadRequests)

        // Rail cache hit (0 extra network calls)
        assertEquals(railFirst, snapper.snapToRoad(stops, RouteType.RAIL))
        assertEquals(1, railRequests)

        // Trams ALSO route via BRouter rail profile (follows railway=tram through pedestrian zones, not car roads)
        val tramFirst = snapper.snapToRoad(stops, RouteType.TRAM)
        assertNotNull(tramFirst)
        assertEquals(3, tramFirst!!.size)
        assertEquals(2, railRequests)
        assertEquals(0, roadRequests)

        // Tram cache hit (0 extra network calls)
        assertEquals(tramFirst, snapper.snapToRoad(stops, RouteType.TRAM))
        assertEquals(2, railRequests)

        // Same stop coordinates for a BUS use OSRM driving and do not collide with RAIL/TRAM cache
        val busFirst = snapper.snapToRoad(stops, RouteType.BUS)
        assertNotNull(busFirst)
        assertEquals(3, busFirst!!.size)
        assertEquals(49.17550, busFirst[1].lat, 1e-5)
        assertEquals(1, roadRequests)

        // Bus cache hit (0 extra network calls)
        assertEquals(busFirst, snapper.snapToRoad(stops, RouteType.BUS))
        assertEquals(1, roadRequests)
    }

    @Test
    fun `RouteGeometrySnapper rejects bogus opposite-track or car-zone detours via binary split`() = runTest {
        // 3 consecutive stops (~300m apart along Brno's pedestrian tram spine):
        // A -> B snaps cleanly onto tram tracks (~320m), whereas B -> C simulates an opposite-track
        // 3km detour loop. The snapper must split, keep A -> B snapped, and fall back to direct B -> C.
        val stopA = GeoPoint(49.19714, 16.60662) // Ceska
        val stopB = GeoPoint(49.19518, 16.60795) // Namesti Svobody
        val stopC = GeoPoint(49.19242, 16.60903) // Zelny trh

        val mockEngine = MockEngine { request ->
            val lonlats = request.url.parameters["lonlats"].orEmpty()
            val count = lonlats.split("|").size
            val coordsJson = when {
                // Full 3-stop chunk or B -> C pair returns a huge 3km ring-road detour
                count == 3 || lonlats.startsWith("16.60795") -> """
                    [
                      [16.60795, 49.19518, 215.0],
                      [16.62200, 49.19800, 215.0],
                      [16.62400, 49.19000, 215.0],
                      [16.60903, 49.19242, 215.0]
                    ]
                """.trimIndent()
                // A -> B pair returns accurate tram track curve right through Namesti Svobody
                else -> """
                    [
                      [16.60662, 49.19714, 218.0],
                      [16.60730, 49.19615, 216.0],
                      [16.60795, 49.19518, 215.0]
                    ]
                """.trimIndent()
            }
            respond(
                content = """
                    {
                      "type": "FeatureCollection",
                      "features": [
                        {
                          "type": "Feature",
                          "geometry": {
                            "type": "LineString",
                            "coordinates": $coordsJson
                          }
                        }
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/vnd.geo+json"),
            )
        }

        val snapper = RouteGeometrySnapper(
            httpClient = HttpClient(mockEngine),
            requestTimeoutMs = 0L,
            railRequestTimeoutMs = 0L,
        )

        val snapped = snapper.snapToRoad(listOf(stopA, stopB, stopC), RouteType.TRAM)
        assertNotNull(snapped)
        // Expected: A -> midpoint(16.60730, 49.19615) -> B -> C (detour at 16.622/16.624 rejected!)
        assertEquals(4, snapped!!.size)
        assertEquals(49.19615, snapped[1].lat, 1e-5)
        assertEquals(stopC.lat, snapped.last().lat, 1e-5)
        assertTrue(snapped.none { it.lon > 16.615 })
    }

    @Test
    fun `RouteGeometrySnapper returns null safely on HTTP error`() = runTest {
        val failingEngine = MockEngine {
            respond(content = "error", status = HttpStatusCode.ServiceUnavailable)
        }
        val snapper = RouteGeometrySnapper(
            httpClient = HttpClient(failingEngine),
            requestTimeoutMs = 0L,
            railRequestTimeoutMs = 0L,
        )
        val stops = listOf(GeoPoint(49.17216, 16.68437), GeoPoint(49.17950, 16.66350))
        assertNull(snapper.snapToRoad(stops, RouteType.BUS))
        assertNull(snapper.snapToRoad(stops, RouteType.TRAM))
        assertNull(snapper.snapToRoad(stops, RouteType.RAIL))
        assertTrue(RoutePathSplitter.splitAtPoint(emptyList(), 49.17, 16.68).upcoming.isEmpty())
    }
}
