package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.AlertEffect
import dev.spojka.transit.core.model.AlertSeverity
import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.network.SpojHttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class BrnoRealtimeAndAlertsTest {

    @Test
    fun `BrnoServiceAlertProvider parses live verified OpenDataBrno ArcGIS disruptions payload`() = runTest {
        val sampleJson = """
            {
              "features": [
                {
                  "attributes": {
                    "objectid": 1,
                    "diversionid": 8576,
                    "title": "Rudka",
                    "number_": "Rudka směr Domašov",
                    "publictext": "Z důvodu stavebního záboru je dočasně přesunuta zastávka Rudka o cca 20 metrů.",
                    "affectedlines": "423, 424",
                    "validfrom": "23.04.2025 08:05",
                    "validto": "31.03.2028 23:59",
                    "type_": "Z",
                    "isvalid": "-1",
                    "latitude": 49.241516,
                    "longitude": 16.330662
                  }
                }
              ]
            }
        """.trimIndent()

        val engine = MockEngine {
            respond(
                content = sampleJson,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val provider = BrnoServiceAlertProvider(SpojHttpClientFactory.create(engine))
        val alerts = provider.fetchAlerts().getOrThrow()

        assertEquals(1, alerts.size)
        val alert = alerts.first()
        assertEquals("idsjmk_8576", alert.id)
        assertEquals(listOf("423", "424"), alert.affectedRouteShortNames)
        assertEquals(AlertSeverity.WARNING, alert.severity)
        assertEquals(AlertEffect.STOP_MOVED, alert.effect)
        assertEquals(49.241516, alert.lat!!, 1e-6)
        assertEquals(16.330662, alert.lon!!, 1e-6)
        assertTrue(alert.activeFromEpochMs != null && alert.activeUntilEpochMs != null)
    }

    @Test
    fun `RealtimeRegistry falls back to SCHEDULE_ESTIMATED when Brno ArcGIS returns 499 Token Required`() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"error":{"code":499,"message":"Token Required"}}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val liveBrno = BrnoRealtimeVehicleProvider(SpojHttpClientFactory.create(engine))
        val fallbackEstimated = object : RealtimeVehicleProvider {
            override val regionId: String = "cz_brno_jmk"
            override val source: VehiclePositionSource = VehiclePositionSource.SCHEDULE_ESTIMATED
            override suspend fun fetchVehicles(
                bbox: BoundingBox?,
                routeShortNames: Set<String>?,
            ): Result<List<VehiclePosition>> = Result.success(
                listOf(
                    VehiclePosition(
                        vehicleId = "est_T1",
                        regionId = "cz_brno_jmk",
                        routeShortName = "1",
                        routeType = RouteType.TRAM,
                        lat = 49.195,
                        lon = 16.607,
                        source = VehiclePositionSource.SCHEDULE_ESTIMATED,
                        timestampEpochMs = 1_000L,
                    )
                )
            )
        }

        val registry = RealtimeRegistry(
            liveVehicleProviders = listOf(liveBrno),
            estimatedVehicleProviders = listOf(fallbackEstimated),
        )

        val vehicles = registry.getVehicles("cz_brno_jmk").getOrThrow()
        assertEquals(1, vehicles.size)
        assertEquals(VehiclePositionSource.SCHEDULE_ESTIMATED, vehicles.first().source)
    }

    @Test
    fun `isTripMetaConsistentWithVehicle rejects mismatched stale trip_id far from GPS position`() {
        // Real bus in Brno-Slatina (Řípská) falsely matched to tram 3 in city center via stale trip_id
        val slatinaVehicle = GtfsRtVehiclePosition(
            entityId = "36590",
            tripId = "39482",
            lat = 49.18198,
            lon = 16.69027,
            stopId = "U01297Z01",
            vehicleId = "36590",
            vehicleLabel = "3659",
        )
        val wrongTram3Meta = GtfsRtTripMeta(
            tripId = "39482",
            routeId = "L3",
            routeShortName = "3",
            routeType = RouteType.TRAM,
            headsign = "Bystrc, Rakovecká",
            stops = listOf(
                GtfsRtTripStop(1, "U1000Z1", 31_000, 31_000, 49.1951, 16.6068),
                GtfsRtTripStop(2, "U1001Z1", 31_120, 31_120, 49.1980, 16.6010),
            ),
        )
        assertTrue(!GtfsRtRealtimeProvider.isTripMetaConsistentWithVehicle(slatinaVehicle, wrongTram3Meta))

        // Correct trolleybus 33 in Slatina with matching stop U1297Z1
        val correctTrolley33Meta = GtfsRtTripMeta(
            tripId = "39482",
            routeId = "L33",
            routeShortName = "33",
            routeType = RouteType.TROLLEYBUS,
            headsign = "Hlavní nádraží",
            stops = listOf(
                GtfsRtTripStop(1, "U1297Z1", 31_000, 31_000, 49.1822, 16.6898),
                GtfsRtTripStop(2, "U1664Z1", 31_120, 31_120, 49.1841, 16.6780),
            ),
        )
        assertTrue(GtfsRtRealtimeProvider.isTripMetaConsistentWithVehicle(slatinaVehicle, correctTrolley33Meta))
    }

    @Test
    fun `estimateDelayFromGps guards pre-departure terminus, final-stop layover, stale stopId, and U00000Z00`() {
        val tz = ZoneId.of("Europe/Prague")
        fun epochAt(hour: Int, minute: Int, second: Int = 0): Long =
            LocalDate.of(2026, 12, 31).atTime(LocalTime.of(hour, minute, second)).atZone(tz).toEpochSecond()

        // 4-stop route ~4 km long: 09:00 -> 09:05 -> 09:10 -> 09:15
        val stops = listOf(
            GtfsRtTripStop(1, "U1000Z1", 32_400, 32_400, 49.1800, 16.6000), // 09:00
            GtfsRtTripStop(2, "U1001Z1", 32_700, 32_700, 49.1850, 16.6000), // 09:05 (~556m N)
            GtfsRtTripStop(3, "U1002Z1", 33_000, 33_000, 49.2100, 16.6000), // 09:10 (~3.3km N)
            GtfsRtTripStop(4, "U1003Z1", 33_300, 33_300, 49.2400, 16.6000), // 09:15 (~6.7km N)
        )

        // 1. Pre-departure vehicle parked at stops[0] 8 min before departure reporting next stop stops[1] -> 0s (NOT -480s)
        val preDepartureVp = GtfsRtVehiclePosition(
            entityId = "v1",
            tripId = "T1",
            lat = 49.1800,
            lon = 16.6000,
            stopId = "U01001Z01",
            isAtStop = false,
            timestampEpochSec = epochAt(8, 52),
        )
        assertEquals(0, GtfsRtRealtimeProvider.estimateDelayFromGps(preDepartureVp, stops, tz))

        // 2. Completed trip parked on layover 50m from final terminus 15 min past arrival -> null (NOT +900s)
        val finalLayoverVp = GtfsRtVehiclePosition(
            entityId = "v2",
            tripId = "T1",
            lat = 49.2404,
            lon = 16.6000,
            stopId = "U01003Z01",
            isAtStop = false,
            timestampEpochSec = epochAt(9, 30),
        )
        assertNull(GtfsRtRealtimeProvider.estimateDelayFromGps(finalLayoverVp, stops, tz))

        // 3. Genuinely late vehicle still 1.6 km before final terminus (halfway between stop 3 & 4) -> preserves positive delay!
        val genuinelyLateApproachingFinal = GtfsRtVehiclePosition(
            entityId = "v3",
            tripId = "T1",
            lat = 49.2250,
            lon = 16.6000,
            stopId = "U01003Z01",
            isAtStop = false,
            timestampEpochSec = epochAt(9, 25), // scheduled halfway is 09:12:30 -> +750s (+12.5m)
        )
        val lateDelay = GtfsRtRealtimeProvider.estimateDelayFromGps(genuinelyLateApproachingFinal, stops, tz)
        assertTrue("Expected genuine +12.5m delay when still en route to final stop, got $lateDelay", lateDelay != null && lateDelay in 700..800)

        // 4a. Stale vp.stopId pointing to stop 2 while GPS is 9 km away from entire route -> null
        val staleOffRouteVp = GtfsRtVehiclePosition(
            entityId = "v4",
            tripId = "T1",
            lat = 49.2650,
            lon = 16.7000,
            stopId = "U01001Z01",
            isAtStop = false,
            timestampEpochSec = epochAt(10, 15),
        )
        assertNull(GtfsRtRealtimeProvider.estimateDelayFromGps(staleOffRouteVp, stops, tz))

        // 4b. Stale vp.stopId pointing to stop 2 while GPS is actually right at stop 3 (3.3 km away from segment 1-2) -> falls back to stop 3!
        val staleButOnRouteVp = GtfsRtVehiclePosition(
            entityId = "v5",
            tripId = "T1",
            lat = 49.2100,
            lon = 16.6000,
            stopId = "U01001Z01",
            isAtStop = false,
            timestampEpochSec = epochAt(9, 11), // at stop 3 (scheduled 09:10) -> +60s, NOT +360s!
        )
        val fallbackDelay = GtfsRtRealtimeProvider.estimateDelayFromGps(staleButOnRouteVp, stops, tz)
        assertEquals(60, fallbackDelay)

        // 5. Sentinel U00000Z00 past trip end + 5 min grace -> null
        val sentinelFinishedVp = GtfsRtVehiclePosition(
            entityId = "v6",
            tripId = "T1",
            lat = 49.2100,
            lon = 16.6000,
            stopId = "U00000Z00",
            isAtStop = true,
            timestampEpochSec = epochAt(9, 25),
        )
        assertNull(GtfsRtRealtimeProvider.estimateDelayFromGps(sentinelFinishedVp, stops, tz))
    }
}
