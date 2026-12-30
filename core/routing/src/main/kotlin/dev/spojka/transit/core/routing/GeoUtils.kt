package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.GeoCoordinates
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Pure-JVM geographic utilities with strict sentinel coordinate filtering
 * (e.g., Trenčín TSK stops with `(-1.0, -1.0)` or `(0.0, 0.0)`), backed by [GeoCoordinates]
 * and a zero-boxing primitive [SpatialGrid] for 10,000+ GTFS stops.
 */
object GeoUtils {
    private const val METERS_PER_DEGREE_LAT = GeoCoordinates.METERS_PER_DEGREE_LAT

    fun isValidCoordinate(lat: Double, lon: Double): Boolean =
        GeoCoordinates.isValidPositive(lat, lon)

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        GeoCoordinates.haversineMeters(lat1, lon1, lat2, lon2)

    fun metersPerDegreeLon(latDeg: Double): Double =
        GeoCoordinates.metersPerDegreeLon(latDeg)

    fun fastShortDistanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
        metersPerDegLon: Double,
    ): Double {
        if (lat1 == lat2 && lon1 == lon2) return 0.0
        return sqrt(GeoCoordinates.fastDistanceMetersSq(lat1, lon1, lat2, lon2, metersPerDegLon))
    }

    fun fastShortDistanceMetersSq(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
        metersPerDegLon: Double,
    ): Double = GeoCoordinates.fastDistanceMetersSq(lat1, lon1, lat2, lon2, metersPerDegLon)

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
     * Compact growable primitive `IntArray` bucket eliminating 10,000+ boxed `Integer` objects
     * during [RaptorGraph] spatial indexing.
     */
    @PublishedApi
    internal class IntBucket(initialCapacity: Int = 8) {
        var elements = IntArray(initialCapacity)
            private set
        var size: Int = 0
            private set

        fun add(value: Int) {
            if (size == elements.size) {
                elements = elements.copyOf(elements.size * 2)
            }
            elements[size++] = value
        }
    }

    /**
     * Lightweight 2D grid spatial index enabling O(1)-amortized proximity lookups for 10,000+ stops
     * with zero `Integer` boxing.
     */
    class SpatialGrid(
        @PublishedApi internal val cellSizeMeters: Double,
        private val referenceLatDeg: Double = 49.0,
    ) {
        private val latStepDeg = (cellSizeMeters / METERS_PER_DEGREE_LAT).coerceAtLeast(1e-5)
        private val lonStepDeg = (
            cellSizeMeters / (METERS_PER_DEGREE_LAT * cos(Math.toRadians(referenceLatDeg)).coerceAtLeast(0.1))
            ).coerceAtLeast(1e-5)

        private val buckets = HashMap<Long, IntBucket>()

        fun insert(index: Int, lat: Double, lon: Double) {
            if (!isValidCoordinate(lat, lon)) return
            val key = cellKey(latCell(lat), lonCell(lon))
            buckets.getOrPut(key) { IntBucket(8) }.add(index)
        }

        inline fun forEachNearbyCandidate(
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
                    val bucket = resolveBucket(baseLat + dLat, baseLon + dLon) ?: continue
                    val arr = bucket.elements
                    val n = bucket.size
                    for (i in 0 until n) {
                        action(arr[i])
                    }
                }
            }
        }

        @PublishedApi
        internal fun resolveBucket(cx: Int, cy: Int): IntBucket? = buckets[cellKey(cx, cy)]

        @PublishedApi
        internal fun latCell(lat: Double): Int = floor(lat / latStepDeg).toInt()

        @PublishedApi
        internal fun lonCell(lon: Double): Int = floor(lon / lonStepDeg).toInt()

        private fun cellKey(cx: Int, cy: Int): Long =
            (cx.toLong() shl 32) xor (cy.toLong() and 0xFFFF_FFFFL)
    }
}
