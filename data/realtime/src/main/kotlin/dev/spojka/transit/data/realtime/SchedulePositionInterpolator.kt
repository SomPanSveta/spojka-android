package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ShapePoint
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.StopTime
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource

data class TripInterpolationInput(
    val tripId: String,
    val regionId: String,
    val routeShortName: String,
    val routeId: String,
    val routeType: RouteType,
    val headsign: String?,
    val isLowFloor: Boolean?,
    val stopTimes: List<StopTime>,
    val stopsById: Map<String, Stop>,
    val shapePoints: List<ShapePoint> = emptyList(),
)

/**
 * Pure Kotlin math engine that interpolates estimated vehicle position (lat, lon, bearing,
 * nextStopId, nextStopName, progressFraction) along GTFS `shapes` + `stop_times` when live GPS
 * is unavailable (e.g. Trenčín MHD/TSK or offline fallback in Brno).
 *
 * Every emitted position is explicitly tagged with [VehiclePositionSource.SCHEDULE_ESTIMATED].
 */
object SchedulePositionInterpolator {

    fun interpolateTrip(
        input: TripInterpolationInput,
        currentTimeSec: Int,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): VehiclePosition? {
        val orderedStops = input.stopTimes.sortedBy { it.stopSequence }
        if (orderedStops.size < 2) return null

        val firstArr = minOf(orderedStops.first().arrivalSec, orderedStops.first().departureSec)
        val lastDep = maxOf(orderedStops.last().arrivalSec, orderedStops.last().departureSec)
        if (currentTimeSec < firstArr || currentTimeSec > lastDep) {
            return null
        }

        // 1. Check if vehicle is currently dwelling at a stop
        for (i in orderedStops.indices) {
            val st = orderedStops[i]
            if (currentTimeSec in st.arrivalSec..st.departureSec) {
                val stop = input.stopsById[st.stopId] ?: return null
                if (!isValidCoordinate(stop.lat, stop.lon)) return null
                val nextSt = orderedStops.getOrNull(i + 1)
                val nextStop = nextSt?.let { input.stopsById[it.stopId] }
                    ?.takeIf { isValidCoordinate(it.lat, it.lon) }
                val bearing = if (nextStop != null) {
                    GeoMath.bearingDegrees(stop.lat, stop.lon, nextStop.lat, nextStop.lon)
                } else {
                    val prevStop = orderedStops.getOrNull(i - 1)
                        ?.let { input.stopsById[it.stopId] }
                        ?.takeIf { isValidCoordinate(it.lat, it.lon) }
                    prevStop?.let { GeoMath.bearingDegrees(it.lat, it.lon, stop.lat, stop.lon) }
                }
                return VehiclePosition(
                    vehicleId = "est_${input.tripId}",
                    regionId = input.regionId,
                    routeShortName = input.routeShortName,
                    routeId = input.routeId,
                    routeType = input.routeType,
                    tripId = input.tripId,
                    headsign = input.headsign,
                    lat = stop.lat,
                    lon = stop.lon,
                    bearing = bearing,
                    delaySeconds = null,
                    isLowFloor = input.isLowFloor,
                    nextStopId = nextStop?.stopId ?: stop.stopId,
                    nextStopName = nextStop?.stopName ?: stop.stopName,
                    lastStopId = stop.stopId,
                    isAtStop = true,
                    progressFraction = 0.0,
                    source = VehiclePositionSource.SCHEDULE_ESTIMATED,
                    timestampEpochMs = nowEpochMs,
                )
            }
        }

        // 2. Locate the active inter-stop segment [prev, next]
        var segmentIndex = -1
        for (i in 0 until orderedStops.lastIndex) {
            val prev = orderedStops[i]
            val next = orderedStops[i + 1]
            if (currentTimeSec >= prev.departureSec && currentTimeSec <= next.arrivalSec) {
                segmentIndex = i
                break
            }
        }
        if (segmentIndex < 0) return null

        val prevSt = orderedStops[segmentIndex]
        val nextSt = orderedStops[segmentIndex + 1]
        val prevStop = input.stopsById[prevSt.stopId] ?: return null
        val nextStop = input.stopsById[nextSt.stopId] ?: return null
        if (!isValidCoordinate(prevStop.lat, prevStop.lon) || !isValidCoordinate(nextStop.lat, nextStop.lon)) {
            return null
        }

        val segmentDuration = (nextSt.arrivalSec - prevSt.departureSec).coerceAtLeast(1)
        val fraction = ((currentTimeSec - prevSt.departureSec).toDouble() / segmentDuration)
            .coerceIn(0.0, 1.0)

        val (lat, lon, bearing) = interpolateGeometry(
            prevSt = prevSt,
            nextSt = nextSt,
            prevStop = prevStop,
            nextStop = nextStop,
            shapePoints = input.shapePoints,
            fraction = fraction,
        )

        return VehiclePosition(
            vehicleId = "est_${input.tripId}",
            regionId = input.regionId,
            routeShortName = input.routeShortName,
            routeId = input.routeId,
            routeType = input.routeType,
            tripId = input.tripId,
            headsign = input.headsign,
            lat = lat,
            lon = lon,
            bearing = bearing,
            delaySeconds = null,
            isLowFloor = input.isLowFloor,
            nextStopId = nextStop.stopId,
            nextStopName = nextStop.stopName,
            lastStopId = prevStop.stopId,
            isAtStop = false,
            progressFraction = fraction,
            source = VehiclePositionSource.SCHEDULE_ESTIMATED,
            timestampEpochMs = nowEpochMs,
        )
    }

    private data class PointWithBearing(
        val lat: Double,
        val lon: Double,
        val bearing: Float,
    )

    private fun interpolateGeometry(
        prevSt: StopTime,
        nextSt: StopTime,
        prevStop: Stop,
        nextStop: Stop,
        shapePoints: List<ShapePoint>,
        fraction: Double,
    ): PointWithBearing {
        val orderedShape = if (shapePoints.size >= 2) {
            shapePoints.sortedBy { it.sequence }
        } else {
            emptyList()
        }

        if (orderedShape.size >= 2) {
            val prevDist = prevSt.shapeDistTraveled
            val nextDist = nextSt.shapeDistTraveled
            val shapeHasDistances = orderedShape.all { it.distTraveled != null }

            if (prevDist != null && nextDist != null && nextDist > prevDist && shapeHasDistances) {
                val targetDist = prevDist + fraction * (nextDist - prevDist)
                interpolateAlongShapeByDistance(orderedShape, targetDist)?.let { return it }
            }

            // Fallback: project prevStop and nextStop onto monotonic indices in orderedShape
            val startIdx = nearestShapeIndex(orderedShape, prevStop.lat, prevStop.lon, fromIndex = 0)
            val endIdx = nearestShapeIndex(orderedShape, nextStop.lat, nextStop.lon, fromIndex = startIdx)
            if (endIdx > startIdx) {
                val subPolyline = orderedShape.subList(startIdx, endIdx + 1)
                interpolateAlongPolylineByFraction(subPolyline, fraction)?.let { return it }
            }
        }

        // Straight-line interpolation fallback when shape is unavailable or degenerate
        val lat = prevStop.lat + fraction * (nextStop.lat - prevStop.lat)
        val lon = prevStop.lon + fraction * (nextStop.lon - prevStop.lon)
        val bearing = GeoMath.bearingDegrees(prevStop.lat, prevStop.lon, nextStop.lat, nextStop.lon)
        return PointWithBearing(lat, lon, bearing)
    }

    private fun interpolateAlongShapeByDistance(
        orderedShape: List<ShapePoint>,
        targetDist: Double,
    ): PointWithBearing? {
        for (i in 0 until orderedShape.lastIndex) {
            val a = orderedShape[i]
            val b = orderedShape[i + 1]
            val da = a.distTraveled ?: return null
            val db = b.distTraveled ?: return null
            if (targetDist in da..db) {
                val span = (db - da).coerceAtLeast(1e-9)
                val localT = ((targetDist - da) / span).coerceIn(0.0, 1.0)
                val lat = a.lat + localT * (b.lat - a.lat)
                val lon = a.lon + localT * (b.lon - a.lon)
                val bearing = GeoMath.bearingDegrees(a.lat, a.lon, b.lat, b.lon)
                return PointWithBearing(lat, lon, bearing)
            }
        }
        val last = orderedShape.last()
        val prev = orderedShape[orderedShape.lastIndex - 1]
        return PointWithBearing(
            lat = last.lat,
            lon = last.lon,
            bearing = GeoMath.bearingDegrees(prev.lat, prev.lon, last.lat, last.lon),
        )
    }

    private fun interpolateAlongPolylineByFraction(
        polyline: List<ShapePoint>,
        fraction: Double,
    ): PointWithBearing? {
        if (polyline.size < 2) return null

        val cumulative = DoubleArray(polyline.size)
        for (i in 1 until polyline.size) {
            val prev = polyline[i - 1]
            val curr = polyline[i]
            cumulative[i] = cumulative[i - 1] + GeoMath.haversineMeters(prev.lat, prev.lon, curr.lat, curr.lon)
        }
        val totalDist = cumulative.last()
        if (totalDist <= 0.0) return null

        val targetDist = fraction * totalDist
        for (i in 1 until polyline.size) {
            if (targetDist <= cumulative[i] || i == polyline.lastIndex) {
                val a = polyline[i - 1]
                val b = polyline[i]
                val segLen = (cumulative[i] - cumulative[i - 1]).coerceAtLeast(1e-9)
                val localT = ((targetDist - cumulative[i - 1]) / segLen).coerceIn(0.0, 1.0)
                val lat = a.lat + localT * (b.lat - a.lat)
                val lon = a.lon + localT * (b.lon - a.lon)
                val bearing = GeoMath.bearingDegrees(a.lat, a.lon, b.lat, b.lon)
                return PointWithBearing(lat, lon, bearing)
            }
        }
        return null
    }

    private fun nearestShapeIndex(
        orderedShape: List<ShapePoint>,
        lat: Double,
        lon: Double,
        fromIndex: Int,
    ): Int {
        var bestIdx = fromIndex
        var bestDist = Double.MAX_VALUE
        for (i in fromIndex until orderedShape.size) {
            val pt = orderedShape[i]
            val d = GeoMath.haversineMeters(lat, lon, pt.lat, pt.lon)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    /** Filters out sentinel placeholder coordinates such as (-1.0, -1.0) or (0.0, 0.0). */
    fun isValidCoordinate(lat: Double, lon: Double): Boolean =
        lat in -90.0..90.0 && lon in -180.0..180.0 && (lat > 1.0 || lat < -1.0) && (lon > 1.0 || lon < -1.0)
}
