package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Compact trip metadata stored once per active trip inside a [RaptorPattern].
 */
data class RaptorTripMeta(
    val tripId: String,
    val headsign: String,
    val shapeId: String?,
    val wheelchairAccessible: Boolean,
    val bikesAllowed: Boolean,
    val bikesAllowedCode: Int = if (bikesAllowed) 1 else 0,
)

/**
 * A RAPTOR "route pattern": a group of trips on the same [Route] visiting the exact same
 * ordered sequence of [stopIndices].
 *
 * Arrival and departure times are stored in flat primitive [IntArray]s indexed by
 * `tripIdx * stopCount + stopPos` for cache-friendly, zero-allocation scanning.
 */
class RaptorPattern(
    val route: Route,
    val stopIndices: IntArray,
    val trips: Array<RaptorTripMeta>,
    val arrivals: IntArray,
    val departures: IntArray,
    val pickupDropFlags: ByteArray,
    val isFifo: Boolean,
) {
    val stopCount: Int get() = stopIndices.size
    val tripCount: Int get() = trips.size

    fun arrivalSec(tripIdx: Int, stopPos: Int): Int = arrivals[tripIdx * stopCount + stopPos]
    fun departureSec(tripIdx: Int, stopPos: Int): Int = departures[tripIdx * stopCount + stopPos]

    fun isPickupAllowed(tripIdx: Int, stopPos: Int): Boolean =
        (pickupDropFlags[tripIdx * stopCount + stopPos].toInt() and FLAG_NO_PICKUP) == 0

    fun isDropOffAllowed(tripIdx: Int, stopPos: Int): Boolean =
        (pickupDropFlags[tripIdx * stopCount + stopPos].toInt() and FLAG_NO_DROPOFF) == 0

    fun isTripAllowed(
        tripIdx: Int,
        wheelchairOnly: Boolean,
        bikesOnly: Boolean = false,
        requireExplicitBikeAllowed: Boolean = false,
    ): Boolean {
        val trip = trips[tripIdx]
        if (wheelchairOnly && !trip.wheelchairAccessible) return false
        if (bikesOnly) {
            if (trip.bikesAllowedCode == 2) return false
            if (requireExplicitBikeAllowed && !trip.bikesAllowed && trip.bikesAllowedCode != 1) return false
        }
        return true
    }

    /**
     * Finds the earliest trip index `t` in this pattern departing at [stopPos] at or after
     * [earliestBoardSec] that allows pickup and satisfies [wheelchairOnly] and [bikesOnly].
     *
     * Uses O(log T) binary search when [isFifo] is true, falling back to an exact scan on
     * overtaking patterns.
     */
    fun findEarliestCatchableTrip(
        stopPos: Int,
        earliestBoardSec: Int,
        wheelchairOnly: Boolean,
        maxTripExclusive: Int = tripCount,
        bikesOnly: Boolean = false,
        requireExplicitBikeAllowed: Boolean = false,
    ): Int {
        val upper = maxTripExclusive.coerceAtMost(tripCount)
        if (upper <= 0 || stopPos >= stopCount - 1) return -1

        if (isFifo) {
            var lo = 0
            var hi = upper - 1
            var firstCandidate = upper
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (departureSec(mid, stopPos) >= earliestBoardSec) {
                    firstCandidate = mid
                    hi = mid - 1
                } else {
                    lo = mid + 1
                }
            }
            var t = firstCandidate
            while (t < upper) {
                if (isPickupAllowed(t, stopPos) &&
                    isTripAllowed(t, wheelchairOnly, bikesOnly, requireExplicitBikeAllowed)
                ) {
                    return t
                }
                t++
            }
            return -1
        }

        // Exact scan for non-FIFO (overtaking) patterns: pick minimum departure >= earliestBoardSec.
        var bestTrip = -1
        var bestDep = Int.MAX_VALUE
        for (t in 0 until upper) {
            if (!isTripAllowed(t, wheelchairOnly, bikesOnly, requireExplicitBikeAllowed)) continue
            if (!isPickupAllowed(t, stopPos)) continue
            val dep = departureSec(t, stopPos)
            if (dep >= earliestBoardSec && dep < bestDep) {
                bestDep = dep
                bestTrip = t
            }
        }
        return bestTrip
    }

    /**
     * Reverse-RAPTOR counterpart: finds the latest trip index `t` arriving at [stopPos] at or
     * before [latestAlightSec] that allows drop-off and satisfies [wheelchairOnly] and [bikesOnly].
     */
    fun findLatestCatchableTrip(
        stopPos: Int,
        latestAlightSec: Int,
        wheelchairOnly: Boolean,
        minTripExclusive: Int = -1,
        bikesOnly: Boolean = false,
        requireExplicitBikeAllowed: Boolean = false,
    ): Int {
        if (tripCount <= 0 || stopPos <= 0) return -1
        val lower = (minTripExclusive + 1).coerceAtLeast(0)
        if (lower >= tripCount) return -1

        if (isFifo) {
            var lo = lower
            var hi = tripCount - 1
            var lastCandidate = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (arrivalSec(mid, stopPos) <= latestAlightSec) {
                    lastCandidate = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            var t = lastCandidate
            while (t >= lower) {
                if (isDropOffAllowed(t, stopPos) &&
                    isTripAllowed(t, wheelchairOnly, bikesOnly, requireExplicitBikeAllowed)
                ) {
                    return t
                }
                t--
            }
            return -1
        }

        // Exact scan for non-FIFO patterns: pick trip with latest arrival <= latestAlightSec.
        var bestTrip = -1
        var bestArr = Int.MIN_VALUE
        for (t in lower until tripCount) {
            if (!isTripAllowed(t, wheelchairOnly, bikesOnly, requireExplicitBikeAllowed)) continue
            if (!isDropOffAllowed(t, stopPos)) continue
            val arr = arrivalSec(t, stopPos)
            if (arr <= latestAlightSec && arr > bestArr) {
                bestArr = arr
                bestTrip = t
            }
        }
        return bestTrip
    }

    companion object {
        const val FLAG_NO_PICKUP: Int = 1
        const val FLAG_NO_DROPOFF: Int = 2
    }
}

/**
 * Compressed Sparse Row (CSR) adjacency list for directed footpaths between stops.
 */
class FootpathAdjacency(
    val offsets: IntArray,
    val neighborStops: IntArray,
    val distanceMeters: IntArray,
    /** Explicit GTFS `min_transfer_time` in seconds, or `-1` when not explicitly set. */
    val explicitMinTransferSec: IntArray,
    val flags: ByteArray,
) {
    fun isSameStation(edgeIdx: Int): Boolean = (flags[edgeIdx].toInt() and FLAG_SAME_STATION) != 0
    fun isExplicitTransfer(edgeIdx: Int): Boolean = (flags[edgeIdx].toInt() and FLAG_EXPLICIT_TRANSFER) != 0

    companion object {
        const val FLAG_SAME_STATION: Int = 1
        const val FLAG_EXPLICIT_TRANSFER: Int = 2
    }
}

/**
 * Immutable, compact in-memory RAPTOR timetable graph for a single `(regionId, serviceDate)`.
 */
class RaptorGraph(
    val regionId: String,
    val serviceDate: LocalDate,
    val timezone: String,
    val maxIndexedWalkMeters: Int,
    val stops: Array<Stop>,
    val stopIdToIndex: Map<String, Int>,
    val parentToChildIndices: Map<String, IntArray>,
    val spatialGrid: GeoUtils.SpatialGrid,
    val patterns: Array<RaptorPattern>,
    val stopToPatternOffsets: IntArray,
    val stopToPatternIds: IntArray,
    val stopToPatternPos: IntArray,
    val sameStopExplicitMinSec: IntArray,
    val forwardFootpaths: FootpathAdjacency,
    val reverseFootpaths: FootpathAdjacency,
) {
    val stopCount: Int get() = stops.size
    val patternCount: Int get() = patterns.size

    /**
     * True when at least one active trip in the graph explicitly advertises `bikes_allowed = 1`.
     * When false (e.g. feeds lacking `bikes_allowed` data or containing only 0s), `bikesOnly`
     * still excludes explicit `bikes_allowed = 2` trips without wiping out all connections.
     */
    val hasExplicitBikeAllowedTrips: Boolean = patterns.any { pattern ->
        pattern.trips.any { it.bikesAllowed || it.bikesAllowedCode == 1 }
    }

    fun findNearbyStops(lat: Double, lon: Double, radiusMeters: Double): List<Pair<Int, Double>> {
        if (!GeoUtils.isValidCoordinate(lat, lon) || radiusMeters <= 0.0) return emptyList()
        val result = ArrayList<Pair<Int, Double>>(32)
        val metersPerDegLon = GeoUtils.metersPerDegreeLon(lat)
        val radiusSq = radiusMeters * radiusMeters
        val prefilterRadiusSq = (radiusMeters * 1.03) * (radiusMeters * 1.03)
        spatialGrid.forEachNearbyCandidate(lat, lon, radiusMeters) { idx ->
            val stop = stops[idx]
            val approxSq = GeoUtils.fastShortDistanceMetersSq(lat, lon, stop.lat, stop.lon, metersPerDegLon)
            if (approxSq <= prefilterRadiusSq) {
                val dist = if (radiusMeters <= 2500.0) {
                    kotlin.math.sqrt(approxSq)
                } else {
                    GeoUtils.haversineMeters(lat, lon, stop.lat, stop.lon)
                }
                if (dist <= radiusMeters) {
                    result.add(idx to dist)
                }
            }
        }
        result.sortBy { it.second }
        return result
    }
}

/**
 * Builds a compact [RaptorGraph] from [RaptorTimetableData] or via [StreamingBuilder]
 * without intermediate `StopTime` object allocation.
 */
object RaptorGraphBuilder {
    private const val MAX_PROXIMITY_NEIGHBORS_PER_STOP = 16
    private const val MAX_SIBLING_GROUP_PAIRWISE = 48

    private class IntArrayPatternKey(
        val routeId: String,
        val stopIndices: IntArray,
    ) {
        private val cachedHash: Int = 31 * routeId.hashCode() + stopIndices.contentHashCode()

        override fun hashCode(): Int = cachedHash

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is IntArrayPatternKey) return false
            return cachedHash == other.cachedHash &&
                routeId == other.routeId &&
                stopIndices.contentEquals(other.stopIndices)
        }
    }

    private class PendingTrip(
        val meta: RaptorTripMeta,
        val arrivals: IntArray,
        val departures: IntArray,
        val flags: ByteArray,
    )

    private class EdgeDraft(
        val toStop: Int,
        var distanceMeters: Int,
        var explicitMinSec: Int,
        var flags: Int,
    )

    /**
     * Zero-`StopTime`-allocation streaming builder. Callers resolve stop indices via
     * [resolveStopIndex], push each trip's primitive arrays via [addTrip], and finalize with [build].
     */
    class StreamingBuilder(
        private val regionId: String,
        private val serviceDate: LocalDate,
        private val timezone: String,
        stopsList: List<Stop>,
        routesList: List<Route>,
        private val transfers: List<dev.spojka.transit.core.model.Transfer>,
        private val maxIndexedWalkMeters: Int = 600,
    ) {
        private val stops: Array<Stop> = stopsList.toTypedArray()
        private val stopCount: Int = stops.size
        private val stopIdToIndex: HashMap<String, Int> = HashMap<String, Int>(stopCount * 2).apply {
            for (i in 0 until stopCount) {
                put(stops[i].stopId, i)
            }
        }
        private val routesById: HashMap<String, Route> = HashMap<String, Route>(routesList.size * 2).apply {
            for (route in routesList) {
                put(route.routeId, route)
            }
        }
        private val patternBuckets = LinkedHashMap<IntArrayPatternKey, MutableList<PendingTrip>>(4096)

        fun resolveStopIndex(stopId: String): Int = stopIdToIndex[stopId] ?: -1

        /**
         * Appends a single active trip using caller-owned reusable scratch arrays.
         * Slices `[0, count)` are copied into compact per-trip arrays with [timeOffsetSec] applied.
         */
        fun addTrip(
            tripId: String,
            routeId: String,
            headsign: String?,
            shapeId: String?,
            wheelchairAccessible: Boolean,
            bikesAllowed: Boolean,
            stopIndices: IntArray,
            arrivals: IntArray,
            departures: IntArray,
            flags: ByteArray,
            count: Int,
            timeOffsetSec: Int = 0,
            bikesAllowedCode: Int = if (bikesAllowed) 1 else 0,
        ) {
            if (count < 2) return
            val route = routesById[routeId]
            val finalStops = stopIndices.copyOf(count)
            val finalArrs = IntArray(count)
            val finalDeps = IntArray(count)
            if (timeOffsetSec == 0) {
                for (i in 0 until count) {
                    val a = arrivals[i]
                    val d = departures[i]
                    finalArrs[i] = a
                    finalDeps[i] = if (d >= a) d else a
                }
            } else {
                for (i in 0 until count) {
                    val a = arrivals[i] + timeOffsetSec
                    val d = departures[i] + timeOffsetSec
                    finalArrs[i] = a
                    finalDeps[i] = if (d >= a) d else a
                }
            }
            val finalFlags = flags.copyOf(count)

            val resolvedHeadsign = headsign?.takeIf { it.isNotBlank() }
                ?: route?.longName?.takeIf { it.isNotBlank() }
                ?: stops[finalStops[count - 1]].stopName

            val meta = RaptorTripMeta(
                tripId = tripId,
                headsign = resolvedHeadsign,
                shapeId = shapeId,
                wheelchairAccessible = wheelchairAccessible,
                bikesAllowed = bikesAllowed || bikesAllowedCode == 1,
                bikesAllowedCode = bikesAllowedCode,
            )

            val key = IntArrayPatternKey(route?.routeId ?: routeId, finalStops)
            patternBuckets.getOrPut(key) { ArrayList(8) }.add(
                PendingTrip(meta, finalArrs, finalDeps, finalFlags)
            )
        }

        fun build(): RaptorGraph {
            val parentMapBuilder = HashMap<String, MutableList<Int>>()
            val spatialGrid = GeoUtils.SpatialGrid(
                cellSizeMeters = maxIndexedWalkMeters.coerceAtLeast(250).toDouble(),
            )
            for (i in 0 until stopCount) {
                val stop = stops[i]
                val parent = stop.parentStation
                if (!parent.isNullOrBlank()) {
                    parentMapBuilder.getOrPut(parent) { ArrayList(4) }.add(i)
                }
                if (GeoUtils.isValidCoordinate(stop.lat, stop.lon)) {
                    spatialGrid.insert(i, stop.lat, stop.lon)
                }
            }
            val parentToChildIndices = HashMap<String, IntArray>(parentMapBuilder.size * 2)
            for ((parentId, children) in parentMapBuilder) {
                parentToChildIndices[parentId] = children.toIntArray()
            }

            // Materialize compact primitive RaptorPattern array.
            val patterns = ArrayList<RaptorPattern>(patternBuckets.size)
            for ((key, pendingTrips) in patternBuckets) {
                val route = routesById[key.routeId] ?: Route(
                    routeId = key.routeId,
                    shortName = key.routeId,
                    routeType = RouteType.BUS,
                )
                pendingTrips.sortWith(
                    compareBy<PendingTrip> { it.departures[0] }
                        .thenBy { it.arrivals[it.arrivals.lastIndex] }
                        .thenBy { it.meta.tripId }
                )

                val stopSeq = key.stopIndices
                val seqLen = stopSeq.size
                val tripCount = pendingTrips.size
                val metas = Array(tripCount) { pendingTrips[it].meta }
                val flatArr = IntArray(tripCount * seqLen)
                val flatDep = IntArray(tripCount * seqLen)
                val flatFlags = ByteArray(tripCount * seqLen)

                for (t in 0 until tripCount) {
                    val pt = pendingTrips[t]
                    val base = t * seqLen
                    System.arraycopy(pt.arrivals, 0, flatArr, base, seqLen)
                    System.arraycopy(pt.departures, 0, flatDep, base, seqLen)
                    System.arraycopy(pt.flags, 0, flatFlags, base, seqLen)
                }

                var fifo = true
                outer@ for (pos in 0 until seqLen) {
                    for (t in 1 until tripCount) {
                        if (flatDep[t * seqLen + pos] < flatDep[(t - 1) * seqLen + pos] ||
                            flatArr[t * seqLen + pos] < flatArr[(t - 1) * seqLen + pos]
                        ) {
                            fifo = false
                            break@outer
                        }
                    }
                }

                patterns.add(
                    RaptorPattern(
                        route = route,
                        stopIndices = stopSeq,
                        trips = metas,
                        arrivals = flatArr,
                        departures = flatDep,
                        pickupDropFlags = flatFlags,
                        isFifo = fifo,
                    )
                )
            }

            // Build CSR stop -> (patternIdx, stopPos).
            val patternCount = patterns.size
            val stopPatternCounts = IntArray(stopCount)
            var totalStopPatternEntries = 0
            for (p in 0 until patternCount) {
                val seq = patterns[p].stopIndices
                for (pos in seq.indices) {
                    stopPatternCounts[seq[pos]]++
                    totalStopPatternEntries++
                }
            }
            val stopToPatternOffsets = IntArray(stopCount + 1)
            for (s in 0 until stopCount) {
                stopToPatternOffsets[s + 1] = stopToPatternOffsets[s] + stopPatternCounts[s]
            }
            val stopToPatternIds = IntArray(totalStopPatternEntries)
            val stopToPatternPos = IntArray(totalStopPatternEntries)
            val cursor = stopToPatternOffsets.copyOf(stopCount)
            for (p in 0 until patternCount) {
                val seq = patterns[p].stopIndices
                for (pos in seq.indices) {
                    val s = seq[pos]
                    val idx = cursor[s]++
                    stopToPatternIds[idx] = p
                    stopToPatternPos[idx] = pos
                }
            }

            // Build footpaths (explicit GTFS transfers + parent-station siblings + proximity walks).
            val sameStopExplicitMinSec = IntArray(stopCount) { -1 }
            val forbiddenPairs = HashSet<Long>()
            val outgoingMaps = Array<HashMap<Int, EdgeDraft>?>(stopCount) { null }

            fun addOrMergeEdge(
                from: Int,
                to: Int,
                distMeters: Int,
                explicitMinSec: Int,
                flagBits: Int,
            ) {
                if (from == to) return
                val map = outgoingMaps[from] ?: HashMap<Int, EdgeDraft>(8).also { outgoingMaps[from] = it }
                val existing = map[to]
                if (existing == null) {
                    map[to] = EdgeDraft(to, distMeters, explicitMinSec, flagBits)
                } else {
                    if (distMeters > 0 && (existing.distanceMeters == 0 || distMeters < existing.distanceMeters)) {
                        existing.distanceMeters = distMeters
                    }
                    if (explicitMinSec >= 0) {
                        existing.explicitMinSec = if (existing.explicitMinSec < 0) {
                            explicitMinSec
                        } else {
                            maxOf(existing.explicitMinSec, explicitMinSec)
                        }
                    }
                    existing.flags = existing.flags or flagBits
                }
            }

            // 1. Explicit GTFS transfers.
            for (tr in transfers) {
                val fromIdx = stopIdToIndex[tr.fromStopId] ?: continue
                val toIdx = stopIdToIndex[tr.toStopId] ?: continue
                if (tr.transferType == 3) {
                    forbiddenPairs.add(pairKey(fromIdx, toIdx))
                    continue
                }
                val minSec = tr.minTransferTimeSec ?: if (tr.transferType == 1) 0 else -1
                if (fromIdx == toIdx) {
                    if (minSec >= 0) {
                        sameStopExplicitMinSec[fromIdx] = maxOf(sameStopExplicitMinSec[fromIdx], minSec)
                    }
                    continue
                }
                val fromStop = stops[fromIdx]
                val toStop = stops[toIdx]
                val dist = if (
                    GeoUtils.isValidCoordinate(fromStop.lat, fromStop.lon) &&
                    GeoUtils.isValidCoordinate(toStop.lat, toStop.lon)
                ) {
                    GeoUtils.haversineMeters(fromStop.lat, fromStop.lon, toStop.lat, toStop.lon).roundToInt()
                } else {
                    0
                }
                val sameStation = !fromStop.parentStation.isNullOrBlank() &&
                    fromStop.parentStation == toStop.parentStation
                val flags = FootpathAdjacency.FLAG_EXPLICIT_TRANSFER or
                    if (sameStation) FootpathAdjacency.FLAG_SAME_STATION else 0
                addOrMergeEdge(fromIdx, toIdx, dist, minSec, flags)
            }

            // 2. Parent-station sibling platform transfers (0–60s same-station transfers).
            for ((parentId, children) in parentToChildIndices) {
                if (children.size > MAX_SIBLING_GROUP_PAIRWISE) continue
                for (i in children.indices) {
                    val a = children[i]
                    val stopA = stops[a]
                    val validA = GeoUtils.isValidCoordinate(stopA.lat, stopA.lon)
                    val mLonA = if (validA) GeoUtils.metersPerDegreeLon(stopA.lat) else 0.0
                    for (j in children.indices) {
                        if (i == j) continue
                        val b = children[j]
                        if (forbiddenPairs.isNotEmpty() && pairKey(a, b) in forbiddenPairs) continue
                        val stopB = stops[b]
                        val dist = if (validA && GeoUtils.isValidCoordinate(stopB.lat, stopB.lon)) {
                            GeoUtils.fastShortDistanceMeters(stopA.lat, stopA.lon, stopB.lat, stopB.lon, mLonA).roundToInt()
                        } else {
                            0
                        }
                        addOrMergeEdge(a, b, dist, -1, FootpathAdjacency.FLAG_SAME_STATION)
                    }
                }
                // Also link parent station stop itself if present.
                val parentIdx = stopIdToIndex[parentId]
                if (parentIdx != null) {
                    val parentStop = stops[parentIdx]
                    val validP = GeoUtils.isValidCoordinate(parentStop.lat, parentStop.lon)
                    val mLonP = if (validP) GeoUtils.metersPerDegreeLon(parentStop.lat) else 0.0
                    for (child in children) {
                        if (child == parentIdx) continue
                        val childStop = stops[child]
                        val dist = if (validP && GeoUtils.isValidCoordinate(childStop.lat, childStop.lon)) {
                            GeoUtils.fastShortDistanceMeters(parentStop.lat, parentStop.lon, childStop.lat, childStop.lon, mLonP).roundToInt()
                        } else {
                            0
                        }
                        if (forbiddenPairs.isEmpty() || pairKey(parentIdx, child) !in forbiddenPairs) {
                            addOrMergeEdge(parentIdx, child, dist, -1, FootpathAdjacency.FLAG_SAME_STATION)
                        }
                        if (forbiddenPairs.isEmpty() || pairKey(child, parentIdx) !in forbiddenPairs) {
                            addOrMergeEdge(child, parentIdx, dist, -1, FootpathAdjacency.FLAG_SAME_STATION)
                        }
                    }
                }
            }

            // 3. Spatial-grid proximity footpaths up to maxIndexedWalkMeters using fast
            //    equirectangular distance (< 0.5m error within 1 km, zero per-pair trig calls).
            if (maxIndexedWalkMeters > 0) {
                val radius = maxIndexedWalkMeters.toDouble()
                val radiusSq = radius * radius
                val hasForbidden = forbiddenPairs.isNotEmpty()
                val candIdx = IntArray(64)
                val candDist = IntArray(64)
                var candBufIdx = candIdx
                var candBufDist = candDist

                for (u in 0 until stopCount) {
                    val stopU = stops[u]
                    if (!GeoUtils.isValidCoordinate(stopU.lat, stopU.lon)) continue
                    val mLon = GeoUtils.metersPerDegreeLon(stopU.lat)
                    var candCount = 0

                    spatialGrid.forEachNearbyCandidate(stopU.lat, stopU.lon, radius) { v ->
                        if (v != u && (!hasForbidden || pairKey(u, v) !in forbiddenPairs)) {
                            val stopV = stops[v]
                            val dSq = GeoUtils.fastShortDistanceMetersSq(stopU.lat, stopU.lon, stopV.lat, stopV.lon, mLon)
                            if (dSq <= radiusSq) {
                                if (candCount == candBufIdx.size) {
                                    val newCap = candBufIdx.size * 2
                                    candBufIdx = candBufIdx.copyOf(newCap)
                                    candBufDist = candBufDist.copyOf(newCap)
                                }
                                candBufIdx[candCount] = v
                                candBufDist[candCount] = kotlin.math.sqrt(dSq).roundToInt()
                                candCount++
                            }
                        }
                    }

                    if (candCount > MAX_PROXIMITY_NEIGHBORS_PER_STOP) {
                        // Partial selection sort for the K smallest distances (K = 16, zero boxing!).
                        for (i in 0 until MAX_PROXIMITY_NEIGHBORS_PER_STOP) {
                            var minPos = i
                            var minD = candBufDist[i]
                            for (j in (i + 1) until candCount) {
                                if (candBufDist[j] < minD) {
                                    minD = candBufDist[j]
                                    minPos = j
                                }
                            }
                            if (minPos != i) {
                                val ti = candBufIdx[i]; candBufIdx[i] = candBufIdx[minPos]; candBufIdx[minPos] = ti
                                val td = candBufDist[i]; candBufDist[i] = candBufDist[minPos]; candBufDist[minPos] = td
                            }
                        }
                    }

                    val limit = minOf(candCount, MAX_PROXIMITY_NEIGHBORS_PER_STOP)
                    for (i in 0 until limit) {
                        addOrMergeEdge(u, candBufIdx[i], candBufDist[i], -1, 0)
                    }
                }
            }

            // Materialize forward and reverse CSR FootpathAdjacency.
            val fwdOffsets = IntArray(stopCount + 1)
            val revCounts = IntArray(stopCount)
            var totalEdges = 0
            for (u in 0 until stopCount) {
                val map = outgoingMaps[u]
                val sz = map?.size ?: 0
                fwdOffsets[u + 1] = fwdOffsets[u] + sz
                totalEdges += sz
                if (map != null) {
                    for (edge in map.values) {
                        revCounts[edge.toStop]++
                    }
                }
            }

            val fwdNeighbors = IntArray(totalEdges)
            val fwdDist = IntArray(totalEdges)
            val fwdMin = IntArray(totalEdges)
            val fwdFlags = ByteArray(totalEdges)

            val revOffsets = IntArray(stopCount + 1)
            for (v in 0 until stopCount) {
                revOffsets[v + 1] = revOffsets[v] + revCounts[v]
            }
            val revNeighbors = IntArray(totalEdges)
            val revDist = IntArray(totalEdges)
            val revMin = IntArray(totalEdges)
            val revFlags = ByteArray(totalEdges)
            val revCursor = revOffsets.copyOf(stopCount)

            var fwdIdx = 0
            for (u in 0 until stopCount) {
                val map = outgoingMaps[u] ?: continue
                for (edge in map.values) {
                    fwdNeighbors[fwdIdx] = edge.toStop
                    fwdDist[fwdIdx] = edge.distanceMeters
                    fwdMin[fwdIdx] = edge.explicitMinSec
                    fwdFlags[fwdIdx] = edge.flags.toByte()
                    fwdIdx++

                    val rIdx = revCursor[edge.toStop]++
                    revNeighbors[rIdx] = u
                    revDist[rIdx] = edge.distanceMeters
                    revMin[rIdx] = edge.explicitMinSec
                    revFlags[rIdx] = edge.flags.toByte()
                }
            }

            return RaptorGraph(
                regionId = regionId,
                serviceDate = serviceDate,
                timezone = timezone,
                maxIndexedWalkMeters = maxIndexedWalkMeters,
                stops = stops,
                stopIdToIndex = stopIdToIndex,
                parentToChildIndices = parentToChildIndices,
                spatialGrid = spatialGrid,
                patterns = patterns.toTypedArray(),
                stopToPatternOffsets = stopToPatternOffsets,
                stopToPatternIds = stopToPatternIds,
                stopToPatternPos = stopToPatternPos,
                sameStopExplicitMinSec = sameStopExplicitMinSec,
                forwardFootpaths = FootpathAdjacency(fwdOffsets, fwdNeighbors, fwdDist, fwdMin, fwdFlags),
                reverseFootpaths = FootpathAdjacency(revOffsets, revNeighbors, revDist, revMin, revFlags),
            )
        }
    }

    fun build(
        data: RaptorTimetableData,
        maxIndexedWalkMeters: Int = 600,
    ): RaptorGraph {
        val builder = StreamingBuilder(
            regionId = data.regionId,
            serviceDate = data.serviceDate,
            timezone = data.timezone,
            stopsList = data.stops,
            routesList = data.routes,
            transfers = data.transfers,
            maxIndexedWalkMeters = maxIndexedWalkMeters,
        )

        var scratchStops = IntArray(64)
        var scratchArrs = IntArray(64)
        var scratchDeps = IntArray(64)
        var scratchFlags = ByteArray(64)

        for (schedule in data.trips) {
            val rawStopTimes = schedule.stopTimes
            if (rawStopTimes.size < 2) continue
            val ordered = if (isSortedBySequence(rawStopTimes)) {
                rawStopTimes
            } else {
                rawStopTimes.sortedBy { it.stopSequence }
            }

            val seqLen = ordered.size
            if (seqLen > scratchStops.size) {
                scratchStops = IntArray(seqLen)
                scratchArrs = IntArray(seqLen)
                scratchDeps = IntArray(seqLen)
                scratchFlags = ByteArray(seqLen)
            }

            var validCount = 0
            for (i in 0 until seqLen) {
                val st = ordered[i]
                val sIdx = builder.resolveStopIndex(st.stopId)
                if (sIdx < 0) continue
                scratchStops[validCount] = sIdx
                scratchArrs[validCount] = st.arrivalSec
                scratchDeps[validCount] = st.departureSec
                var f = 0
                if (st.pickupType == 1) f = f or RaptorPattern.FLAG_NO_PICKUP
                if (st.dropOffType == 1) f = f or RaptorPattern.FLAG_NO_DROPOFF
                scratchFlags[validCount] = f.toByte()
                validCount++
            }

            builder.addTrip(
                tripId = schedule.trip.tripId,
                routeId = schedule.trip.routeId,
                headsign = schedule.trip.headsign,
                shapeId = schedule.trip.shapeId,
                wheelchairAccessible = schedule.trip.wheelchairAccessible == 1,
                bikesAllowed = schedule.trip.bikesAllowed == 1,
                stopIndices = scratchStops,
                arrivals = scratchArrs,
                departures = scratchDeps,
                flags = scratchFlags,
                count = validCount,
                timeOffsetSec = schedule.timeOffsetSec,
                bikesAllowedCode = schedule.trip.bikesAllowed,
            )
        }

        return builder.build()
    }

    private fun isSortedBySequence(list: List<dev.spojka.transit.core.model.StopTime>): Boolean {
        for (i in 1 until list.size) {
            if (list[i].stopSequence < list[i - 1].stopSequence) return false
        }
        return true
    }

    private fun pairKey(a: Int, b: Int): Long =
        (a.toLong() shl 32) xor (b.toLong() and 0xFFFF_FFFFL)
}
