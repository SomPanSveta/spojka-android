package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.network.SpojHttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId

/**
 * Real-world audit executing production [GtfsRtProtoDecoder], [GtfsRtRealtimeProvider],
 * [BrnoServiceAlertProvider], [ElevatorOutageProvider], and [GbfsBikeshareProvider] against
 * live downloaded KORDIS GTFS-RT, OpenDataBrno alerts, DPP lift HTML, and Nextbike GBFS feeds.
 * Activated only when `-Dspoj.liveAuditDir=<dir>` points to the downloaded audit snapshots.
 */
class LiveRealtimeProvidersAuditTest {

    @Serializable
    private data class ExportedStop(
        val stopSequence: Int,
        val stopId: String,
        val arrivalSec: Int,
        val departureSec: Int,
        val lat: Double,
        val lon: Double,
    )

    @Serializable
    private data class ExportedTripMeta(
        val tripId: String,
        val routeId: String,
        val routeShortName: String,
        val routeType: Int,
        val headsign: String? = null,
        val wheelchairAccessible: Boolean = false,
        val stops: List<ExportedStop> = emptyList(),
    )

    private val json = Json { ignoreUnknownKeys = true }

    private fun liveDir(): File? {
        val prop = System.getenv("SPOJ_LIVE_AUDIT_DIR") ?: System.getProperty("spoj.liveAuditDir") ?: return null
        val dir = File(prop)
        return dir.takeIf { it.isDirectory && File(it, "kordis_gtfsReal.dat").isFile }
    }

    @Test
    fun `audit real KORDIS gtfsReal_dat decoding, consistency, hasScheduleMismatch, and dedup via production GtfsRtRealtimeProvider`() = runTest {
        val dir = liveDir()
        assumeTrue("Set -Dspoj.liveAuditDir to run live GTFS-RT audit", dir != null)

        val rtBytes = File(dir!!, "kordis_gtfsReal.dat").readBytes()
        val exportedMeta = json.decodeFromString<Map<String, ExportedTripMeta>>(
            File(dir, "brno_trip_meta_for_rt.json").readText()
        )
        val tripMetaMap: Map<String, GtfsRtTripMeta> = exportedMeta.mapValues { (_, m) ->
            GtfsRtTripMeta(
                tripId = m.tripId,
                routeId = m.routeId,
                routeShortName = m.routeShortName,
                routeType = RouteType.fromGtfsCode(m.routeType),
                headsign = m.headsign,
                wheelchairAccessible = m.wheelchairAccessible,
                stops = m.stops.map { s ->
                    GtfsRtTripStop(s.stopSequence, s.stopId, s.arrivalSec, s.departureSec, s.lat, s.lon)
                },
            )
        }

        // 1. Direct protobuf decoding
        val decoded = GtfsRtProtoDecoder.decodeFeed(rtBytes)
        assertTrue("Expected >500 raw KORDIS VehiclePositions, got ${decoded.vehiclePositions.size}", decoded.vehiclePositions.size > 500)
        assertTrue("Expected valid header timestamp", (decoded.timestampEpochSec ?: 0L) > 1_700_000_000L)

        // 2. Production GtfsRtRealtimeProvider end-to-end execution
        val engine = MockEngine {
            respond(
                content = rtBytes,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/octet-stream"),
            )
        }
        val provider = GtfsRtRealtimeProvider(
            httpClient = SpojHttpClientFactory.create(engine),
            regionId = "cz_brno_jmk",
            vehiclePositionsUrl = "https://kordis-jmk.cz/gtfs/gtfsReal.dat",
            alertsUrl = "https://kordis-jmk.cz/gtfs/gtfsReal.dat",
            timezone = ZoneId.of("Europe/Prague"),
            tripMetadataResolver = { ids -> ids.mapNotNull { id -> tripMetaMap[id]?.let { id to it } }.toMap() },
        )

        val vehicles = provider.fetchVehicles().getOrThrow()
        val gtfsRtAlerts = provider.fetchAlerts().getOrThrow()
        assertFalse("hasScheduleMismatch must be false when live Brno DB matches KORDIS feed", provider.hasScheduleMismatch)
        assertTrue("Expected >500 consistent live vehicles before dedup, got ${vehicles.size}", vehicles.size > 500)

        // 3. Apply exact MapViewModel 3-stage physical vehicle deduplication
        val deduped = vehicles
            .asSequence()
            .filter { SchedulePositionInterpolator.isValidCoordinate(it.lat, it.lon) }
            .sortedWith(
                compareByDescending<VehiclePosition> { it.delaySeconds != null }
                    .thenByDescending { it.timestampEpochMs }
                    .thenBy { it.vehicleId }
            )
            .distinctBy { v ->
                val tid = v.tripId?.trim()?.takeIf { it.isNotEmpty() }
                if (tid != null) "${v.regionId}|trip|$tid" else v.vehicleId
            }
            .distinctBy { v ->
                val fleetLabel = v.vehicleLabel?.trim()?.takeIf { it.isNotEmpty() }
                if (fleetLabel != null) "${v.regionId}|fleet|$fleetLabel" else v.vehicleId
            }
            .distinctBy { v ->
                val latBucket = kotlin.math.round(v.lat * 10_000.0).toLong()
                val lonBucket = kotlin.math.round(v.lon * 10_000.0).toLong()
                "${v.regionId}|${v.routeShortName}|${v.headsign.orEmpty()}|$latBucket|$lonBucket"
            }
            .toList()

        val delays = deduped.mapNotNull { it.delaySeconds }.sorted()
        val medianDelay = delays.getOrNull(delays.size / 2)
        val p95Delay = delays.getOrNull((delays.size * 0.95).toInt())
        val maxDelay = delays.lastOrNull()
        val minDelay = delays.firstOrNull()
        println(
            "AUDIT_KOTLIN_GTFSRT: rawVp=${decoded.vehiclePositions.size}, gtfsRtAlerts=${gtfsRtAlerts.size}, " +
                "hasScheduleMismatch=${provider.hasScheduleMismatch}, mapped=${vehicles.size}, deduped=${deduped.size}, " +
                "delaysCount=${delays.size}, min=${minDelay}s, p50=${medianDelay}s, p95=${p95Delay}s, max=${maxDelay}s"
        )
        assertTrue("Expected realistic physical fleet count (>200, <800), got ${deduped.size}", deduped.size in 200..800)
        assertTrue("Expected no bogus pre-departure early delays (<-5m), got min=${minDelay}s", (minDelay ?: 0) >= -300)
        assertTrue("Expected no bogus layover/stale extreme delays (>40m), got max=${maxDelay}s", (maxDelay ?: 0) <= 2_400)
    }

    @Test
    fun `audit real BrnoServiceAlertProvider, ElevatorOutageProvider, and GbfsBikeshareProvider on live snapshots`() = runTest {
        val dir = liveDir()
        assumeTrue("Set -Dspoj.liveAuditDir to run live auxiliary providers audit", dir != null)

        // 1. BrnoServiceAlertProvider on live ArcGIS JSON
        val alertsJson = File(dir!!, "brno_alerts.json").readText()
        val alertsEngine = MockEngine {
            respond(alertsJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val brnoAlerts = BrnoServiceAlertProvider(SpojHttpClientFactory.create(alertsEngine)).fetchAlerts().getOrThrow()
        assertTrue("Expected live Brno alerts > 0, got ${brnoAlerts.size}", brnoAlerts.isNotEmpty())
        println("AUDIT_KOTLIN_BRNO_ALERTS: parsed=${brnoAlerts.size}, sample='${brnoAlerts.first().title}' lines=${brnoAlerts.first().affectedRouteShortNames}")

        // 2. ElevatorOutageProvider on live DPP HTML
        val dppHtml = File(dir, "dpp_elevators.html").readText()
        val elevEngine = MockEngine {
            respond(dppHtml, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html"))
        }
        val outages = ElevatorOutageProvider(SpojHttpClientFactory.create(elevEngine))
            .fetchOutages("https://www.dpp.cz/cestovani/bezbarierove-cestovani/stav-vytahu-a-plosin")
            .getOrThrow()
        println("AUDIT_KOTLIN_DPP_ELEVATORS: htmlBytes=${dppHtml.length}, activeOutages=${outages.size}")

        // 3. GbfsBikeshareProvider on live Nextbike Brno + Praha bundles
        val gbfsMap = json.decodeFromString<Map<String, String>>(File(dir, "gbfs_live_bundle.json").readText())
        val gbfsEngine = MockEngine { req ->
            val body = gbfsMap[req.url.toString()] ?: error("Unexpected GBFS URL ${req.url}")
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val gbfsProvider = GbfsBikeshareProvider(SpojHttpClientFactory.create(gbfsEngine))
        val brnoBikes = gbfsProvider.fetchStations(
            regionId = "cz_brno_jmk",
            discoveryUrls = listOf("https://gbfs.nextbike.net/maps/gbfs/v2/nextbike_te/gbfs.json"),
        ).getOrThrow()
        val prahaBikes = gbfsProvider.fetchStations(
            regionId = "cz_praha_pid",
            discoveryUrls = listOf("https://gbfs.nextbike.net/maps/gbfs/v2/nextbike_tg/gbfs.json"),
        ).getOrThrow()

        assertTrue("Expected >200 Nextbike Brno stations, got ${brnoBikes.size}", brnoBikes.size > 200)
        assertTrue("Expected >1000 Nextbike Praha stations, got ${prahaBikes.size}", prahaBikes.size > 1000)
        println(
            "AUDIT_KOTLIN_GBFS: brnoTotal=${brnoBikes.size} (docked=${brnoBikes.count { !it.isFreeFloating }}, free=${brnoBikes.count { it.isFreeFloating }}, bikes=${brnoBikes.sumOf { it.bikesAvailable }}), " +
                "prahaTotal=${prahaBikes.size} (docked=${prahaBikes.count { !it.isFreeFloating }}, free=${prahaBikes.count { it.isFreeFloating }}, bikes=${prahaBikes.sumOf { it.bikesAvailable }})"
        )
    }
}
