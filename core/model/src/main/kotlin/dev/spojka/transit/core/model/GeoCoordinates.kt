package dev.spojka.transit.core.model

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Canonical pure-JVM geographic math and coordinate validation shared across all modules
 * (`:core:database`, `:core:routing`, `:data:realtime`, `:feature:map`, `:feature:search`).
 *
 * Strictly rejects non-finite numbers, out-of-range WGS84 values, and GTFS sentinel placeholders
 * such as Trenčín's `(-1.0, -1.0)` or `(0.0, 0.0)`.
 */
object GeoCoordinates {
    const val EARTH_RADIUS_METERS = 6_371_000.0
    const val METERS_PER_DEGREE_LAT = 111_320.0

    private val CARDINAL_LABELS_SK_CS = arrayOf("S", "SV", "V", "JV", "J", "JZ", "Z", "SZ")

    /**
     * Valid WGS84 coordinate check excluding `(0, 0)` and `(-1, -1)` sentinel placeholders.
     */
    fun isValid(lat: Double, lon: Double): Boolean =
        lat.isFinite() &&
            lon.isFinite() &&
            lat in -90.0..90.0 &&
            lon in -180.0..180.0 &&
            abs(lat) > 1.0 &&
            abs(lon) > 1.0

    /**
     * Valid positive northern/eastern hemisphere coordinate check (Central Europe fast path).
     */
    fun isValidPositive(lat: Double, lon: Double): Boolean =
        lat.isFinite() &&
            lon.isFinite() &&
            lat > 1.0 &&
            lon > 1.0 &&
            lat <= 90.0 &&
            lon <= 180.0

    fun metersPerDegreeLon(latDeg: Double): Double =
        METERS_PER_DEGREE_LAT * cos(Math.toRadians(latDeg)).coerceAtLeast(0.1)

    /**
     * Fast squared equirectangular distance in square meters for short-distance urban filtering
     * (`<= 5 km`, accurate to `< 0.5 m` in CZ/SK) with zero trigonometric calls inside loops.
     */
    fun fastDistanceMetersSq(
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
     * Exact great-circle distance in meters using the Haversine formula.
     */
    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        if (lat1 == lat2 && lon1 == lon2) return 0.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val sinHalfLat = sin(dLat * 0.5)
        val sinHalfLon = sin(dLon * 0.5)
        val a = sinHalfLat * sinHalfLat + cos(rLat1) * cos(rLat2) * (sinHalfLon * sinHalfLon)
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Initial forward compass azimuth in degrees `[0, 360)` from `(lat1, lon1)` toward `(lat2, lon2)`.
     */
    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        if (lat1 == lat2 && lon1 == lon2) return 0f
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)

        val y = sin(dLon) * cos(rLat2)
        val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLon)
        val theta = Math.toDegrees(atan2(y, x))
        return (((theta % 360.0) + 360.0) % 360.0).toFloat()
    }

    /**
     * Localized Czech/Slovak 8-wind cardinal compass direction (`S`, `SV`, `V`, `JV`, `J`, `JZ`, `Z`, `SZ`).
     */
    fun cardinalLabel(bearingDegrees: Float): String {
        val normalized = ((bearingDegrees % 360f) + 360f) % 360f
        val idx = ((normalized + 22.5f) / 45f).toInt() and 7
        return CARDINAL_LABELS_SK_CS[idx]
    }
}
