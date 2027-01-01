package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.Stop
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.time.LocalDate
import java.util.Arrays
import kotlin.math.roundToInt

/**
 * Production offline RAPTOR (Round-Based Public Transit Router) engine in pure Kotlin.
 *
 * Features:
 * - Compact primitive-array [RaptorGraph] cached per `(regionId, serviceDate)` with in-flight deduplication.
 * - Direct zero-`StopTime`-allocation loading when [RoutingDataProvider.loadRaptorGraph] is supported.
 * - Offloads graph construction and RAPTOR sweeps to [computeDispatcher] (`Dispatchers.Default`).
 * - Reusable per-query primitive scratch buffers (zero per-sweep array allocations, zero `copyOf()`).
 * - Round 0 station-group, parent/sibling platform (0–60s), and GPS coordinate walking access.
 * - Multi-round forward RAPTOR with multi-departure window sweep & Pareto-optimal pruning.
 * - Symmetric Reverse-RAPTOR for `isArriveBy = true` (latest-departing itineraries arriving `<= target`).
 * - Post-midnight GTFS (`>= 86400s`) seamless support across midnight rollovers.
 * - Strict sentinel coordinate (`<= 1.0`) protection.
 * - Enriched itineraries: fare zones, intermediate stops, platform codes, vehicle attributes,
 *   timeline proportions, and valid mini-map polylines.
 */
class LocalRaptorRoutingEngine(
    private val dataProvider: RoutingDataProvider,
    private val maxCachedGraphs: Int = 4,
    private val defaultIndexedWalkMeters: Int = 600,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : RoutingEngine {

    override val source: RoutingSource = RoutingSource.LOCAL_RAPTOR

    private data class GraphCacheKey(
        val regionId: String,
        val serviceDate: LocalDate,
    )

    private class InFlightLoad(
        val minWalkMeters: Int,
        val deferred: CompletableDeferred<RaptorGraph?>,
    )

    private val cacheMutex = Mutex()
    private val graphCache = object : LinkedHashMap<GraphCacheKey, RaptorGraph>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<GraphCacheKey, RaptorGraph>?): Boolean =
            size > maxCachedGraphs
    }
    private val inFlightLoads = HashMap<GraphCacheKey, InFlightLoad>()

    /**
     * Clears cached [RaptorGraph] snapshots (all regions, or only [regionId] when specified).
     */
    suspend fun clearCache(regionId: String? = null) {
        cacheMutex.withLock {
            if (regionId == null) {
                graphCache.clear()
            } else {
                val iter = graphCache.entries.iterator()
                while (iter.hasNext()) {
                    if (iter.next().key.regionId == regionId) iter.remove()
                }
            }
        }
    }

    override suspend fun invalidateCache(regionId: String?) {
        clearCache(regionId)
    }

    override suspend fun preload(regionId: String, serviceDate: LocalDate) {
        preloadGraph(regionId, serviceDate)
    }

    /**
     * Eagerly loads and caches the [RaptorGraph] for `(regionId, serviceDate)`.
     */
    suspend fun preloadGraph(
        regionId: String,
        serviceDate: LocalDate,
        minWalkMeters: Int = defaultIndexedWalkMeters,
    ): RaptorGraph? = getOrLoadGraph(regionId, serviceDate, minWalkMeters)

    override suspend fun planRoute(query: RouteQuery): RoutingResult {
        val startNanos = System.nanoTime()
        return try {
            if (!dataProvider.isRegionAvailable(query.regionId)) {
                return RoutingResult.RegionNotInstalled(query.regionId)
            }

            val prefs = query.preferences.sanitized()
            val graph = getOrLoadGraph(
                regionId = query.regionId,
                serviceDate = query.serviceDate,
                minWalkMeters = maxOf(defaultIndexedWalkMeters, prefs.maxWalkDistanceMeters),
            ) ?: return RoutingResult.RegionNotInstalled(query.regionId)

            withContext(computeDispatcher) {
                if (graph.stopCount == 0 || graph.patternCount == 0) {
                    return@withContext RoutingResult.NoRouteFound(
                        reason = "No active transit timetable data for ${query.serviceDate}",
                        source = source,
                    )
                }

                val originStops = resolvePlaceStops(graph, query.origin, prefs, isOrigin = true)
                if (originStops.isEmpty()) {
                    return@withContext RoutingResult.NoRouteFound(
                        reason = "No reachable origin stops found",
                        source = source,
                    )
                }

                val destStops = resolvePlaceStops(graph, query.destination, prefs, isOrigin = false)
                if (destStops.isEmpty()) {
                    return@withContext RoutingResult.NoRouteFound(
                        reason = "No reachable destination stops found",
                        source = source,
                    )
                }

                // Reject trivial identical-stop query only if there's no transit needed.
                val directOverlap = originStops.any { o ->
                    o.walkMeters == 0 && destStops.any { d -> d.walkMeters == 0 && d.stopIdx == o.stopIdx }
                }
                if (directOverlap) {
                    return@withContext RoutingResult.NoRouteFound(
                        reason = "Origin and destination are the same stop",
                        source = source,
                    )
                }

                val maxResults = query.maxItineraries.coerceIn(1, 20)
                val itineraries = if (query.isArriveBy) {
                    planArriveBy(graph, query, prefs, originStops, destStops, maxResults)
                } else {
                    planDepartAt(graph, query, prefs, originStops, destStops, maxResults)
                }

                val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
                if (itineraries.isEmpty()) {
                    RoutingResult.NoRouteFound(
                        reason = "No transit connection found matching your criteria",
                        source = source,
                    )
                } else {
                    RoutingResult.Success(
                        itineraries = itineraries,
                        source = source,
                        computeTimeMs = elapsedMs,
                    )
                }
            }
        } catch (e: Exception) {
            RoutingResult.Error(
                message = e.message ?: "Routing failed unexpectedly",
                cause = e,
            )
        }
    }

    private suspend fun getOrLoadGraph(
        regionId: String,
        serviceDate: LocalDate,
        minWalkMeters: Int,
    ): RaptorGraph? {
        val key = GraphCacheKey(regionId, serviceDate)
        var existingDeferred: CompletableDeferred<RaptorGraph?>? = null
        var ownedDeferred: CompletableDeferred<RaptorGraph?>? = null

        cacheMutex.withLock {
            val cached = graphCache[key]
            if (cached != null && cached.maxIndexedWalkMeters >= minWalkMeters) {
                return cached
            }
            val inFlight = inFlightLoads[key]
            if (inFlight != null && inFlight.minWalkMeters >= minWalkMeters) {
                existingDeferred = inFlight.deferred
            } else {
                val created = CompletableDeferred<RaptorGraph?>()
                inFlightLoads[key] = InFlightLoad(minWalkMeters, created)
                ownedDeferred = created
            }
        }

        existingDeferred?.let { return it.await() }

        val deferred = checkNotNull(ownedDeferred) { "RAPTOR graph load: neither an in-flight nor an owned deferred was set" }
        return try {
            val built = dataProvider.loadRaptorGraph(regionId, serviceDate, minWalkMeters)
                ?: dataProvider.loadTimetableData(regionId, serviceDate)?.let { data ->
                    withContext(computeDispatcher) {
                        RaptorGraphBuilder.build(data, maxIndexedWalkMeters = minWalkMeters)
                    }
                }

            cacheMutex.withLock {
                if (built != null) {
                    graphCache[key] = built
                }
                if (inFlightLoads[key]?.deferred === deferred) {
                    inFlightLoads.remove(key)
                }
            }
            deferred.complete(built)
            built
        } catch (t: Throwable) {
            cacheMutex.withLock {
                if (inFlightLoads[key]?.deferred === deferred) {
                    inFlightLoads.remove(key)
                }
            }
            deferred.completeExceptionally(t)
            throw t
        }
    }

    // -------------------------------------------------------------------------
    // Origin / Destination Resolution (Round 0 & Target Set)
    // -------------------------------------------------------------------------

    private fun equivalentStopNameKeys(rawName: String): Set<String> {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return emptySet()
        val decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
            .replace(DIACRITICS_REGEX, "")
            .lowercase()
        val full = NON_ALNUM_REGEX.replace(decomposed, " ").trim()
        if (full.isEmpty()) return emptySet()
        val keys = LinkedHashSet<String>(2)
        keys.add(full)
        val commaIdx = decomposed.indexOf(',')
        if (commaIdx > 0 && commaIdx + 1 < decomposed.length) {
            val afterComma = NON_ALNUM_REGEX.replace(decomposed.substring(commaIdx + 1), " ").trim()
            if (afterComma.length >= 3) {
                keys.add(afterComma)
            }
        }
        return keys
    }

    private data class AccessStop(
        val stopIdx: Int,
        val walkSec: Int,
        val walkMeters: Int,
        val isSameStation: Boolean,
        val needsWalkLeg: Boolean,
        val placeName: String,
        val placeLat: Double,
        val placeLon: Double,
    )

    private fun resolvePlaceStops(
        graph: RaptorGraph,
        place: RoutePlace,
        prefs: RoutingPreferences,
        isOrigin: Boolean,
    ): List<AccessStop> {
        val bestByStop = LinkedHashMap<Int, AccessStop>()

        fun offer(candidate: AccessStop) {
            val existing = bestByStop[candidate.stopIdx]
            if (existing == null ||
                candidate.walkSec < existing.walkSec ||
                (candidate.walkSec == existing.walkSec && !candidate.needsWalkLeg && existing.needsWalkLeg)
            ) {
                bestByStop[candidate.stopIdx] = candidate
            }
        }

        when (place) {
            is RoutePlace.StopPlace -> {
                val primaryIdx = graph.stopIdToIndex[place.stopId]
                if (primaryIdx != null) {
                    val primaryStop = graph.stops[primaryIdx]
                    val placeLat = if (GeoUtils.isValidCoordinate(primaryStop.lat, primaryStop.lon)) primaryStop.lat else place.lat
                    val placeLon = if (GeoUtils.isValidCoordinate(primaryStop.lat, primaryStop.lon)) primaryStop.lon else place.lon

                    offer(
                        AccessStop(
                            stopIdx = primaryIdx,
                            walkSec = 0,
                            walkMeters = 0,
                            isSameStation = true,
                            needsWalkLeg = false,
                            placeName = primaryStop.stopName,
                            placeLat = placeLat,
                            placeLon = placeLon,
                        )
                    )

                    // If this stop is a parent station, include all child platforms at 0s walk.
                    val children = graph.parentToChildIndices[primaryStop.stopId]
                    if (children != null) {
                        for (childIdx in children) {
                            offer(
                                AccessStop(
                                    stopIdx = childIdx,
                                    walkSec = 0,
                                    walkMeters = 0,
                                    isSameStation = true,
                                    needsWalkLeg = false,
                                    placeName = primaryStop.stopName,
                                    placeLat = placeLat,
                                    placeLon = placeLon,
                                )
                            )
                        }
                    }

                    // If this stop belongs to a parent station, include sibling platforms with 0–60s transfer.
                    val parentId = primaryStop.parentStation
                    if (!parentId.isNullOrBlank()) {
                        val siblings = graph.parentToChildIndices[parentId]
                        if (siblings != null) {
                            val primaryValid = GeoUtils.isValidCoordinate(primaryStop.lat, primaryStop.lon)
                            for (sibIdx in siblings) {
                                if (sibIdx == primaryIdx) continue
                                val sib = graph.stops[sibIdx]
                                val (distMeters, walkSec) = if (
                                    primaryValid && GeoUtils.isValidCoordinate(sib.lat, sib.lon)
                                ) {
                                    val d = GeoUtils.haversineMeters(primaryStop.lat, primaryStop.lon, sib.lat, sib.lon)
                                    val sec = GeoUtils.walkDurationSec(d, prefs.walkSpeedMps).coerceIn(0, 60)
                                    d.roundToInt() to sec
                                } else {
                                    0 to 30
                                }
                                offer(
                                    AccessStop(
                                        stopIdx = sibIdx,
                                        walkSec = walkSec,
                                        walkMeters = distMeters,
                                        isSameStation = true,
                                        needsWalkLeg = false,
                                        placeName = primaryStop.stopName,
                                        placeLat = placeLat,
                                        placeLon = placeLon,
                                    )
                                )
                            }
                        }
                    }

                    // Always bridge co-located cross-feed equivalent stops (e.g. regional
                    // "Trenčín, Legionárska" <-> municipal "Legionárska") within 250 m at 0s walk.
                    if (GeoUtils.isValidCoordinate(placeLat, placeLon)) {
                        val primaryKeys = equivalentStopNameKeys(primaryStop.stopName)
                        if (primaryKeys.isNotEmpty()) {
                            for ((nearIdx, _) in graph.findNearbyStops(placeLat, placeLon, CO_LOCATED_EQUIVALENT_STOP_RADIUS_M)) {
                                if (nearIdx in bestByStop) continue
                                val nearStop = graph.stops[nearIdx]
                                if (equivalentStopNameKeys(nearStop.stopName).any { it in primaryKeys }) {
                                    offer(
                                        AccessStop(
                                            stopIdx = nearIdx,
                                            walkSec = 0,
                                            walkMeters = 0,
                                            isSameStation = true,
                                            needsWalkLeg = false,
                                            placeName = primaryStop.stopName,
                                            placeLat = placeLat,
                                            placeLon = placeLon,
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Also include walkable nearby stops up to maxWalkDistanceMeters when walking time is enabled.
                    if (prefs.includeWalkingTime && prefs.maxWalkDistanceMeters > 0 && GeoUtils.isValidCoordinate(placeLat, placeLon)) {
                        for ((nearIdx, dist) in graph.findNearbyStops(placeLat, placeLon, prefs.maxWalkDistanceMeters.toDouble())) {
                            if (nearIdx in bestByStop) continue
                            val walkSec = GeoUtils.walkDurationSec(dist, prefs.walkSpeedMps)
                            offer(
                                AccessStop(
                                    stopIdx = nearIdx,
                                    walkSec = walkSec,
                                    walkMeters = dist.roundToInt(),
                                    isSameStation = false,
                                    needsWalkLeg = dist >= 15.0,
                                    placeName = primaryStop.stopName,
                                    placeLat = placeLat,
                                    placeLon = placeLon,
                                )
                            )
                        }
                    }
                } else if (GeoUtils.isValidCoordinate(place.lat, place.lon) && prefs.maxWalkDistanceMeters > 0) {
                    // Fallback to coordinates if stopId wasn't found.
                    val nearby = graph.findNearbyStops(place.lat, place.lon, prefs.maxWalkDistanceMeters.toDouble())
                    val minRawWalkSec = nearby.firstOrNull()?.let { GeoUtils.walkDurationSec(it.second, prefs.walkSpeedMps) } ?: 0
                    for ((nearIdx, dist) in nearby) {
                        val rawWalkSec = GeoUtils.walkDurationSec(dist, prefs.walkSpeedMps)
                        val walkSec = if (prefs.includeWalkingTime) rawWalkSec else (rawWalkSec - minRawWalkSec).coerceAtLeast(0)
                        offer(
                            AccessStop(
                                stopIdx = nearIdx,
                                walkSec = walkSec,
                                walkMeters = if (prefs.includeWalkingTime) dist.roundToInt() else 0,
                                isSameStation = false,
                                needsWalkLeg = prefs.includeWalkingTime && dist >= 15.0,
                                placeName = place.stopName,
                                placeLat = place.lat,
                                placeLon = place.lon,
                            )
                        )
                    }
                }
            }

            is RoutePlace.StationGroupPlace -> {
                val seedIds = LinkedHashSet<String>(place.stopIds)
                if (!place.parentStationId.isNullOrBlank()) {
                    seedIds.add(place.parentStationId)
                    graph.parentToChildIndices[place.parentStationId]?.forEach { childIdx ->
                        seedIds.add(graph.stops[childIdx].stopId)
                    }
                }
                for (id in seedIds) {
                    val idx = graph.stopIdToIndex[id] ?: continue
                    val stop = graph.stops[idx]
                    offer(
                        AccessStop(
                            stopIdx = idx,
                            walkSec = 0,
                            walkMeters = 0,
                            isSameStation = true,
                            needsWalkLeg = false,
                            placeName = place.stationName,
                            placeLat = if (GeoUtils.isValidCoordinate(place.lat, place.lon)) place.lat else stop.lat,
                            placeLon = if (GeoUtils.isValidCoordinate(place.lat, place.lon)) place.lon else stop.lon,
                        )
                    )
                    // Also expand children if any seedId is a parent station.
                    graph.parentToChildIndices[id]?.forEach { childIdx ->
                        offer(
                            AccessStop(
                                stopIdx = childIdx,
                                walkSec = 0,
                                walkMeters = 0,
                                isSameStation = true,
                                needsWalkLeg = false,
                                placeName = place.stationName,
                                placeLat = place.lat,
                                placeLon = place.lon,
                            )
                        )
                    }
                }

                // Bridge co-located cross-feed equivalent stops (e.g. "Trenčín, Legionárska" <-> "Legionárska")
                if (GeoUtils.isValidCoordinate(place.lat, place.lon)) {
                    val groupKeys = LinkedHashSet<String>()
                    groupKeys.addAll(equivalentStopNameKeys(place.stationName))
                    for (idx in bestByStop.keys) {
                        groupKeys.addAll(equivalentStopNameKeys(graph.stops[idx].stopName))
                    }
                    if (groupKeys.isNotEmpty()) {
                        for ((nearIdx, _) in graph.findNearbyStops(place.lat, place.lon, CO_LOCATED_EQUIVALENT_STOP_RADIUS_M)) {
                            if (nearIdx in bestByStop) continue
                            val nearStop = graph.stops[nearIdx]
                            if (equivalentStopNameKeys(nearStop.stopName).any { it in groupKeys }) {
                                offer(
                                    AccessStop(
                                        stopIdx = nearIdx,
                                        walkSec = 0,
                                        walkMeters = 0,
                                        isSameStation = true,
                                        needsWalkLeg = false,
                                        placeName = place.stationName,
                                        placeLat = place.lat,
                                        placeLon = place.lon,
                                    )
                                )
                            }
                        }
                    }
                }

                if (prefs.includeWalkingTime && prefs.maxWalkDistanceMeters > 0 && GeoUtils.isValidCoordinate(place.lat, place.lon)) {
                    for ((nearIdx, dist) in graph.findNearbyStops(place.lat, place.lon, prefs.maxWalkDistanceMeters.toDouble())) {
                        if (nearIdx in bestByStop) continue
                        val walkSec = GeoUtils.walkDurationSec(dist, prefs.walkSpeedMps)
                        offer(
                            AccessStop(
                                stopIdx = nearIdx,
                                walkSec = walkSec,
                                walkMeters = dist.roundToInt(),
                                isSameStation = false,
                                needsWalkLeg = dist >= 15.0,
                                placeName = place.stationName,
                                placeLat = place.lat,
                                placeLon = place.lon,
                            )
                        )
                    }
                }
            }

            is RoutePlace.CoordinatePlace -> {
                if (!GeoUtils.isValidCoordinate(place.lat, place.lon)) {
                    return emptyList()
                }
                val radius = prefs.maxWalkDistanceMeters.coerceAtLeast(100).toDouble()
                val label = place.label?.takeIf { it.isNotBlank() }
                    ?: if (isOrigin) "Štart" else "Cieľ"
                fun hasActiveService(stopIdx: Int): Boolean =
                    graph.stopToPatternOffsets[stopIdx + 1] > graph.stopToPatternOffsets[stopIdx]
                var nearby = graph.findNearbyStops(place.lat, place.lon, radius)
                    .filter { (nearIdx, _) -> hasActiveService(nearIdx) }
                if (nearby.isEmpty() && radius < 950.0) {
                    // Fallback expansion when closer stops have 0 active trips today (e.g. suburban/regional feeds)
                    nearby = graph.findNearbyStops(place.lat, place.lon, 950.0)
                        .filter { (nearIdx, _) -> hasActiveService(nearIdx) }
                }
                val limit = minOf(nearby.size, MAX_COORDINATE_ACCESS_STOPS)
                val minRawWalkSec = nearby.firstOrNull()?.let { GeoUtils.walkDurationSec(it.second, prefs.walkSpeedMps) } ?: 0
                for (i in 0 until limit) {
                    val (nearIdx, dist) = nearby[i]
                    val rawWalkSec = GeoUtils.walkDurationSec(dist, prefs.walkSpeedMps)
                    val walkSec = if (prefs.includeWalkingTime) rawWalkSec else (rawWalkSec - minRawWalkSec).coerceAtLeast(0)
                    offer(
                        AccessStop(
                            stopIdx = nearIdx,
                            walkSec = walkSec,
                            walkMeters = if (prefs.includeWalkingTime) dist.roundToInt() else 0,
                            isSameStation = false,
                            needsWalkLeg = prefs.includeWalkingTime,
                            placeName = label,
                            placeLat = place.lat,
                            placeLon = place.lon,
                        )
                    )
                }
            }
        }

        return bestByStop.values.toList()
    }

    // -------------------------------------------------------------------------
    // Multi-Departure Window Sweep (Forward RAPTOR)
    // -------------------------------------------------------------------------

    private class ForwardRaptorScratch(
        stopCount: Int,
        patternCount: Int,
        val maxRounds: Int,
    ) {
        val tauTransitArr = Array(maxRounds + 1) { IntArray(stopCount) }
        val tauArr = Array(maxRounds + 1) { IntArray(stopCount) }
        val tauBoard = Array(maxRounds + 1) { IntArray(stopCount) }
        val bestArr = IntArray(stopCount)
        val bestBoard = IntArray(stopCount)
        val originAccessAtStop = arrayOfNulls<AccessStop>(stopCount)
        val transitParent = Array(maxRounds + 1) { arrayOfNulls<ForwardTransitParent>(stopCount) }
        val arrTransferParent = Array(maxRounds + 1) { arrayOfNulls<ForwardTransferParent>(stopCount) }
        val boardTransferParent = Array(maxRounds + 1) { arrayOfNulls<ForwardTransferParent>(stopCount) }
        var markedStops = IntArray(stopCount)
        val isMarked = BooleanArray(stopCount)
        val patternMinPos = IntArray(patternCount) { INF }
        val touchedPatterns = IntArray(patternCount)
        val transitMarkedStops = IntArray(stopCount)
        val isTransitMarked = BooleanArray(stopCount)
        var nextMarkedStops = IntArray(stopCount)
        val isNextMarked = BooleanArray(stopCount)

        fun resetForSweep() {
            for (r in 0..maxRounds) {
                Arrays.fill(tauTransitArr[r], INF)
                Arrays.fill(tauArr[r], INF)
                Arrays.fill(tauBoard[r], INF)
                Arrays.fill(transitParent[r], null)
                Arrays.fill(arrTransferParent[r], null)
                Arrays.fill(boardTransferParent[r], null)
            }
            Arrays.fill(bestArr, INF)
            Arrays.fill(bestBoard, INF)
            Arrays.fill(originAccessAtStop, null)
            Arrays.fill(isMarked, false)
            Arrays.fill(isTransitMarked, false)
            Arrays.fill(isNextMarked, false)
        }
    }

    private fun planDepartAt(
        graph: RaptorGraph,
        query: RouteQuery,
        prefs: RoutingPreferences,
        originStops: List<AccessStop>,
        destStops: List<AccessStop>,
        maxResults: Int,
    ): List<Itinerary> {
        val stopCount = graph.stopCount
        val maxRounds = prefs.maxTransfers.coerceIn(0, 8) + 1
        val destAccessAtStop = arrayOfNulls<AccessStop>(stopCount)
        val destStopIndices = IntArray(destStops.size)
        for (i in destStops.indices) {
            val d = destStops[i]
            destAccessAtStop[d.stopIdx] = d
            destStopIndices[i] = d.stopIdx
        }

        val scratch = ForwardRaptorScratch(stopCount, graph.patternCount, maxRounds)
        val collected = ArrayList<Itinerary>(maxResults * 3)
        val seenSignatures = HashSet<String>()
        val searchHorizonEnd = query.departureTimeSec + MAX_DEPARTURE_WINDOW_SEC
        val maxSweeps = (maxResults * 2 + 4).coerceIn(8, 16)

        var currentDepSec = query.departureTimeSec
        var sweeps = 0
        var consecutiveEmptySweeps = 0

        while (sweeps < maxSweeps && currentDepSec <= searchHorizonEnd) {
            sweeps++
            val batch = runForwardRaptorOnce(
                graph = graph,
                query = query,
                prefs = prefs,
                originStops = originStops,
                destAccessAtStop = destAccessAtStop,
                destStopIndices = destStopIndices,
                departureTimeSec = currentDepSec,
                scratch = scratch,
            )
            if (batch.isEmpty()) break

            var earliestDepartureInBatch = Int.MAX_VALUE
            var earliestNewDeparture = Int.MAX_VALUE
            var addedInSweep = 0
            for (itinerary in batch) {
                if (itinerary.departureTimeSec < earliestDepartureInBatch) {
                    earliestDepartureInBatch = itinerary.departureTimeSec
                }
                val sig = itinerarySignature(itinerary)
                if (seenSignatures.add(sig)) {
                    collected.add(itinerary)
                    addedInSweep++
                    if (itinerary.departureTimeSec < earliestNewDeparture) {
                        earliestNewDeparture = itinerary.departureTimeSec
                    }
                }
            }

            if (addedInSweep == 0) {
                consecutiveEmptySweeps++
            } else {
                consecutiveEmptySweeps = 0
            }

            val paretoNow = pruneParetoDominated(collected)
            if (paretoNow.size >= maxResults && (sweeps >= maxResults || consecutiveEmptySweeps >= 2)) {
                break
            }

            val minStep = if (addedInSweep == 0) 60 else 1
            val anchorDep = if (earliestNewDeparture != Int.MAX_VALUE) earliestNewDeparture else earliestDepartureInBatch
            val nextDep = maxOf(currentDepSec + minStep, anchorDep + 1)
            if (nextDep <= currentDepSec) break
            currentDepSec = nextDep
        }

        return pruneParetoDominated(collected)
            .sortedWith(
                compareBy<Itinerary> { it.arrivalTimeSec }
                    .thenByDescending { it.departureTimeSec }
                    .thenBy { it.transferCount }
                    .thenBy { it.totalWalkMeters }
            )
            .take(maxResults)
    }

    // -------------------------------------------------------------------------
    // Single Forward RAPTOR Execution
    // -------------------------------------------------------------------------

    private class ForwardTransitParent(
        val patternIdx: Int,
        val tripIdx: Int,
        val boardPos: Int,
        val alightPos: Int,
        val boardTimeSec: Int,
        val alightTimeSec: Int,
        val boardStopIdx: Int,
        val viaTransferFromRoundPrev: ForwardTransferParent?,
    )

    private class ForwardTransferParent(
        val fromStopIdx: Int,
        val walkSec: Int,
        val distanceMeters: Int,
        val isSameStation: Boolean,
    )

    private fun runForwardRaptorOnce(
        graph: RaptorGraph,
        query: RouteQuery,
        prefs: RoutingPreferences,
        originStops: List<AccessStop>,
        destAccessAtStop: Array<AccessStop?>,
        destStopIndices: IntArray,
        departureTimeSec: Int,
        scratch: ForwardRaptorScratch,
    ): List<Itinerary> {
        val maxRounds = scratch.maxRounds
        scratch.resetForSweep()

        val tauTransitArr = scratch.tauTransitArr
        val tauArr = scratch.tauArr
        val tauBoard = scratch.tauBoard
        val bestArr = scratch.bestArr
        val bestBoard = scratch.bestBoard
        val originAccessAtStop = scratch.originAccessAtStop
        val transitParent = scratch.transitParent
        val arrTransferParent = scratch.arrTransferParent
        val boardTransferParent = scratch.boardTransferParent

        var markedStops = scratch.markedStops
        var markedCount = 0
        val isMarked = scratch.isMarked

        // Round 0: seed initial origin stop set.
        for (o in originStops) {
            val arr = departureTimeSec + o.walkSec
            if (arr < tauArr[0][o.stopIdx]) {
                tauArr[0][o.stopIdx] = arr
                tauBoard[0][o.stopIdx] = arr
                bestArr[o.stopIdx] = arr
                bestBoard[o.stopIdx] = arr
                originAccessAtStop[o.stopIdx] = o
                if (!isMarked[o.stopIdx]) {
                    isMarked[o.stopIdx] = true
                    markedStops[markedCount++] = o.stopIdx
                }
            }
        }

        val patternMinPos = scratch.patternMinPos
        val touchedPatterns = scratch.touchedPatterns
        val transitMarkedStops = scratch.transitMarkedStops
        val isTransitMarked = scratch.isTransitMarked
        var nextMarkedStops = scratch.nextMarkedStops
        val isNextMarked = scratch.isNextMarked

        var bestDestArrival = INF
        val roundItineraries = ArrayList<Itinerary>(maxRounds)

        val fwd = graph.forwardFootpaths

        for (k in 1..maxRounds) {
            if (markedCount == 0) break

            // 1. Accumulate patterns serving stops marked in round k - 1.
            var touchedCount = 0
            for (mi in 0 until markedCount) {
                val s = markedStops[mi]
                isMarked[s] = false
                val start = graph.stopToPatternOffsets[s]
                val end = graph.stopToPatternOffsets[s + 1]
                for (idx in start until end) {
                    val p = graph.stopToPatternIds[idx]
                    val pos = graph.stopToPatternPos[idx]
                    if (!prefs.isRouteTypeAllowed(graph.patterns[p].route.routeType)) continue
                    if (pos < patternMinPos[p]) {
                        if (patternMinPos[p] == INF) {
                            touchedPatterns[touchedCount++] = p
                        }
                        patternMinPos[p] = pos
                    }
                }
            }

            // 2. Scan each touched pattern.
            var transitMarkedCount = 0
            val prevBoard = tauBoard[k - 1]
            val prevBoardTransfer = boardTransferParent[k - 1]
            val curTransitArr = tauTransitArr[k]
            val curArr = tauArr[k]
            val curBoard = tauBoard[k]
            val curTransitParent = transitParent[k]
            val curArrTransfer = arrTransferParent[k]
            val curBoardTransfer = boardTransferParent[k]

            for (ti in 0 until touchedCount) {
                val p = touchedPatterns[ti]
                val startPos = patternMinPos[p]
                patternMinPos[p] = INF

                val pattern = graph.patterns[p]
                val seq = pattern.stopIndices
                val seqLen = seq.size

                var activeTrip = -1
                var boardPos = -1
                var boardStop = -1
                var boardTime = INF
                var boardViaTransfer: ForwardTransferParent? = null

                for (pos in startPos until seqLen) {
                    val s = seq[pos]

                    // 2a. Can we alight from activeTrip at stop s?
                    if (activeTrip != -1 && pattern.isDropOffAllowed(activeTrip, pos)) {
                        val arrTime = pattern.arrivalSec(activeTrip, pos)
                        if (arrTime < bestDestArrival) {
                            val sameStopMin = maxOf(
                                prefs.minTransferTimeSec,
                                graph.sameStopExplicitMinSec[s].coerceAtLeast(0),
                            )
                            val readyTime = arrTime + sameStopMin
                            val improvedArr = arrTime < bestArr[s]
                            val improvedBoard = readyTime < bestBoard[s]

                            if (improvedArr || improvedBoard) {
                                if (improvedArr) {
                                    bestArr[s] = arrTime
                                    curTransitArr[s] = arrTime
                                    curArr[s] = arrTime
                                    curArrTransfer[s] = null
                                    curTransitParent[s] = ForwardTransitParent(
                                        patternIdx = p,
                                        tripIdx = activeTrip,
                                        boardPos = boardPos,
                                        alightPos = pos,
                                        boardTimeSec = boardTime,
                                        alightTimeSec = arrTime,
                                        boardStopIdx = boardStop,
                                        viaTransferFromRoundPrev = boardViaTransfer,
                                    )
                                }
                                if (improvedBoard) {
                                    bestBoard[s] = readyTime
                                    curBoard[s] = readyTime
                                    curBoardTransfer[s] = null
                                    if (curTransitParent[s] == null) {
                                        curTransitArr[s] = arrTime
                                        curTransitParent[s] = ForwardTransitParent(
                                            patternIdx = p,
                                            tripIdx = activeTrip,
                                            boardPos = boardPos,
                                            alightPos = pos,
                                            boardTimeSec = boardTime,
                                            alightTimeSec = arrTime,
                                            boardStopIdx = boardStop,
                                            viaTransferFromRoundPrev = boardViaTransfer,
                                        )
                                    }
                                }
                                if (!isTransitMarked[s]) {
                                    isTransitMarked[s] = true
                                    transitMarkedStops[transitMarkedCount++] = s
                                }

                                val dest = destAccessAtStop[s]
                                if (dest != null) {
                                    val totalArr = arrTime + dest.walkSec
                                    if (totalArr < bestDestArrival) {
                                        bestDestArrival = totalArr
                                    }
                                }
                            }
                        }
                    }

                    // 2b. Can we board (or hop onto an earlier trip) at stop s from round k - 1?
                    val prevReady = prevBoard[s]
                    if (prevReady < INF && pos < seqLen - 1) {
                        val canPotentiallyImprove = activeTrip == -1 ||
                            !pattern.isFifo ||
                            prevReady <= pattern.departureSec(activeTrip, pos)
                        if (canPotentiallyImprove) {
                            val upper = if (activeTrip != -1 && pattern.isFifo) activeTrip else pattern.tripCount
                            val candidate = pattern.findEarliestCatchableTrip(
                                stopPos = pos,
                                earliestBoardSec = prevReady,
                                wheelchairOnly = prefs.wheelchairOnly,
                                maxTripExclusive = upper,
                            )
                            if (candidate != -1) {
                                val candDep = pattern.departureSec(candidate, pos)
                                val better = activeTrip == -1 ||
                                    (pattern.isFifo && candidate < activeTrip) ||
                                    candDep < pattern.departureSec(activeTrip, pos)
                                if (better) {
                                    activeTrip = candidate
                                    boardPos = pos
                                    boardStop = s
                                    boardTime = candDep
                                    boardViaTransfer = prevBoardTransfer[s]
                                }
                            }
                        }
                    }
                }
            }

            // 3. Expand footpaths / transfers from transit-marked stops.
            var nextMarkedCount = 0
            for (ti in 0 until transitMarkedCount) {
                val u = transitMarkedStops[ti]
                isTransitMarked[u] = false

                // u itself can be used for same-stop transfers in round k + 1.
                if (curBoard[u] < INF && !isNextMarked[u]) {
                    isNextMarked[u] = true
                    nextMarkedStops[nextMarkedCount++] = u
                }

                val alightTime = curTransitArr[u]
                if (alightTime >= INF) continue

                val eStart = fwd.offsets[u]
                val eEnd = fwd.offsets[u + 1]
                for (e in eStart until eEnd) {
                    val v = fwd.neighborStops[e]
                    val dist = fwd.distanceMeters[e]
                    val sameStation = fwd.isSameStation(e)
                    val explicit = fwd.isExplicitTransfer(e)
                    if (!sameStation && !explicit && dist > prefs.maxWalkDistanceMeters) continue

                    val walkSec = computeTransferWalkSec(
                        distMeters = dist,
                        sameStation = sameStation,
                        explicitMinSec = fwd.explicitMinTransferSec[e],
                        walkSpeedMps = prefs.walkSpeedMps,
                    )
                    val arrAtV = alightTime + walkSec
                    if (arrAtV >= bestDestArrival) continue

                    val explicitMin = fwd.explicitMinTransferSec[e].coerceAtLeast(0)
                    val requiredTransferSec = maxOf(
                        prefs.minTransferTimeSec,
                        explicitMin,
                        walkSec + minOf(prefs.minTransferTimeSec, 60),
                    )
                    val boardReadyAtV = alightTime + requiredTransferSec

                    val improvedArr = arrAtV < bestArr[v]
                    val improvedBoard = boardReadyAtV < bestBoard[v]

                    if (improvedArr || improvedBoard) {
                        val transferLabel = ForwardTransferParent(
                            fromStopIdx = u,
                            walkSec = walkSec,
                            distanceMeters = dist,
                            isSameStation = sameStation,
                        )
                        if (improvedArr) {
                            bestArr[v] = arrAtV
                            curArr[v] = arrAtV
                            curArrTransfer[v] = transferLabel
                            val dest = destAccessAtStop[v]
                            // Avoid chaining a footpath transfer with a second egress walk.
                            if (dest != null && !dest.needsWalkLeg) {
                                val totalArr = arrAtV + dest.walkSec
                                if (totalArr < bestDestArrival) {
                                    bestDestArrival = totalArr
                                }
                            }
                        }
                        if (improvedBoard) {
                            bestBoard[v] = boardReadyAtV
                            curBoard[v] = boardReadyAtV
                            curBoardTransfer[v] = transferLabel
                            if (!isNextMarked[v]) {
                                isNextMarked[v] = true
                                nextMarkedStops[nextMarkedCount++] = v
                            }
                        }
                    }
                }
            }

            // 4. Check best destination reached in round k.
            var bestDestStopIdx = -1
            var bestRoundArr = INF
            var bestRoundViaTransfer = false

            for (di in destStopIndices.indices) {
                val dIdx = destStopIndices[di]
                val dest = destAccessAtStop[dIdx] ?: continue
                val directTransitArr = curTransitArr[dIdx]
                if (directTransitArr < INF) {
                    val totalArr = directTransitArr + dest.walkSec
                    if (totalArr < bestRoundArr) {
                        bestRoundArr = totalArr
                        bestDestStopIdx = dIdx
                        bestRoundViaTransfer = false
                    }
                }
                if (!dest.needsWalkLeg && curArrTransfer[dIdx] != null && curArr[dIdx] < INF) {
                    val totalArr = curArr[dIdx] + dest.walkSec
                    if (totalArr < bestRoundArr) {
                        bestRoundArr = totalArr
                        bestDestStopIdx = dIdx
                        bestRoundViaTransfer = true
                    }
                }
            }

            if (bestDestStopIdx != -1) {
                reconstructForwardItinerary(
                    graph = graph,
                    query = query,
                    round = k,
                    destStopIdx = bestDestStopIdx,
                    destAccess = checkNotNull(destAccessAtStop[bestDestStopIdx]) { "best destination stop $bestDestStopIdx has no access leg" },
                    destViaTransfer = bestRoundViaTransfer,
                    originAccessAtStop = originAccessAtStop,
                    transitParent = transitParent,
                    arrTransferParent = arrTransferParent,
                )?.let { roundItineraries.add(it) }
            }

            // O(1) swap marked buffers for next round (zero copyOf() allocation!).
            val tmp = markedStops
            markedStops = nextMarkedStops
            nextMarkedStops = tmp
            markedCount = nextMarkedCount
            for (i in 0 until nextMarkedCount) {
                val s = markedStops[i]
                isNextMarked[s] = false
                isMarked[s] = true
            }
        }
        scratch.markedStops = markedStops
        scratch.nextMarkedStops = nextMarkedStops

        return roundItineraries
    }

    private fun reconstructForwardItinerary(
        graph: RaptorGraph,
        query: RouteQuery,
        round: Int,
        destStopIdx: Int,
        destAccess: AccessStop,
        destViaTransfer: Boolean,
        originAccessAtStop: Array<AccessStop?>,
        transitParent: Array<Array<ForwardTransitParent?>>,
        arrTransferParent: Array<Array<ForwardTransferParent?>>,
    ): Itinerary? {
        val reversedLegs = ArrayList<ItineraryLeg>(round * 2 + 2)
        var curStop = destStopIdx
        var curRound = round

        // Optional trailing egress WalkLeg (for CoordinatePlace or walkable nearby stop).
        var finalTransitEndSec: Int? = null
        var trailingTransfer: ForwardTransferParent? = null

        if (destViaTransfer) {
            val tr = arrTransferParent[curRound][curStop] ?: return null
            trailingTransfer = tr
            curStop = tr.fromStopIdx
        }

        while (curRound >= 1) {
            val tParent = transitParent[curRound][curStop] ?: return null
            val leg = buildTransitLeg(
                graph = graph,
                patternIdx = tParent.patternIdx,
                tripIdx = tParent.tripIdx,
                boardPos = tParent.boardPos,
                alightPos = tParent.alightPos,
            )

            if (finalTransitEndSec == null) {
                finalTransitEndSec = leg.endTimeSec
                if (trailingTransfer != null) {
                    val fromStop = graph.stops[trailingTransfer.fromStopIdx]
                    val toStop = graph.stops[destStopIdx]
                    val trEnd = leg.endTimeSec + trailingTransfer.walkSec
                    if (destAccess.needsWalkLeg && destAccess.walkSec > 0) {
                        reversedLegs.add(
                            ItineraryLeg.WalkLeg(
                                fromName = toStop.stopName,
                                fromLat = toStop.lat,
                                fromLon = toStop.lon,
                                toName = destAccess.placeName,
                                toLat = destAccess.placeLat,
                                toLon = destAccess.placeLon,
                                distanceMeters = destAccess.walkMeters,
                                startTimeSec = trEnd,
                                endTimeSec = trEnd + destAccess.walkSec,
                            )
                        )
                    }
                    reversedLegs.add(
                        ItineraryLeg.TransferLeg(
                            fromStopId = fromStop.stopId,
                            toStopId = toStop.stopId,
                            distanceMeters = trailingTransfer.distanceMeters,
                            startTimeSec = leg.endTimeSec,
                            endTimeSec = trEnd,
                            fromStopName = fromStop.stopName,
                            toStopName = toStop.stopName,
                            fromLat = fromStop.lat,
                            fromLon = fromStop.lon,
                            toLat = toStop.lat,
                            toLon = toStop.lon,
                            waitDurationSec = 0,
                            isSameStation = trailingTransfer.isSameStation,
                        )
                    )
                } else if (destAccess.needsWalkLeg && destAccess.walkSec > 0) {
                    val alightStop = graph.stops[curStop]
                    reversedLegs.add(
                        ItineraryLeg.WalkLeg(
                            fromName = alightStop.stopName,
                            fromLat = alightStop.lat,
                            fromLon = alightStop.lon,
                            toName = destAccess.placeName,
                            toLat = destAccess.placeLat,
                            toLon = destAccess.placeLon,
                            distanceMeters = destAccess.walkMeters,
                            startTimeSec = leg.endTimeSec,
                            endTimeSec = leg.endTimeSec + destAccess.walkSec,
                        )
                    )
                }
            }

            reversedLegs.add(leg)

            if (curRound > 1) {
                val transfer = tParent.viaTransferFromRoundPrev
                if (transfer != null) {
                    val prevTransit = transitParent[curRound - 1][transfer.fromStopIdx] ?: return null
                    val fromStop = graph.stops[transfer.fromStopIdx]
                    val toStop = graph.stops[tParent.boardStopIdx]
                    val trStart = prevTransit.alightTimeSec
                    val trEnd = trStart + transfer.walkSec
                    val waitSec = (leg.startTimeSec - trEnd).coerceAtLeast(0)
                    reversedLegs.add(
                        ItineraryLeg.TransferLeg(
                            fromStopId = fromStop.stopId,
                            toStopId = toStop.stopId,
                            distanceMeters = transfer.distanceMeters,
                            startTimeSec = trStart,
                            endTimeSec = trEnd,
                            fromStopName = fromStop.stopName,
                            toStopName = toStop.stopName,
                            fromLat = fromStop.lat,
                            fromLon = fromStop.lon,
                            toLat = toStop.lat,
                            toLon = toStop.lon,
                            waitDurationSec = waitSec,
                            transferMarginSec = leg.startTimeSec - trEnd,
                            isSameStation = transfer.isSameStation,
                        )
                    )
                    curStop = transfer.fromStopIdx
                } else {
                    curStop = tParent.boardStopIdx
                }
            } else {
                // Round 1 -> Round 0 origin access walk (right-shifted to end right at first boarding!).
                val originAccess = originAccessAtStop[tParent.boardStopIdx]
                if (originAccess != null && originAccess.needsWalkLeg && originAccess.walkSec > 0) {
                    val boardStop = graph.stops[tParent.boardStopIdx]
                    reversedLegs.add(
                        ItineraryLeg.WalkLeg(
                            fromName = originAccess.placeName,
                            fromLat = originAccess.placeLat,
                            fromLon = originAccess.placeLon,
                            toName = boardStop.stopName,
                            toLat = boardStop.lat,
                            toLon = boardStop.lon,
                            distanceMeters = originAccess.walkMeters,
                            startTimeSec = leg.startTimeSec - originAccess.walkSec,
                            endTimeSec = leg.startTimeSec,
                        )
                    )
                }
            }
            curRound--
        }

        val orderedLegs = reversedLegs.asReversed()
        return finalizeItinerary(orderedLegs, graph, query)
    }

    // -------------------------------------------------------------------------
    // Multi-Arrival Window Sweep (Reverse-RAPTOR for isArriveBy = true)
    // -------------------------------------------------------------------------

    private class ReverseRaptorScratch(
        stopCount: Int,
        patternCount: Int,
        val maxRounds: Int,
    ) {
        val tauTransitDep = Array(maxRounds + 1) { IntArray(stopCount) }
        val tauDep = Array(maxRounds + 1) { IntArray(stopCount) }
        val tauAlightBy = Array(maxRounds + 1) { IntArray(stopCount) }
        val bestDep = IntArray(stopCount)
        val bestAlightBy = IntArray(stopCount)
        val destAccessAtStop = arrayOfNulls<AccessStop>(stopCount)
        val transitParent = Array(maxRounds + 1) { arrayOfNulls<BackwardTransitParent>(stopCount) }
        val depTransferParent = Array(maxRounds + 1) { arrayOfNulls<BackwardTransferParent>(stopCount) }
        val alightTransferParent = Array(maxRounds + 1) { arrayOfNulls<BackwardTransferParent>(stopCount) }
        var markedStops = IntArray(stopCount)
        val isMarked = BooleanArray(stopCount)
        val patternMaxPos = IntArray(patternCount) { -1 }
        val touchedPatterns = IntArray(patternCount)
        val transitMarkedStops = IntArray(stopCount)
        val isTransitMarked = BooleanArray(stopCount)
        var nextMarkedStops = IntArray(stopCount)
        val isNextMarked = BooleanArray(stopCount)

        fun resetForSweep() {
            for (r in 0..maxRounds) {
                Arrays.fill(tauTransitDep[r], NEG_INF)
                Arrays.fill(tauDep[r], NEG_INF)
                Arrays.fill(tauAlightBy[r], NEG_INF)
                Arrays.fill(transitParent[r], null)
                Arrays.fill(depTransferParent[r], null)
                Arrays.fill(alightTransferParent[r], null)
            }
            Arrays.fill(bestDep, NEG_INF)
            Arrays.fill(bestAlightBy, NEG_INF)
            Arrays.fill(destAccessAtStop, null)
            Arrays.fill(isMarked, false)
            Arrays.fill(isTransitMarked, false)
            Arrays.fill(isNextMarked, false)
        }
    }

    private fun planArriveBy(
        graph: RaptorGraph,
        query: RouteQuery,
        prefs: RoutingPreferences,
        originStops: List<AccessStop>,
        destStops: List<AccessStop>,
        maxResults: Int,
    ): List<Itinerary> {
        val stopCount = graph.stopCount
        val maxRounds = prefs.maxTransfers.coerceIn(0, 8) + 1
        val originAccessAtStop = arrayOfNulls<AccessStop>(stopCount)
        val originStopIndices = IntArray(originStops.size)
        for (i in originStops.indices) {
            val o = originStops[i]
            originAccessAtStop[o.stopIdx] = o
            originStopIndices[i] = o.stopIdx
        }

        val scratch = ReverseRaptorScratch(stopCount, graph.patternCount, maxRounds)
        val collected = ArrayList<Itinerary>(maxResults * 3)
        val seenSignatures = HashSet<String>()
        val earliestTargetHorizon = (query.departureTimeSec - MAX_DEPARTURE_WINDOW_SEC).coerceAtLeast(-GtfsDaySec)
        val maxSweeps = (maxResults * 2 + 4).coerceIn(8, 16)

        var currentTargetArrSec = query.departureTimeSec
        var sweeps = 0
        var consecutiveEmptySweeps = 0

        while (sweeps < maxSweeps && currentTargetArrSec >= earliestTargetHorizon) {
            sweeps++
            val batch = runReverseRaptorOnce(
                graph = graph,
                query = query,
                prefs = prefs,
                originAccessAtStop = originAccessAtStop,
                originStopIndices = originStopIndices,
                destStops = destStops,
                targetArrivalSec = currentTargetArrSec,
                scratch = scratch,
            )
            if (batch.isEmpty()) break

            var latestArrivalInBatch = NEG_INF
            var latestNewArrival = NEG_INF
            var addedInSweep = 0
            for (itinerary in batch) {
                if (itinerary.arrivalTimeSec <= query.departureTimeSec) {
                    if (itinerary.arrivalTimeSec > latestArrivalInBatch) {
                        latestArrivalInBatch = itinerary.arrivalTimeSec
                    }
                    val sig = itinerarySignature(itinerary)
                    if (seenSignatures.add(sig)) {
                        collected.add(itinerary)
                        addedInSweep++
                        if (itinerary.arrivalTimeSec > latestNewArrival) {
                            latestNewArrival = itinerary.arrivalTimeSec
                        }
                    }
                }
            }
            if (latestArrivalInBatch == NEG_INF) break

            if (addedInSweep == 0) {
                consecutiveEmptySweeps++
            } else {
                consecutiveEmptySweeps = 0
            }

            val paretoNow = pruneParetoDominated(collected)
            if (paretoNow.size >= maxResults && (sweeps >= maxResults || consecutiveEmptySweeps >= 2)) {
                break
            }

            val minStep = if (addedInSweep == 0) 60 else 1
            val anchorArr = if (latestNewArrival != NEG_INF) latestNewArrival else latestArrivalInBatch
            val nextTarget = minOf(currentTargetArrSec - minStep, anchorArr - 1)
            if (nextTarget >= currentTargetArrSec) break
            currentTargetArrSec = nextTarget
        }

        return pruneParetoDominated(collected)
            .sortedWith(
                compareByDescending<Itinerary> { it.departureTimeSec }
                    .thenBy { it.arrivalTimeSec }
                    .thenBy { it.transferCount }
                    .thenBy { it.totalWalkMeters }
            )
            .take(maxResults)
    }

    // -------------------------------------------------------------------------
    // Single Reverse-RAPTOR Execution (Arrive-By)
    // -------------------------------------------------------------------------

    private class BackwardTransitParent(
        val patternIdx: Int,
        val tripIdx: Int,
        val boardPos: Int,
        val alightPos: Int,
        val boardTimeSec: Int,
        val alightTimeSec: Int,
        val alightStopIdx: Int,
        val viaTransferToRoundPrev: BackwardTransferParent?,
    )

    private class BackwardTransferParent(
        val toStopIdx: Int,
        val walkSec: Int,
        val distanceMeters: Int,
        val isSameStation: Boolean,
    )

    private fun runReverseRaptorOnce(
        graph: RaptorGraph,
        query: RouteQuery,
        prefs: RoutingPreferences,
        originAccessAtStop: Array<AccessStop?>,
        originStopIndices: IntArray,
        destStops: List<AccessStop>,
        targetArrivalSec: Int,
        scratch: ReverseRaptorScratch,
    ): List<Itinerary> {
        val maxRounds = scratch.maxRounds
        scratch.resetForSweep()

        val tauTransitDep = scratch.tauTransitDep
        val tauDep = scratch.tauDep
        val tauAlightBy = scratch.tauAlightBy
        val bestDep = scratch.bestDep
        val bestAlightBy = scratch.bestAlightBy
        val destAccessAtStop = scratch.destAccessAtStop
        val transitParent = scratch.transitParent
        val depTransferParent = scratch.depTransferParent
        val alightTransferParent = scratch.alightTransferParent

        var markedStops = scratch.markedStops
        var markedCount = 0
        val isMarked = scratch.isMarked

        // Round 0: seed destination stop set backwards from targetArrivalSec.
        for (d in destStops) {
            val latest = targetArrivalSec - d.walkSec
            if (latest > tauDep[0][d.stopIdx]) {
                tauDep[0][d.stopIdx] = latest
                tauAlightBy[0][d.stopIdx] = latest
                bestDep[d.stopIdx] = latest
                bestAlightBy[d.stopIdx] = latest
                destAccessAtStop[d.stopIdx] = d
                if (!isMarked[d.stopIdx]) {
                    isMarked[d.stopIdx] = true
                    markedStops[markedCount++] = d.stopIdx
                }
            }
        }

        val patternMaxPos = scratch.patternMaxPos
        val touchedPatterns = scratch.touchedPatterns
        val transitMarkedStops = scratch.transitMarkedStops
        val isTransitMarked = scratch.isTransitMarked
        var nextMarkedStops = scratch.nextMarkedStops
        val isNextMarked = scratch.isNextMarked

        var bestOriginDeparture = NEG_INF
        val roundItineraries = ArrayList<Itinerary>(maxRounds)
        val rev = graph.reverseFootpaths

        for (k in 1..maxRounds) {
            if (markedCount == 0) break

            // 1. Accumulate patterns serving marked stops, tracking maximum stop position per pattern.
            var touchedCount = 0
            for (mi in 0 until markedCount) {
                val s = markedStops[mi]
                isMarked[s] = false
                val start = graph.stopToPatternOffsets[s]
                val end = graph.stopToPatternOffsets[s + 1]
                for (idx in start until end) {
                    val p = graph.stopToPatternIds[idx]
                    val pos = graph.stopToPatternPos[idx]
                    if (!prefs.isRouteTypeAllowed(graph.patterns[p].route.routeType)) continue
                    if (pos > patternMaxPos[p]) {
                        if (patternMaxPos[p] == -1) {
                            touchedPatterns[touchedCount++] = p
                        }
                        patternMaxPos[p] = pos
                    }
                }
            }

            // 2. Scan each touched pattern backwards from maxPos down to 0.
            var transitMarkedCount = 0
            val prevAlightBy = tauAlightBy[k - 1]
            val prevAlightTransfer = alightTransferParent[k - 1]
            val curTransitDep = tauTransitDep[k]
            val curDep = tauDep[k]
            val curAlightBy = tauAlightBy[k]
            val curTransitParent = transitParent[k]
            val curDepTransfer = depTransferParent[k]
            val curAlightTransfer = alightTransferParent[k]

            for (ti in 0 until touchedCount) {
                val p = touchedPatterns[ti]
                val startPos = patternMaxPos[p]
                patternMaxPos[p] = -1

                val pattern = graph.patterns[p]
                val seq = pattern.stopIndices

                var activeTrip = -1
                var alightPos = -1
                var alightStop = -1
                var alightTime = NEG_INF
                var alightViaTransfer: BackwardTransferParent? = null

                for (pos in startPos downTo 0) {
                    val s = seq[pos]

                    // 2a. Can we board activeTrip at stop s?
                    if (activeTrip != -1 && pattern.isPickupAllowed(activeTrip, pos)) {
                        val depTime = pattern.departureSec(activeTrip, pos)
                        if (depTime > bestOriginDeparture) {
                            val sameStopMin = maxOf(
                                prefs.minTransferTimeSec,
                                graph.sameStopExplicitMinSec[s].coerceAtLeast(0),
                            )
                            val prevMustAlightBy = depTime - sameStopMin
                            val improvedDep = depTime > bestDep[s]
                            val improvedAlight = prevMustAlightBy > bestAlightBy[s]

                            if (improvedDep || improvedAlight) {
                                if (improvedDep) {
                                    bestDep[s] = depTime
                                    curTransitDep[s] = depTime
                                    curDep[s] = depTime
                                    curDepTransfer[s] = null
                                    curTransitParent[s] = BackwardTransitParent(
                                        patternIdx = p,
                                        tripIdx = activeTrip,
                                        boardPos = pos,
                                        alightPos = alightPos,
                                        boardTimeSec = depTime,
                                        alightTimeSec = alightTime,
                                        alightStopIdx = alightStop,
                                        viaTransferToRoundPrev = alightViaTransfer,
                                    )
                                }
                                if (improvedAlight) {
                                    bestAlightBy[s] = prevMustAlightBy
                                    curAlightBy[s] = prevMustAlightBy
                                    curAlightTransfer[s] = null
                                    if (curTransitParent[s] == null) {
                                        curTransitDep[s] = depTime
                                        curTransitParent[s] = BackwardTransitParent(
                                            patternIdx = p,
                                            tripIdx = activeTrip,
                                            boardPos = pos,
                                            alightPos = alightPos,
                                            boardTimeSec = depTime,
                                            alightTimeSec = alightTime,
                                            alightStopIdx = alightStop,
                                            viaTransferToRoundPrev = alightViaTransfer,
                                        )
                                    }
                                }
                                if (!isTransitMarked[s]) {
                                    isTransitMarked[s] = true
                                    transitMarkedStops[transitMarkedCount++] = s
                                }

                                val orig = originAccessAtStop[s]
                                if (orig != null) {
                                    val totalDep = depTime - orig.walkSec
                                    if (totalDep > bestOriginDeparture) {
                                        bestOriginDeparture = totalDep
                                    }
                                }
                            }
                        }
                    }

                    // 2b. Can we switch to a later trip alighting at stop s <= prevAlightBy[s]?
                    val latestAllowed = prevAlightBy[s]
                    if (latestAllowed > NEG_INF && pos > 0) {
                        val canPotentiallyImprove = activeTrip == -1 ||
                            !pattern.isFifo ||
                            latestAllowed >= pattern.arrivalSec(activeTrip, pos)
                        if (canPotentiallyImprove) {
                            val lowerExcl = if (activeTrip != -1 && pattern.isFifo) activeTrip else -1
                            val candidate = pattern.findLatestCatchableTrip(
                                stopPos = pos,
                                latestAlightSec = latestAllowed,
                                wheelchairOnly = prefs.wheelchairOnly,
                                minTripExclusive = lowerExcl,
                            )
                            if (candidate != -1) {
                                val candArr = pattern.arrivalSec(candidate, pos)
                                val better = activeTrip == -1 ||
                                    (pattern.isFifo && candidate > activeTrip) ||
                                    candArr > pattern.arrivalSec(activeTrip, pos)
                                if (better) {
                                    activeTrip = candidate
                                    alightPos = pos
                                    alightStop = s
                                    alightTime = candArr
                                    alightViaTransfer = prevAlightTransfer[s]
                                }
                            }
                        }
                    }
                }
            }

            // 3. Expand reverse footpaths (u -> v where v was boarded in round k).
            var nextMarkedCount = 0
            for (ti in 0 until transitMarkedCount) {
                val v = transitMarkedStops[ti]
                isTransitMarked[v] = false

                if (curAlightBy[v] > NEG_INF && !isNextMarked[v]) {
                    isNextMarked[v] = true
                    nextMarkedStops[nextMarkedCount++] = v
                }

                val boardTime = curTransitDep[v]
                if (boardTime <= NEG_INF) continue

                val eStart = rev.offsets[v]
                val eEnd = rev.offsets[v + 1]
                for (e in eStart until eEnd) {
                    val u = rev.neighborStops[e]
                    val dist = rev.distanceMeters[e]
                    val sameStation = rev.isSameStation(e)
                    val explicit = rev.isExplicitTransfer(e)
                    if (!sameStation && !explicit && dist > prefs.maxWalkDistanceMeters) continue

                    val walkSec = computeTransferWalkSec(
                        distMeters = dist,
                        sameStation = sameStation,
                        explicitMinSec = rev.explicitMinTransferSec[e],
                        walkSpeedMps = prefs.walkSpeedMps,
                    )
                    val depFromU = boardTime - walkSec
                    if (depFromU <= bestOriginDeparture) continue

                    val explicitMin = rev.explicitMinTransferSec[e].coerceAtLeast(0)
                    val requiredTransferSec = maxOf(
                        prefs.minTransferTimeSec,
                        explicitMin,
                        walkSec + minOf(prefs.minTransferTimeSec, 60),
                    )
                    val mustAlightAtUBy = boardTime - requiredTransferSec

                    val improvedDep = depFromU > bestDep[u]
                    val improvedAlight = mustAlightAtUBy > bestAlightBy[u]

                    if (improvedDep || improvedAlight) {
                        val trLabel = BackwardTransferParent(
                            toStopIdx = v,
                            walkSec = walkSec,
                            distanceMeters = dist,
                            isSameStation = sameStation,
                        )
                        if (improvedDep) {
                            bestDep[u] = depFromU
                            curDep[u] = depFromU
                            curDepTransfer[u] = trLabel
                            val orig = originAccessAtStop[u]
                            if (orig != null && !orig.needsWalkLeg) {
                                val totalDep = depFromU - orig.walkSec
                                if (totalDep > bestOriginDeparture) {
                                    bestOriginDeparture = totalDep
                                }
                            }
                        }
                        if (improvedAlight) {
                            bestAlightBy[u] = mustAlightAtUBy
                            curAlightBy[u] = mustAlightAtUBy
                            curAlightTransfer[u] = trLabel
                            if (!isNextMarked[u]) {
                                isNextMarked[u] = true
                                nextMarkedStops[nextMarkedCount++] = u
                            }
                        }
                    }
                }
            }

            // 4. Find latest-departing origin stop reached in round k.
            var bestOrigStopIdx = -1
            var bestRoundDep = NEG_INF
            var bestRoundViaTransfer = false

            for (oi in originStopIndices.indices) {
                val oIdx = originStopIndices[oi]
                val orig = originAccessAtStop[oIdx] ?: continue
                val directDep = curTransitDep[oIdx]
                if (directDep > NEG_INF) {
                    val totalDep = directDep - orig.walkSec
                    if (totalDep > bestRoundDep) {
                        bestRoundDep = totalDep
                        bestOrigStopIdx = oIdx
                        bestRoundViaTransfer = false
                    }
                }
                if (!orig.needsWalkLeg && curDepTransfer[oIdx] != null && curDep[oIdx] > NEG_INF) {
                    val totalDep = curDep[oIdx] - orig.walkSec
                    if (totalDep > bestRoundDep) {
                        bestRoundDep = totalDep
                        bestOrigStopIdx = oIdx
                        bestRoundViaTransfer = true
                    }
                }
            }

            if (bestOrigStopIdx != -1) {
                reconstructBackwardItinerary(
                    graph = graph,
                    query = query,
                    round = k,
                    originStopIdx = bestOrigStopIdx,
                    originAccess = checkNotNull(originAccessAtStop[bestOrigStopIdx]) { "best origin stop $bestOrigStopIdx has no access leg" },
                    originViaTransfer = bestRoundViaTransfer,
                    destAccessAtStop = destAccessAtStop,
                    transitParent = transitParent,
                    depTransferParent = depTransferParent,
                )?.let { roundItineraries.add(it) }
            }

            val tmp = markedStops
            markedStops = nextMarkedStops
            nextMarkedStops = tmp
            markedCount = nextMarkedCount
            for (i in 0 until nextMarkedCount) {
                val s = markedStops[i]
                isNextMarked[s] = false
                isMarked[s] = true
            }
        }
        scratch.markedStops = markedStops
        scratch.nextMarkedStops = nextMarkedStops

        return roundItineraries
    }

    private fun reconstructBackwardItinerary(
        graph: RaptorGraph,
        query: RouteQuery,
        round: Int,
        originStopIdx: Int,
        originAccess: AccessStop,
        originViaTransfer: Boolean,
        destAccessAtStop: Array<AccessStop?>,
        transitParent: Array<Array<BackwardTransitParent?>>,
        depTransferParent: Array<Array<BackwardTransferParent?>>,
    ): Itinerary? {
        val legs = ArrayList<ItineraryLeg>(round * 2 + 2)
        var curStop = originStopIdx
        var curRound = round
        var leadingTransfer: BackwardTransferParent? = null

        if (originViaTransfer) {
            val tr = depTransferParent[curRound][curStop] ?: return null
            leadingTransfer = tr
            curStop = tr.toStopIdx
        }

        var isFirstTransit = true
        while (curRound >= 1) {
            val tParent = transitParent[curRound][curStop] ?: return null
            val leg = buildTransitLeg(
                graph = graph,
                patternIdx = tParent.patternIdx,
                tripIdx = tParent.tripIdx,
                boardPos = tParent.boardPos,
                alightPos = tParent.alightPos,
            )

            if (isFirstTransit) {
                isFirstTransit = false
                if (leadingTransfer != null) {
                    val fromStop = graph.stops[originStopIdx]
                    val toStop = graph.stops[leadingTransfer.toStopIdx]
                    val trEnd = leg.startTimeSec
                    val trStart = trEnd - leadingTransfer.walkSec
                    if (originAccess.needsWalkLeg && originAccess.walkSec > 0) {
                        legs.add(
                            ItineraryLeg.WalkLeg(
                                fromName = originAccess.placeName,
                                fromLat = originAccess.placeLat,
                                fromLon = originAccess.placeLon,
                                toName = fromStop.stopName,
                                toLat = fromStop.lat,
                                toLon = fromStop.lon,
                                distanceMeters = originAccess.walkMeters,
                                startTimeSec = trStart - originAccess.walkSec,
                                endTimeSec = trStart,
                            )
                        )
                    }
                    legs.add(
                        ItineraryLeg.TransferLeg(
                            fromStopId = fromStop.stopId,
                            toStopId = toStop.stopId,
                            distanceMeters = leadingTransfer.distanceMeters,
                            startTimeSec = trStart,
                            endTimeSec = trEnd,
                            fromStopName = fromStop.stopName,
                            toStopName = toStop.stopName,
                            fromLat = fromStop.lat,
                            fromLon = fromStop.lon,
                            toLat = toStop.lat,
                            toLon = toStop.lon,
                            waitDurationSec = 0,
                            isSameStation = leadingTransfer.isSameStation,
                        )
                    )
                } else if (originAccess.needsWalkLeg && originAccess.walkSec > 0) {
                    val boardStop = graph.stops[curStop]
                    legs.add(
                        ItineraryLeg.WalkLeg(
                            fromName = originAccess.placeName,
                            fromLat = originAccess.placeLat,
                            fromLon = originAccess.placeLon,
                            toName = boardStop.stopName,
                            toLat = boardStop.lat,
                            toLon = boardStop.lon,
                            distanceMeters = originAccess.walkMeters,
                            startTimeSec = leg.startTimeSec - originAccess.walkSec,
                            endTimeSec = leg.startTimeSec,
                        )
                    )
                }
            }

            legs.add(leg)

            if (curRound > 1) {
                val transfer = tParent.viaTransferToRoundPrev
                if (transfer != null) {
                    val nextTransit = transitParent[curRound - 1][transfer.toStopIdx] ?: return null
                    val fromStop = graph.stops[tParent.alightStopIdx]
                    val toStop = graph.stops[transfer.toStopIdx]
                    val trStart = leg.endTimeSec
                    val trEnd = trStart + transfer.walkSec
                    val waitSec = (nextTransit.boardTimeSec - trEnd).coerceAtLeast(0)
                    legs.add(
                        ItineraryLeg.TransferLeg(
                            fromStopId = fromStop.stopId,
                            toStopId = toStop.stopId,
                            distanceMeters = transfer.distanceMeters,
                            startTimeSec = trStart,
                            endTimeSec = trEnd,
                            fromStopName = fromStop.stopName,
                            toStopName = toStop.stopName,
                            fromLat = fromStop.lat,
                            fromLon = fromStop.lon,
                            toLat = toStop.lat,
                            toLon = toStop.lon,
                            waitDurationSec = waitSec,
                            transferMarginSec = nextTransit.boardTimeSec - trEnd,
                            isSameStation = transfer.isSameStation,
                        )
                    )
                    curStop = transfer.toStopIdx
                } else {
                    curStop = tParent.alightStopIdx
                }
            } else {
                val destAccess = destAccessAtStop[tParent.alightStopIdx]
                if (destAccess != null && destAccess.needsWalkLeg && destAccess.walkSec > 0) {
                    val alightStop = graph.stops[tParent.alightStopIdx]
                    legs.add(
                        ItineraryLeg.WalkLeg(
                            fromName = alightStop.stopName,
                            fromLat = alightStop.lat,
                            fromLon = alightStop.lon,
                            toName = destAccess.placeName,
                            toLat = destAccess.placeLat,
                            toLon = destAccess.placeLon,
                            distanceMeters = destAccess.walkMeters,
                            startTimeSec = leg.endTimeSec,
                            endTimeSec = leg.endTimeSec + destAccess.walkSec,
                        )
                    )
                }
            }
            curRound--
        }

        return finalizeItinerary(legs, graph, query)
    }

    // -------------------------------------------------------------------------
    // Itinerary Enrichment & Pareto Pruning
    // -------------------------------------------------------------------------

    private fun buildTransitLeg(
        graph: RaptorGraph,
        patternIdx: Int,
        tripIdx: Int,
        boardPos: Int,
        alightPos: Int,
    ): ItineraryLeg.TransitLeg {
        val pattern = graph.patterns[patternIdx]
        val meta = pattern.trips[tripIdx]
        val route = pattern.route
        val fromStop = graph.stops[pattern.stopIndices[boardPos]]
        val toStop = graph.stops[pattern.stopIndices[alightPos]]
        val startSec = pattern.departureSec(tripIdx, boardPos)
        val endSec = pattern.arrivalSec(tripIdx, alightPos)

        val intermediateCount = (alightPos - boardPos - 1).coerceAtLeast(0)
        val intermediates = if (intermediateCount > 0) {
            ArrayList<IntermediateStop>(intermediateCount).apply {
                for (pos in (boardPos + 1) until alightPos) {
                    val s = graph.stops[pattern.stopIndices[pos]]
                    add(
                        IntermediateStop(
                            stopId = s.stopId,
                            stopName = s.stopName,
                            lat = s.lat,
                            lon = s.lon,
                            arrivalSec = pattern.arrivalSec(tripIdx, pos),
                            departureSec = pattern.departureSec(tripIdx, pos),
                            platformCode = s.platformCode,
                            zoneId = s.zoneId,
                        )
                    )
                }
            }
        } else {
            emptyList()
        }

        val polyline = ArrayList<GeoPoint>(intermediateCount + 2)
        if (GeoUtils.isValidCoordinate(fromStop.lat, fromStop.lon)) {
            polyline.add(GeoPoint(fromStop.lat, fromStop.lon))
        }
        for (mid in intermediates) {
            if (GeoUtils.isValidCoordinate(mid.lat, mid.lon)) {
                polyline.add(GeoPoint(mid.lat, mid.lon))
            }
        }
        if (GeoUtils.isValidCoordinate(toStop.lat, toStop.lon)) {
            polyline.add(GeoPoint(toStop.lat, toStop.lon))
        }

        return ItineraryLeg.TransitLeg(
            tripId = meta.tripId,
            routeId = route.routeId,
            routeShortName = route.shortName,
            routeType = route.routeType,
            routeColor = route.color,
            routeTextColor = route.textColor,
            headsign = meta.headsign,
            fromStopId = fromStop.stopId,
            fromStopName = fromStop.stopName,
            fromPlatformCode = fromStop.platformCode,
            toStopId = toStop.stopId,
            toStopName = toStop.stopName,
            toPlatformCode = toStop.platformCode,
            intermediateStopCount = intermediateCount,
            shapeId = meta.shapeId,
            startTimeSec = startSec,
            endTimeSec = endSec,
            fromLat = fromStop.lat,
            fromLon = fromStop.lon,
            toLat = toStop.lat,
            toLon = toStop.lon,
            fromZoneId = fromStop.zoneId,
            toZoneId = toStop.zoneId,
            intermediateStops = intermediates,
            wheelchairAccessible = meta.wheelchairAccessible,
            bikesAllowed = meta.bikesAllowed,
            scheduledStartTimeSec = startSec,
            scheduledEndTimeSec = endSec,
            delaySeconds = null,
            realtimeStatus = RealtimeTripStatus.SCHEDULED,
            transferRisk = TransferRisk.SAFE,
            transferMarginSec = null,
            polylineCoordinates = polyline,
        )
    }

    private fun finalizeItinerary(
        rawLegs: List<ItineraryLeg>,
        graph: RaptorGraph,
        query: RouteQuery,
    ): Itinerary? {
        if (rawLegs.isEmpty()) return null

        // Populate transferMarginSec on receiving TransitLegs for same-stop and walked transfers.
        val legs = rawLegs.toMutableList()
        val transitIndices = legs.indices.filter { legs[it] is ItineraryLeg.TransitLeg }
        if (transitIndices.isEmpty()) return null

        for (tPos in 0 until transitIndices.size - 1) {
            val prevIdx = transitIndices[tPos]
            val nextIdx = transitIndices[tPos + 1]
            val prevLeg = legs[prevIdx] as ItineraryLeg.TransitLeg
            val nextLeg = legs[nextIdx] as ItineraryLeg.TransitLeg
            val transferIdx = ((prevIdx + 1) until nextIdx).firstOrNull { legs[it] is ItineraryLeg.TransferLeg }
            val walkSec = if (transferIdx != null) legs[transferIdx].durationSec else 0
            val margin = (nextLeg.startTimeSec - prevLeg.endTimeSec) - walkSec
            legs[nextIdx] = nextLeg.copy(
                transferMarginSec = margin,
                transferRisk = TransferRisk.SAFE,
            )
            if (transferIdx != null) {
                val tr = legs[transferIdx] as ItineraryLeg.TransferLeg
                legs[transferIdx] = tr.copy(
                    waitDurationSec = margin.coerceAtLeast(0),
                    transferMarginSec = margin,
                    transferRisk = TransferRisk.SAFE,
                )
            }
        }

        val departureSec = legs.first().startTimeSec
        val arrivalSec = legs.last().endTimeSec
        val transferCount = (transitIndices.size - 1).coerceAtLeast(0)

        var totalWalkMeters = 0
        val zones = LinkedHashSet<String>()
        for (leg in legs) {
            when (leg) {
                is ItineraryLeg.WalkLeg -> totalWalkMeters += leg.distanceMeters
                is ItineraryLeg.TransferLeg -> totalWalkMeters += leg.distanceMeters
                is ItineraryLeg.TransitLeg -> {
                    leg.fromZoneId?.takeIf { it.isNotBlank() }?.let { zones.add(it) }
                    for (mid in leg.intermediateStops) {
                        mid.zoneId?.takeIf { it.isNotBlank() }?.let { zones.add(it) }
                    }
                    leg.toZoneId?.takeIf { it.isNotBlank() }?.let { zones.add(it) }
                }
            }
        }

        val (durations, segments, polyline) = computeTimelineSummary(legs, departureSec, arrivalSec)

        return Itinerary(
            legs = legs,
            departureTimeSec = departureSec,
            arrivalTimeSec = arrivalSec,
            totalWalkMeters = totalWalkMeters,
            transferCount = transferCount,
            source = source,
            serviceDateIso = query.serviceDate.toString(),
            timezone = graph.timezone.ifBlank { query.timezone },
            zoneIds = zones.toList(),
            totalWalkSec = durations[0],
            totalTransitSec = durations[1],
            totalWaitSec = durations[2],
            timelineSegments = segments,
            hasAtRiskTransfer = false,
            hasCanceledLeg = false,
            polylineCoordinates = polyline,
        )
    }

    private fun computeTransferWalkSec(
        distMeters: Int,
        sameStation: Boolean,
        explicitMinSec: Int,
        walkSpeedMps: Double,
    ): Int = when {
        sameStation -> {
            if (distMeters > 0) {
                GeoUtils.walkDurationSec(distMeters.toDouble(), walkSpeedMps).coerceIn(0, 60)
            } else {
                30
            }
        }
        distMeters > 0 -> GeoUtils.walkDurationSec(distMeters.toDouble(), walkSpeedMps)
        explicitMinSec >= 0 -> explicitMinSec.coerceAtMost(60)
        else -> 60
    }

    private fun itinerarySignature(itinerary: Itinerary): String = buildString {
        for (leg in itinerary.legs) {
            if (leg is ItineraryLeg.TransitLeg) {
                append(leg.tripId)
                append(':')
                append(leg.fromStopId)
                append("->")
                append(leg.toStopId)
                append('|')
            }
        }
    }

    /**
     * Retains only Pareto-optimal itineraries on `(departureTimeSec DESC, arrivalTimeSec ASC, transferCount ASC, totalWalkMeters ASC)`.
     * An itinerary `a` dominates `b` iff `a` leaves no earlier, arrives no later, uses no more transfers,
     * and is strictly better on at least one criterion (or equal on all three with strictly less walking).
     */
    private fun pruneParetoDominated(candidates: List<Itinerary>): List<Itinerary> {
        if (candidates.size <= 1) return candidates
        val result = ArrayList<Itinerary>(candidates.size)
        for (i in candidates.indices) {
            val b = candidates[i]
            var dominated = false
            for (j in candidates.indices) {
                if (i == j) continue
                val a = candidates[j]
                if (a.departureTimeSec >= b.departureTimeSec &&
                    a.arrivalTimeSec <= b.arrivalTimeSec &&
                    a.transferCount <= b.transferCount
                ) {
                    val strictlyBetter = a.departureTimeSec > b.departureTimeSec ||
                        a.arrivalTimeSec < b.arrivalTimeSec ||
                        a.transferCount < b.transferCount ||
                        (a.totalWalkMeters < b.totalWalkMeters) ||
                        (a.totalWalkMeters == b.totalWalkMeters && j < i)
                    if (strictlyBetter) {
                        dominated = true
                        break
                    }
                }
            }
            if (!dominated) {
                result.add(b)
            }
        }
        return result
    }

    private fun RoutingPreferences.sanitized(): RoutingPreferences = copy(
        maxTransfers = maxTransfers.coerceIn(0, 8),
        minTransferTimeSec = minTransferTimeSec.coerceAtLeast(0),
        maxWalkDistanceMeters = maxWalkDistanceMeters.coerceAtLeast(0),
        walkSpeedMps = walkSpeedMps.coerceIn(0.3, 3.0),
    )

    companion object {
        private const val INF = Int.MAX_VALUE / 4
        private const val NEG_INF = Int.MIN_VALUE / 4
        private const val GtfsDaySec = 86_400
        private const val MAX_DEPARTURE_WINDOW_SEC = 6 * 3600
        private const val CO_LOCATED_EQUIVALENT_STOP_RADIUS_M = 250.0
        private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
        private const val MAX_COORDINATE_ACCESS_STOPS = 24
    }
}
