package dev.spojka.transit.core.routing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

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
                    planArriveBy(graph, query, prefs, originStops, destStops, maxResults, source)
                } else {
                    planDepartAt(graph, query, prefs, originStops, destStops, maxResults, source)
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
}
