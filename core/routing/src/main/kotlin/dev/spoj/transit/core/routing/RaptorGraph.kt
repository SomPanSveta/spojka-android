package dev.spoj.transit.core.routing

import dev.spoj.transit.core.model.Route
import dev.spoj.transit.core.model.RouteType
import dev.spoj.transit.core.model.Stop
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

    /**
     * Finds the earliest trip index `t` in this pattern departing at [stopPos] at or after
     * [earliestBoardSec] that allows pickup and satisfies [wheelchairOnly].
     *
     * Uses O(log T) binary search when [isFifo] is true, falling back to an exact scan on
     * overtaking patterns.
     */
    fun findEarliestCatchableTrip(
        stopPos: Int,
        earliestBoardSec: Int,
        wheelchairOnly: Boolean,
        maxTripExclusive: Int = tripCount,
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
                if (isPickupAllowed(t, stopPos) && (!wheelchairOnly || trips[t].wheelchairAccessible)) {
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
            if (wheelchairOnly && !trips[t].wheelchairAccessible) continue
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
     * before [latestAlightSec] that allows drop-off and satisfies [wheelchairOnly].
     */
    fun findLatestCatchableTrip(
        stopPos: Int,
        latestAlightSec: Int,
        wheelchairOnly: Boolean,
        minTripExclusive: Int = -1,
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
                if (isDropOffAllowed(t, stopPos) && (!wheelchairOnly || trips[t].wheelchairAccessible)) {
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
            if (wheelchairOnly && !trips[t].wheelchairAccessible) continue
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

    fun findNearbyStops(lat: Double, lon: Double, radiusMeters: Double): List<Pair<Int, Double>> {
        if (!GeoUtils.isValidCoordinate(lat, lon) || radiusMeters <= 0.0) return emptyList()
        val result = ArrayList<Pair<Int, Double>>()
        spatialGrid.forEachNearbyCandidate(lat, lon, radiusMeters) { idx ->
            val stop = stops[idx]
            val dist = GeoUtils.haversineMeters(lat, lon, stop.lat, stop.lon)
            if (dist <= radiusMeters) {
                result.add(idx to dist)
            }
        }
        result.sortBy { it.second }
        return result
    }
}

/**
 * Builds a compact [RaptorGraph] from [RaptorTimetableData] in linear/near-linear time.
 */
object RaptorGraphBuilder {
    private const val MAX_PROXIMITY_NEIGHBORS_PER_STOP = 32
    private const val MAX_SIBLING_GROUP_PAIRWISE = 48

    private data class PatternKey(
        val routeId: String,
        val stopIndices: List<Int>,
    )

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

    fun build(
        data: RaptorTimetableData,
        maxIndexedWalkMeters: Int = 800,
    ): RaptorGraph {
        val stops = data.stops.toTypedArray()
        val stopCount = stops.size
        val stopIdToIndex = HashMap<String, Int>(stopCount * 2)
        for (i in 0 until stopCount) {
            stopIdToIndex[stops[i].stopId] = i
        }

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

        val routesById = HashMap<String, Route>(data.routes.size * 2)
        for (route in data.routes) {
            routesById[route.routeId] = route
        }

        // Group active trips by (routeId, exact ordered stop sequence).
        val patternBuckets = LinkedHashMap<PatternKey, MutableList<PendingTrip>>()
        for (schedule in data.trips) {
            val rawStopTimes = schedule.stopTimes
            if (rawStopTimes.size < 2) continue
            val route = routesById[schedule.trip.routeId] ?: Route(
                routeId = schedule.trip.routeId,
                shortName = schedule.trip.routeId,
                routeType = RouteType.BUS,
            )
            // Ensure stop times are ordered by stopSequence.
            val ordered = if (isSortedBySequence(rawStopTimes)) {
                rawStopTimes
            } else {
                rawStopTimes.sortedBy { it.stopSequence }
            }

            val seqLen = ordered.size
            val stopIndices = ArrayList<Int>(seqLen)
            val arrs = IntArray(seqLen)
            val deps = IntArray(seqLen)
            val flags = ByteArray(seqLen)
            var validCount = 0

            for (i in 0 until seqLen) {
                val st = ordered[i]
                val sIdx = stopIdToIndex[st.stopId] ?: continue
                stopIndices.add(sIdx)
                val effArr = schedule.effectiveArrivalSec(st)
                val effDep = schedule.effectiveDepartureSec(st)
                // Guard against malformed inverted arr/dep within a single stop.
                arrs[validCount] = effArr
                deps[validCount] = if (effDep >= effArr) effDep else effArr
                var f = 0
                if (st.pickupType == 1) f = f or RaptorPattern.FLAG_NO_PICKUP
                if (st.dropOffType == 1) f = f or RaptorPattern.FLAG_NO_DROPOFF
                flags[validCount] = f.toByte()
                validCount++
            }
            if (validCount < 2) continue

            val finalArrs = if (validCount == seqLen) arrs else arrs.copyOf(validCount)
            val finalDeps = if (validCount == seqLen) deps else deps.copyOf(validCount)
            val finalFlags = if (validCount == seqLen) flags else flags.copyOf(validCount)

            val headsign = schedule.trip.headsign?.takeIf { it.isNotBlank() }
                ?: route.longName?.takeIf { it.isNotBlank() }
                ?: stops[stopIndices.last()].stopName

            val meta = RaptorTripMeta(
                tripId = schedule.trip.tripId,
                headsign = headsign,
                shapeId = schedule.trip.shapeId,
                wheelchairAccessible = schedule.trip.wheelchairAccessible == 1,
                bikesAllowed = schedule.trip.bikesAllowed == 1,
            )

            val key = PatternKey(route.routeId, stopIndices)
            patternBuckets.getOrPut(key) { ArrayList(8) }.add(
                PendingTrip(meta, finalArrs, finalDeps, finalFlags)
            )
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

            val stopSeq = key.stopIndices.toIntArray()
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
        for (tr in data.transfers) {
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
                for (j in children.indices) {
                    if (i == j) continue
                    val b = children[j]
                    if (pairKey(a, b) in forbiddenPairs) continue
                    val stopB = stops[b]
                    val dist = if (validA && GeoUtils.isValidCoordinate(stopB.lat, stopB.lon)) {
                        GeoUtils.haversineMeters(stopA.lat, stopA.lon, stopB.lat, stopB.lon).roundToInt()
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
                for (child in children) {
                    if (child == parentIdx) continue
                    val childStop = stops[child]
                    val dist = if (validP && GeoUtils.isValidCoordinate(childStop.lat, childStop.lon)) {
                        GeoUtils.haversineMeters(parentStop.lat, parentStop.lon, childStop.lat, childStop.lon).roundToInt()
                    } else {
                        0
                    }
                    if (pairKey(parentIdx, child) !in forbiddenPairs) {
                        addOrMergeEdge(parentIdx, child, dist, -1, FootpathAdjacency.FLAG_SAME_STATION)
                    }
                    if (pairKey(child, parentIdx) !in forbiddenPairs) {
                        addOrMergeEdge(child, parentIdx, dist, -1, FootpathAdjacency.FLAG_SAME_STATION)
                    }
                }
            }
        }

        // 3. Spatial-grid Haversine proximity footpaths up to maxIndexedWalkMeters
        //    (strictly skipping sentinel coords <= 1.0!).
        if (maxIndexedWalkMeters > 0) {
            val radius = maxIndexedWalkMeters.toDouble()
            val candidates = ArrayList<Pair<Int, Int>>(32)
            for (u in 0 until stopCount) {
                val stopU = stops[u]
                if (!GeoUtils.isValidCoordinate(stopU.lat, stopU.lon)) continue
                candidates.clear()
                spatialGrid.forEachNearbyCandidate(stopU.lat, stopU.lon, radius) { v ->
                    if (v != u && pairKey(u, v) !in forbiddenPairs) {
                        val stopV = stops[v]
                        val dist = GeoUtils.haversineMeters(stopU.lat, stopU.lon, stopV.lat, stopV.lon)
                        if (dist <= radius) {
                            candidates.add(v to dist.roundToInt())
                        }
                    }
                }
                if (candidates.size > MAX_PROXIMITY_NEIGHBORS_PER_STOP) {
                    candidates.sortBy { it.second }
                }
                val limit = minOf(candidates.size, MAX_PROXIMITY_NEIGHBORS_PER_STOP)
                for (i in 0 until limit) {
                    val (v, distMeters) = candidates[i]
                    addOrMergeEdge(u, v, distMeters, -1, 0)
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
            regionId = data.regionId,
            serviceDate = data.serviceDate,
            timezone = data.timezone,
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

    private fun isSortedBySequence(list: List<dev.spoj.transit.core.model.StopTime>): Boolean {
        for (i in 1 until list.size) {
            if (list[i].stopSequence < list[i - 1].stopSequence) return false
        }
        return true
    }

    private fun pairKey(a: Int, b: Int): Long =
        (a.toLong() shl 32) xor (b.toLong() and 0xFFFF_FFFFL)
}
