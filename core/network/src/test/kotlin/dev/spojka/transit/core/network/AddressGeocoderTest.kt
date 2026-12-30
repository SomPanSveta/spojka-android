package dev.spojka.transit.core.network

import dev.spojka.transit.core.model.BoundingBox
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class AddressGeocoderTest {

    private val brnoBbox = BoundingBox(48.61, 15.54, 49.65, 17.65)

    @Test
    fun `parses Photon GeoJSON and serves repeat queries from LRU cache`() = runTest {
        val hitCount = AtomicInteger(0)
        val engine = MockEngine { request ->
            hitCount.incrementAndGet()
            assertTrue(request.url.parameters["bbox"]?.contains("15.54") == true)
            respond(
                content = """
                    {
                      "features": [
                        {
                          "geometry": {"coordinates": [16.6068, 49.1951]},
                          "properties": {
                            "name": "Náměstí Svobody",
                            "street": "Náměstí Svobody",
                            "housenumber": "1",
                            "city": "Brno",
                            "postcode": "60200",
                            "countrycode": "cz"
                          }
                        }
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val geocoder = AddressGeocoder(SpojHttpClientFactory.create(engine))

        val first = geocoder.search("Náměstí Svobody", bbox = brnoBbox) as GeocoderResult.Success
        assertFalse(first.fromCache)
        assertEquals(1, first.addresses.size)
        assertEquals(GeocoderSource.PHOTON, first.addresses[0].source)
        assertEquals(49.1951, first.addresses[0].lat, 1e-6)
        assertEquals("CZ", first.addresses[0].countryCode)

        // Second query with different diacritics/casing hits LRU cache
        val second = geocoder.search("namesti svobody", bbox = brnoBbox) as GeocoderResult.Success
        assertTrue(second.fromCache)
        assertEquals(1, hitCount.get())
    }

    @Test
    fun `falls back to Nominatim when Photon fails and degrades safely when both fail`() = runTest {
        val engine = MockEngine { request ->
            if (request.url.host.contains("photon")) {
                respond(content = "Upstream error", status = HttpStatusCode.InternalServerError)
            } else {
                respond(
                    content = """
                        [
                          {
                            "display_name": "Mierové námestie 1, Trenčín, Slovensko",
                            "lat": "48.8945",
                            "lon": "18.0444",
                            "address": {
                              "road": "Mierové námestie",
                              "house_number": "1",
                              "town": "Trenčín",
                              "country_code": "sk"
                            }
                          }
                        ]
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }

        val geocoder = AddressGeocoder(SpojHttpClientFactory.create(engine))
        val res = geocoder.search("Mierové námestie", bbox = null) as GeocoderResult.Success
        assertEquals(1, res.addresses.size)
        assertEquals(GeocoderSource.NOMINATIM, res.addresses[0].source)
        assertEquals("SK", res.addresses[0].countryCode)

        val offlineEngine = MockEngine {
            respond(content = "Unavailable", status = HttpStatusCode.ServiceUnavailable)
        }
        val offlineGeocoder = AddressGeocoder(SpojHttpClientFactory.create(offlineEngine))
        val err = offlineGeocoder.search("Hlavní nádraží")
        assertTrue(err is GeocoderResult.OfflineOrError)
    }

    @Test
    fun `deduplicates identical Photon municipality and cadastral features for ponetovicka`() = runTest {
        val engine = MockEngine {
            respond(
                content = """
                    {
                      "features": [
                        {
                          "geometry": {"coordinates": [16.6846889, 49.1726612]},
                          "properties": {"name": "Ponětovická", "city": "Brno", "countrycode": "CZ"}
                        },
                        {
                          "geometry": {"coordinates": [16.7495682, 49.1512118]},
                          "properties": {"name": "Ponětovice", "city": "Ponětovice", "countrycode": "CZ"}
                        },
                        {
                          "geometry": {"coordinates": [16.7495682, 49.1512118]},
                          "properties": {"name": "Ponětovice", "city": "Ponětovice", "countrycode": "CZ"}
                        }
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val geocoder = AddressGeocoder(SpojHttpClientFactory.create(engine))
        val res = geocoder.search("ponetovicka", bbox = brnoBbox) as GeocoderResult.Success
        assertEquals(listOf("Ponětovická, Brno", "Ponětovice"), res.addresses.map { it.label })
    }
}
