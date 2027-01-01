package dev.spojka.transit.feature.map

import dev.spojka.transit.core.model.GeoCoordinates
import dev.spojka.transit.core.model.VehiclePosition
import kotlin.math.abs

data class AnimatedVehiclePosition(
    val vehicle: VehiclePosition,
    val lat: Double,
    val lon: Double,
    val bearing: Float?,
)

/**
 * Pure Kotlin 60 FPS motion interpolator that smoothly glides vehicles between consecutive
 * 6-second realtime polls in `(lat, lon, bearing)` space, including shortest-angle wrap-around
 * across 0°/360° (e.g. 355° -> 5° passes through 0°, not 180°).
 */
class VehicleMotionAnimator(
    private val transitionDurationMs: Long = DEFAULT_TRANSITION_DURATION_MS,
    private val maxSmoothJumpMeters: Double = MAX_SMOOTH_JUMP_METERS,
) {
    private data class VehicleTrack(
        val fromLat: Double,
        val fromLon: Double,
        val fromBearing: Float?,
        val toLat: Double,
        val toLon: Double,
        val toBearing: Float?,
        val startMs: Long,
        val durationMs: Long,
        val latestVehicle: VehiclePosition,
    ) {
        fun sampleAt(nowMs: Long): AnimatedVehiclePosition {
            val fraction = if (durationMs <= 0L) {
                1.0
            } else {
                ((nowMs - startMs).toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0)
            }
            val lat = fromLat + (toLat - fromLat) * fraction
            val lon = fromLon + (toLon - fromLon) * fraction
            val bearing = when {
                fromBearing != null && toBearing != null ->
                    interpolateAngleDegrees(fromBearing, toBearing, fraction.toFloat())
                toBearing != null -> normalizeAngleDegrees(toBearing)
                fromBearing != null -> normalizeAngleDegrees(fromBearing)
                else -> null
            }
            return AnimatedVehiclePosition(
                vehicle = latestVehicle,
                lat = lat,
                lon = lon,
                bearing = bearing,
            )
        }

        fun isAnimatingAt(nowMs: Long): Boolean {
            if (durationMs <= 0L || nowMs >= startMs + durationMs) return false
            val movedPosition = abs(toLat - fromLat) > EPSILON_DEG || abs(toLon - fromLon) > EPSILON_DEG
            val rotated = fromBearing != null && toBearing != null &&
                abs(shortestAngleDeltaDegrees(fromBearing, toBearing)) > EPSILON_ANGLE
            return movedPosition || rotated
        }
    }

    private val tracks = LinkedHashMap<String, VehicleTrack>()

    /**
     * Ingests a new snapshot of vehicles from a poll at [nowMs].
     * Existing vehicles smoothly transition from their currently interpolated position to the new
     * one, or snap directly to `(vehicle.lat, vehicle.lon)` when [snapImmediately] is `true`
     * (e.g. on initial map load, returning to the Map tab, or zoomed-out camera views).
     */
    fun submitPoll(
        vehicles: List<VehiclePosition>,
        nowMs: Long,
        snapImmediately: Boolean = false,
        durationOverrideMs: Long? = null,
    ) {
        val nextTracks = LinkedHashMap<String, VehicleTrack>(vehicles.size)
        for (vehicle in vehicles) {
            if (!MapGeoJsonBuilder.isValidCoordinate(vehicle.lat, vehicle.lon)) continue

            val previous = tracks[vehicle.vehicleId]
            if (previous == null || snapImmediately) {
                val inferredBearing = if (previous != null && vehicle.bearing == null) {
                    val prevPos = previous.sampleAt(nowMs)
                    val jumpDist = haversineMeters(prevPos.lat, prevPos.lon, vehicle.lat, vehicle.lon)
                    if (jumpDist >= 4.0) {
                        normalizeAngleDegrees(
                            GeoCoordinates.bearingDegrees(prevPos.lat, prevPos.lon, vehicle.lat, vehicle.lon)
                        )
                    } else {
                        prevPos.bearing
                    }
                } else {
                    null
                }
                val resolvedBearing = vehicle.bearing?.let { normalizeAngleDegrees(it) } ?: inferredBearing
                nextTracks[vehicle.vehicleId] = VehicleTrack(
                    fromLat = vehicle.lat,
                    fromLon = vehicle.lon,
                    fromBearing = resolvedBearing,
                    toLat = vehicle.lat,
                    toLon = vehicle.lon,
                    toBearing = resolvedBearing,
                    startMs = nowMs,
                    durationMs = 0L,
                    latestVehicle = vehicle,
                )
            } else {
                val current = previous.sampleAt(nowMs)
                val jumpDist = haversineMeters(current.lat, current.lon, vehicle.lat, vehicle.lon)
                if (jumpDist > maxSmoothJumpMeters) {
                    // Teleport guard: snap immediately instead of gliding across the entire city
                    nextTracks[vehicle.vehicleId] = VehicleTrack(
                        fromLat = vehicle.lat,
                        fromLon = vehicle.lon,
                        fromBearing = vehicle.bearing?.let { normalizeAngleDegrees(it) },
                        toLat = vehicle.lat,
                        toLon = vehicle.lon,
                        toBearing = vehicle.bearing?.let { normalizeAngleDegrees(it) },
                        startMs = nowMs,
                        durationMs = 0L,
                        latestVehicle = vehicle,
                    )
                } else {
                    val inferredBearing = if (vehicle.bearing == null && jumpDist >= 4.0) {
                        normalizeAngleDegrees(
                            GeoCoordinates.bearingDegrees(current.lat, current.lon, vehicle.lat, vehicle.lon)
                        )
                    } else {
                        null
                    }
                    nextTracks[vehicle.vehicleId] = VehicleTrack(
                        fromLat = current.lat,
                        fromLon = current.lon,
                        fromBearing = current.bearing ?: inferredBearing,
                        toLat = vehicle.lat,
                        toLon = vehicle.lon,
                        toBearing = vehicle.bearing?.let { normalizeAngleDegrees(it) }
                            ?: inferredBearing
                            ?: current.bearing,
                        startMs = nowMs,
                        durationMs = (durationOverrideMs ?: transitionDurationMs).coerceAtLeast(0L),
                        latestVehicle = vehicle,
                    )
                }
            }
        }
        tracks.clear()
        tracks.putAll(nextTracks)
    }

    /**
     * Samples every tracked vehicle's smoothly interpolated position at [nowMs].
     */
    fun sampleAt(nowMs: Long): List<AnimatedVehiclePosition> =
        tracks.values.map { it.sampleAt(nowMs) }

    /**
     * Returns true while at least one vehicle is mid-transition at [nowMs], allowing the
     * 60 FPS frame loop to pause cleanly when idle.
     */
    fun hasActiveTransitions(nowMs: Long): Boolean =
        tracks.values.any { it.isAnimatingAt(nowMs) }

    fun clear() {
        tracks.clear()
    }

    companion object {
        const val DEFAULT_TRANSITION_DURATION_MS = 750L
        const val MAX_SMOOTH_JUMP_METERS = 2_500.0
        private const val EARTH_RADIUS_METERS = 6_371_000.0
        private const val EPSILON_DEG = 1e-7
        private const val EPSILON_ANGLE = 0.05f

        fun normalizeAngleDegrees(angleDeg: Float): Float {
            val mod = angleDeg % 360f
            return if (mod < 0f) mod + 360f else mod
        }

        /**
         * Shortest signed angular delta in [-180, 180) from [fromDeg] to [toDeg].
         * Example: shortestAngleDeltaDegrees(355f, 5f) == +10f.
         */
        fun shortestAngleDeltaDegrees(fromDeg: Float, toDeg: Float): Float {
            val raw = (((toDeg - fromDeg) % 360f) + 540f) % 360f - 180f
            return if (raw == -180f) 180f else raw
        }

        /**
         * Interpolates between two compass bearings along the shortest arc in [0, 360).
         */
        fun interpolateAngleDegrees(fromDeg: Float, toDeg: Float, fraction: Float): Float {
            val t = fraction.coerceIn(0f, 1f)
            val delta = shortestAngleDeltaDegrees(fromDeg, toDeg)
            return normalizeAngleDegrees(fromDeg + delta * t)
        }

        internal fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
            GeoCoordinates.haversineMeters(lat1, lon1, lat2, lon2)
    }
}
