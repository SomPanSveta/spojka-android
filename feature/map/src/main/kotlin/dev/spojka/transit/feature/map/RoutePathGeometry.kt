package dev.spojka.transit.feature.map

import dev.spojka.transit.core.model.RouteType
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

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
 * - **Trains ([RouteType.RAIL]) and Trams ([RouteType.TRAM]):** BRouter `rail` profile routing
 *   along actual OSM railway & tram tracks (`railway=rail|light_rail|narrow_gauge|tram`), so trams
 *   follow tram rails through pedestrian zones (e.g. Brno's Náměstí Svobody) instead of car ring roads.
 * - **Buses & trolleybuses ([RouteType.BUS], [RouteType.TROLLEYBUS]):** OSRM `driving` road routing.
 *
 * Uses parallel chunking with recursive binary-split + detour-ratio guarding so a single stop
 * coordinate sitting on an opposite-direction twin track or car-restricted bus lane never pulls
 * the route into a bogus multi-kilometer loop. Results are cached in memory per `(mode, stops)`
 * and fail safely to `null` when offline.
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

    private data class SnapChunkResult(
        val points: List<GeoPoint>,
        val anySnapped: Boolean,
    )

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

        val useTrackRouting = routeType == RouteType.RAIL || routeType == RouteType.TRAM
        val modePrefix = when (routeType) {
            RouteType.RAIL -> "rail"
            RouteType.TRAM -> "tram"
            else -> "road"
        }
        val cacheKey = "$modePrefix|${buildCacheKey(cleanStops)}"
        mutex.withLock {
            cache[cacheKey]?.let { return it }
        }

        val snapped = if (useTrackRouting) {
            fetchChunkedGuarded(
                stops = cleanStops,
                maxWaypointsPerChunk = MAX_RAIL_WAYPOINTS_PER_REQUEST,
                fetcher = ::fetchSingleRailChunk,
            )
        } else {
            fetchChunkedGuarded(
                stops = cleanStops,
                maxWaypointsPerChunk = MAX_WAYPOINTS_PER_REQUEST,
                fetcher = ::fetchSingleChunk,
            )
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

    private suspend fun fetchChunkedGuarded(
        stops: List<GeoPoint>,
        maxWaypointsPerChunk: Int,
        fetcher: suspend (List<GeoPoint>) -> List<GeoPoint>?,
    ): List<GeoPoint>? {
        val chunks = buildList {
            var startIdx = 0
            while (startIdx < stops.lastIndex) {
                val endIdx = minOf(startIdx + maxWaypointsPerChunk - 1, stops.lastIndex)
                add(stops.subList(startIdx, endIdx + 1))
                startIdx = endIdx
            }
        }
        val chunkResults = coroutineScope {
            chunks.map { chunk ->
                async { snapSegmentRecursive(chunk, depth = 0, fetcher = fetcher) }
            }.awaitAll()
        }

        var anySnapped = false
        val merged = mutableListOf<GeoPoint>()
        for (res in chunkResults) {
            if (res.anySnapped) anySnapped = true
            if (merged.isEmpty()) {
                merged.addAll(res.points)
            } else {
                merged.addAll(res.points.drop(1))
            }
        }
        return merged.takeIf { anySnapped && it.size >= 2 }
    }

    private suspend fun snapSegmentRecursive(
        points: List<GeoPoint>,
        depth: Int,
        fetcher: suspend (List<GeoPoint>) -> List<GeoPoint>?,
    ): SnapChunkResult {
        val fetched = fetcher(points)
        if (fetched != null && fetched.size >= 2 && isReasonableDetour(points, fetched)) {
            return SnapChunkResult(points = fetched, anySnapped = true)
        }
        if (points.size <= 2 || depth >= MAX_SPLIT_DEPTH) {
            // Keep clean direct stop-to-stop segment for this single unroutable/detoured pair
            return SnapChunkResult(points = points, anySnapped = false)
        }
        val mid = points.size / 2
        val leftStops = points.subList(0, mid + 1)
        val rightStops = points.subList(mid, points.size)
        return coroutineScope {
            val leftDeferred = async { snapSegmentRecursive(leftStops, depth + 1, fetcher) }
            val rightDeferred = async { snapSegmentRecursive(rightStops, depth + 1, fetcher) }
            val left = leftDeferred.await()
            val right = rightDeferred.await()
            SnapChunkResult(
                points = left.points + right.points.drop(1),
                anySnapped = left.anySnapped || right.anySnapped,
            )
        }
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
        private const val MAX_WAYPOINTS_PER_REQUEST = 32
        private const val MAX_RAIL_WAYPOINTS_PER_REQUEST = 16
        private const val MAX_SPLIT_DEPTH = 4
        private const val MAX_CACHE_ENTRIES = 100
        private const val EARTH_RADIUS_METERS = 6_371_000.0

        internal fun isReasonableDetour(stops: List<GeoPoint>, routed: List<GeoPoint>): Boolean {
            val straightMeters = polylineLengthMeters(stops)
            val routedMeters = polylineLengthMeters(routed)
            if (straightMeters < 50.0) {
                return routedMeters <= 350.0
            }
            val isPair = stops.size <= 2
            val maxRatio = if (isPair) 2.10 else 1.65
            val maxExtraMeters = if (isPair) 500.0 else 600.0
            return routedMeters <= max(straightMeters * maxRatio, straightMeters + maxExtraMeters)
        }

        internal fun polylineLengthMeters(points: List<GeoPoint>): Double {
            if (points.size < 2) return 0.0
            var total = 0.0
            for (i in 0 until points.lastIndex) {
                total += haversineMeters(points[i], points[i + 1])
            }
            return total
        }

        private fun haversineMeters(a: GeoPoint, b: GeoPoint): Double {
            val lat1 = Math.toRadians(a.lat)
            val lat2 = Math.toRadians(b.lat)
            val dLat = Math.toRadians(b.lat - a.lat)
            val dLon = Math.toRadians(b.lon - a.lon)
            val sinLat = sin(dLat / 2.0)
            val sinLon = sin(dLon / 2.0)
            val h = sinLat * sinLat + cos(lat1) * cos(lat2) * sinLon * sinLon
            return 2.0 * EARTH_RADIUS_METERS * asin(sqrt(h.coerceIn(0.0, 1.0)))
        }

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
