package dev.spojka.transit.core.routing

import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-JVM geographic utilities with strict sentinel coordinate filtering
 * (e.g., Trenčín TSK stops with `(-1.0, -1.0)` or `(0.0, 0.0)`).
 */
object GeoUtils {
    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val METERS_PER_DEGREE_LAT = 111_320.0

    /**
     * Returns true iff `(lat, lon)` is a real geographic coordinate in Europe/northern-eastern
     * hemisphere and not a GTFS sentinel placeholder like `(-1.0, -1.0)` or `(0.0, 0.0)`.
     */
    fun isValidCoordinate(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() &&
            lat > 1.0 && lon > 1.0 &&
            lat <= 90.0 && lon <= 180.0

    /**
     * Computes great-circle distance in meters using the Haversine formula.
     */
    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        if (lat1 == lat2 && lon1 == lon2) return 0.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2.0).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2.0).pow(2)
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Meters per degree of longitude at [latDeg]. Precompute once per query/origin stop to avoid
     * repeated `cos()` calls inside hot proximity loops.
     */
    fun metersPerDegreeLon(latDeg: Double): Double =
        METERS_PER_DEGREE_LAT * cos(Math.toRadians(latDeg)).coerceAtLeast(0.1)

    /**
     * Fast equirectangular distance in meters for short urban walks (<= ~5 km, accurate to < 0.5 m
     * in Central Europe) with zero trigonometric calls when [metersPerDegLon] is precomputed.
     */
    fun fastShortDistanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
        metersPerDegLon: Double,
    ): Double {
        if (lat1 == lat2 && lon1 == lon2) return 0.0
        val dy = (lat2 - lat1) * METERS_PER_DEGREE_LAT
        val dx = (lon2 - lon1) * metersPerDegLon
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * Fast squared equirectangular distance in square meters for cheap radius pre-filtering.
     */
    fun fastShortDistanceMetersSq(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
        metersPerDegLon: Double,
    ): Double {
        val dy = (lat2 - lat1) * METERS_PER_DEGREE_LAT
        val dx = (lon2 - lon1) * metersPerDegLon
        return dx * dx + dy * dy
    }

    /**
     * Walking time in whole seconds for [distanceMeters] at [walkSpeedMps].
     * Applies a slight urban detour factor (1.2x straight-line Haversine) when [applyDetourFactor] is true.
     */
    fun walkDurationSec(
        distanceMeters: Double,
        walkSpeedMps: Double,
        applyDetourFactor: Boolean = false,
    ): Int {
        if (distanceMeters <= 0.0) return 0
        val speed = walkSpeedMps.coerceAtLeast(0.3)
        val effectiveMeters = if (applyDetourFactor) distanceMeters * 1.2 else distanceMeters
        return ceil(effectiveMeters / speed).toInt().coerceAtLeast(0)
    }

    /**
     * Lightweight 2D grid spatial index enabling O(1)-amortized proximity lookups for 10,000+ stops.
     */
    class SpatialGrid(
        private val cellSizeMeters: Double,
        private val referenceLatDeg: Double = 49.0,
    ) {
        private val latStepDeg = (cellSizeMeters / METERS_PER_DEGREE_LAT).coerceAtLeast(1e-5)
        private val lonStepDeg = (
            cellSizeMeters / (METERS_PER_DEGREE_LAT * cos(Math.toRadians(referenceLatDeg)).coerceAtLeast(0.1))
            ).coerceAtLeast(1e-5)

        private val buckets = HashMap<Long, MutableList<Int>>()

        fun insert(index: Int, lat: Double, lon: Double) {
            if (!isValidCoordinate(lat, lon)) return
            val key = cellKey(latCell(lat), lonCell(lon))
            buckets.getOrPut(key) { ArrayList(8) }.add(index)
        }

        fun forEachNearbyCandidate(
            lat: Double,
            lon: Double,
            radiusMeters: Double,
            action: (Int) -> Unit,
        ) {
            if (!isValidCoordinate(lat, lon)) return
            val cellSpan = ceil(radiusMeters / cellSizeMeters).toInt().coerceAtLeast(1)
            val baseLat = latCell(lat)
            val baseLon = lonCell(lon)
            for (dLat in -cellSpan..cellSpan) {
                for (dLon in -cellSpan..cellSpan) {
                    val list = buckets[cellKey(baseLat + dLat, baseLon + dLon)] ?: continue
                    for (i in 0 until list.size) {
                        action(list[i])
                    }
                }
            }
        }

        private fun latCell(lat: Double): Int = floor(lat / latStepDeg).toInt()

        private fun lonCell(lon: Double): Int = floor(lon / lonStepDeg).toInt()

        private fun cellKey(cx: Int, cy: Int): Long =
            (cx.toLong() shl 32) xor (cy.toLong() and 0xFFFF_FFFFL)
    }
}
