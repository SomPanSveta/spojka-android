package dev.spojka.transit.feature.map

import dev.spojka.transit.core.model.RouteType
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToLong

data class SplitRoutePath(
    val passed: List<GeoPoint>,
    val upcoming: List<GeoPoint>,
)

/**
 * Pure Kotlin geometric helper that projects a live vehicle coordinate onto its route polyline
 * and splits the polyline into `passed` (behind vehicle) and `upcoming` (ahead of vehicle).
 */
object RoutePathSplitter {

    fun splitAtPoint(
        polyline: List<GeoPoint>,
        vehicleLat: Double,
        vehicleLon: Double,
    ): SplitRoutePath {
        if (polyline.size < 2 || !MapGeoJsonBuilder.isValidCoordinate(vehicleLat, vehicleLon)) {
            return SplitRoutePath(passed = emptyList(), upcoming = polyline)
        }

        val cosLat = cos(Math.toRadians(vehicleLat)).coerceAtLeast(0.01)
        var bestSegIdx = 0
        var bestT = 0.0
        var bestDistSq = Double.POSITIVE_INFINITY
        var bestProj = polyline.first()

        for (i in 0 until polyline.lastIndex) {
            val a = polyline[i]
            val b = polyline[i + 1]

            val ax = a.lon * cosLat
            val ay = a.lat
            val bx = b.lon * cosLat
            val by = b.lat
            val px = vehicleLon * cosLat
            val py = vehicleLat

            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq <= 1e-14) {
                0.0
            } else {
                (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0.0, 1.0)
            }

            val projX = ax + t * dx
            val projY = ay + t * dy
            val distSq = (px - projX) * (px - projX) + (py - projY) * (py - projY)
            if (distSq < bestDistSq) {
                bestDistSq = distSq
                bestSegIdx = i
                bestT = t
                bestProj = GeoPoint(
                    lat = a.lat + t * (b.lat - a.lat),
                    lon = a.lon + t * (b.lon - a.lon),
                )
            }
        }

        val passed = buildList {
            for (i in 0..bestSegIdx) add(polyline[i])
            if (bestT > 1e-4) add(bestProj)
        }
        val upcoming = buildList {
            if (bestT < 1.0 - 1e-4) add(bestProj)
            for (i in (bestSegIdx + 1)..polyline.lastIndex) add(polyline[i])
        }

        return SplitRoutePath(
            passed = if (passed.size >= 2) passed else emptyList(),
            upcoming = if (upcoming.size >= 2) upcoming else polyline,
        )
    }
}

/**
 * Snaps stop-to-stop transit coordinates onto real OpenStreetMap geometry when a GTFS feed omits
 * `shapes.txt` (such as Brno IDS JMK):
 * - **Buses, trolleybuses, trams:** OSRM `driving` road routing.
 * - **Trains ([RouteType.RAIL]):** BRouter `rail` profile routing along actual OSM railway tracks.
 *
 * Results are cached in memory per `(mode, stop sequence)`, bounded by tight timeouts, and fail
 * safely to `null` so offline mode always keeps the instant local polyline.
 */
class RouteGeometrySnapper(
    private val httpClient: HttpClient,
    private val baseUrl: String = DEFAULT_OSRM_BASE_URL,
    private val railBaseUrl: String = DEFAULT_BROUTER_RAIL_BASE_URL,
    private val requestTimeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val railRequestTimeoutMs: Long = DEFAULT_RAIL_TIMEOUT_MS,
) {
    private val mutex = Mutex()
    private val cache = LinkedHashMap<String, List<GeoPoint>>(64, 0.75f, true)

    suspend fun snapToRoad(
        stopPoints: List<GeoPoint>,
        routeType: RouteType,
    ): List<GeoPoint>? {
        // Subways (underground) and ferries (waterways) stay on their direct/GTFS geometry
        if (routeType == RouteType.SUBWAY || routeType == RouteType.FERRY) {
            return null
        }

        val cleanStops = deduplicateConsecutive(
            stopPoints.filter { MapGeoJsonBuilder.isValidCoordinate(it.lat, it.lon) }
        )
        if (cleanStops.size < 2) return null

        val isRail = routeType == RouteType.RAIL
        val cacheKey = "${if (isRail) "rail" else "road"}|${buildCacheKey(cleanStops)}"
        mutex.withLock {
            cache[cacheKey]?.let { return it }
        }

        val snapped = if (isRail) {
            fetchChunkedRailGeometry(cleanStops)
        } else {
            fetchChunkedRoadGeometry(cleanStops)
        } ?: return null
        if (snapped.size < 2) return null

        mutex.withLock {
            if (cache.size >= MAX_CACHE_ENTRIES) {
                val eldest = cache.entries.firstOrNull()?.key
                if (eldest != null) cache.remove(eldest)
            }
            cache[cacheKey] = snapped
        }
        return snapped
    }

    private suspend fun fetchChunkedRailGeometry(stops: List<GeoPoint>): List<GeoPoint>? {
        val merged = mutableListOf<GeoPoint>()
        var anySnapped = false
        var startIdx = 0
        while (startIdx < stops.lastIndex) {
            val endIdx = minOf(startIdx + MAX_RAIL_WAYPOINTS_PER_REQUEST - 1, stops.lastIndex)
            val chunk = stops.subList(startIdx, endIdx + 1)
            val chunkGeometry = fetchSingleRailChunk(chunk)
            if (chunkGeometry != null) {
                anySnapped = true
                if (merged.isEmpty()) merged.addAll(chunkGeometry) else merged.addAll(chunkGeometry.drop(1))
            } else if (chunk.size > 2) {
                // One intermediate station coordinate may sit slightly off the OSM railway;
                // fall back to pair-by-pair rail snapping so the rest of the corridor stays on rails.
                for (i in 0 until chunk.lastIndex) {
                    val pair = listOf(chunk[i], chunk[i + 1])
                    val pairGeometry = fetchSingleRailChunk(pair)
                    if (pairGeometry != null) {
                        anySnapped = true
                        if (merged.isEmpty()) merged.addAll(pairGeometry) else merged.addAll(pairGeometry.drop(1))
                    } else {
                        if (merged.isEmpty()) merged.addAll(pair) else merged.add(chunk[i + 1])
                    }
                }
            } else {
                if (merged.isEmpty()) merged.addAll(chunk) else merged.addAll(chunk.drop(1))
            }
            startIdx = endIdx
        }
        return merged.takeIf { anySnapped && it.size >= 2 }
    }

    private suspend fun fetchSingleRailChunk(waypoints: List<GeoPoint>): List<GeoPoint>? {
        val lonLats = waypoints.joinToString("|") { pt ->
            String.format(Locale.US, "%.5f,%.5f", pt.lon, pt.lat)
        }
        val url = "$railBaseUrl?lonlats=$lonLats&profile=rail&alternativeidx=0&format=geojson"

        val block: suspend () -> List<GeoPoint>? = {
            runCatching {
                val response = httpClient.get(url)
                if (!response.status.isSuccess()) return@runCatching null
                parseBrouterGeoJsonCoordinates(response.bodyAsText())
            }.getOrNull()
        }
        return if (railRequestTimeoutMs > 0L) {
            withTimeoutOrNull(railRequestTimeoutMs) { block() }
        } else {
            block()
        }
    }

    private suspend fun fetchChunkedRoadGeometry(stops: List<GeoPoint>): List<GeoPoint>? {
        val merged = mutableListOf<GeoPoint>()
        var startIdx = 0
        while (startIdx < stops.lastIndex) {
            val endIdx = minOf(startIdx + MAX_WAYPOINTS_PER_REQUEST - 1, stops.lastIndex)
            val chunk = stops.subList(startIdx, endIdx + 1)
            val chunkGeometry = fetchSingleChunk(chunk) ?: return null
            if (merged.isEmpty()) {
                merged.addAll(chunkGeometry)
            } else {
                // Avoid duplicating the shared boundary point between consecutive chunks
                merged.addAll(chunkGeometry.drop(1))
            }
            startIdx = endIdx
        }
        return merged
    }

    private suspend fun fetchSingleChunk(waypoints: List<GeoPoint>): List<GeoPoint>? {
        val coordList = waypoints.joinToString(";") { pt ->
            String.format(Locale.US, "%.5f,%.5f", pt.lon, pt.lat)
        }
        val url = "$baseUrl/$coordList?overview=full&geometries=geojson&continue_straight=true"

        val block: suspend () -> List<GeoPoint>? = {
            runCatching {
                val response = httpClient.get(url)
                if (!response.status.isSuccess()) return@runCatching null
                parseOsrmGeoJsonCoordinates(response.bodyAsText())
            }.getOrNull()
        }
        return if (requestTimeoutMs > 0L) {
            withTimeoutOrNull(requestTimeoutMs) { block() }
        } else {
            block()
        }
    }

    companion object {
        const val DEFAULT_OSRM_BASE_URL = "https://router.project-osrm.org/route/v1/driving"
        const val DEFAULT_BROUTER_RAIL_BASE_URL = "https://brouter.de/brouter"
        private const val DEFAULT_TIMEOUT_MS = 2_800L
        private const val DEFAULT_RAIL_TIMEOUT_MS = 6_000L
        private const val MAX_WAYPOINTS_PER_REQUEST = 40
        private const val MAX_RAIL_WAYPOINTS_PER_REQUEST = 16
        private const val MAX_CACHE_ENTRIES = 100

        private fun deduplicateConsecutive(points: List<GeoPoint>): List<GeoPoint> {
            if (points.size <= 1) return points
            return buildList {
                var prev: GeoPoint? = null
                for (pt in points) {
                    if (prev == null ||
                        kotlin.math.abs(pt.lat - prev.lat) > 1e-5 ||
                        kotlin.math.abs(pt.lon - prev.lon) > 1e-5
                    ) {
                        add(pt)
                        prev = pt
                    }
                }
            }
        }

        private fun buildCacheKey(points: List<GeoPoint>): String =
            points.joinToString("|") { pt ->
                "${(pt.lat * 10_000.0).roundToLong()},${(pt.lon * 10_000.0).roundToLong()}"
            }

        internal fun parseOsrmGeoJsonCoordinates(rawJson: String): List<GeoPoint>? {
            val root = runCatching { Json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
            val routes = root["routes"]?.jsonArray ?: return null
            val firstRoute = routes.firstOrNull()?.jsonObject ?: return null
            val geometry = firstRoute["geometry"]?.jsonObject ?: return null
            val coords = geometry["coordinates"]?.jsonArray ?: return null

            val points = ArrayList<GeoPoint>(coords.size)
            for (el in coords) {
                val pair = el.jsonArray
                if (pair.size >= 2) {
                    val lon = pair[0].jsonPrimitive.doubleOrNull ?: continue
                    val lat = pair[1].jsonPrimitive.doubleOrNull ?: continue
                    if (MapGeoJsonBuilder.isValidCoordinate(lat, lon)) {
                        points.add(GeoPoint(lat = lat, lon = lon))
                    }
                }
            }
            return points.takeIf { it.size >= 2 }
        }

        internal fun parseBrouterGeoJsonCoordinates(rawJson: String): List<GeoPoint>? {
            val root = runCatching { Json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
            val features = root["features"]?.jsonArray ?: return null
            val firstFeature = features.firstOrNull()?.jsonObject ?: return null
            val geometry = firstFeature["geometry"]?.jsonObject ?: return null
            val coords = geometry["coordinates"]?.jsonArray ?: return null

            val points = ArrayList<GeoPoint>(coords.size)
            for (el in coords) {
                val tuple = el.jsonArray
                if (tuple.size >= 2) {
                    val lon = tuple[0].jsonPrimitive.doubleOrNull ?: continue
                    val lat = tuple[1].jsonPrimitive.doubleOrNull ?: continue
                    if (MapGeoJsonBuilder.isValidCoordinate(lat, lon)) {
                        points.add(GeoPoint(lat = lat, lon = lon))
                    }
                }
            }
            return points.takeIf { it.size >= 2 }
        }
    }
}
