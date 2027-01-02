package dev.spojka.transit.feature.search

import androidx.compose.runtime.Immutable
import dev.spojka.transit.core.model.associateByTripId
import dev.spojka.transit.core.model.liveGpsCanceledTripIds
import dev.spojka.transit.core.model.liveGpsDelaysByTripId
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.GeoCoordinates
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.ItineraryLegShifter
import dev.spojka.transit.core.routing.RealtimeItineraryOverlay
import dev.spojka.transit.core.routing.RealtimeTripStatus
import dev.spojka.transit.core.routing.RouteQuery
import dev.spojka.transit.core.routing.RoutingResult
import dev.spojka.transit.core.routing.TransferRisk
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max

enum class LegShiftDirection {
    EARLIER,
    LATER,
}

@Immutable
data class LegShiftNotice(
    val legIndex: Int,
    val routeShortName: String,
    val direction: LegShiftDirection,
)

enum class ResultsEmptyReason {
    NO_ROUTE,
    SAME_STOP,
    REGION_NOT_INSTALLED,
    GENERIC_ERROR,
}

@Immutable
data class ConnectionResultsUiState(
    val query: RouteQuery? = null,
    val isLoading: Boolean = false,
    val isLoadingEarlier: Boolean = false,
    val isLoadingLater: Boolean = false,
    val hasMoreEarlier: Boolean = true,
    val hasMoreLater: Boolean = true,
    val itineraries: List<Itinerary> = emptyList(),
    val relevantAlerts: List<ServiceAlert> = emptyList(),
    val computeTimeMs: Long? = null,
    val errorMessage: String? = null,
    val emptyReason: ResultsEmptyReason? = null,
    val selectedItinerary: Itinerary? = null,
    val legCarouselOptions: Map<Int, List<ItineraryLeg.TransitLeg>> = emptyMap(),
    val shiftingLegIndex: Int? = null,
    val legShiftNotice: LegShiftNotice? = null,
    val isRoutePinned: Boolean = false,
    val liveVehicleStopsByTripId: Map<String, LiveVehicleStopInfo> = emptyMap(),
    val relevantElevatorOutages: List<ElevatorOutage> = emptyList(),
)

class ConnectionResultsViewModel(
    private val repository: SearchRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConnectionResultsUiState())
    val uiState: StateFlow<ConnectionResultsUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var realtimeOverlayJob: Job? = null
    private var earlierJob: Job? = null
    private var laterJob: Job? = null
    private var pinnedObserveJob: Job? = null
    private var liveStopsJob: Job? = null
    private var silentRealtimeRefreshJob: Job? = null
    private var elevatorOutagesJob: Job? = null
    private var shiftLegJob: Job? = null
    private var carouselPreloadJob: Job? = null
    private val carouselEdgeJobs = HashMap<String, Job>()
    private val exhaustedEarlierLegs = HashSet<Int>()
    private val exhaustedLaterLegs = HashSet<Int>()

    private var earliestAnchorDate: LocalDate? = null
    private var earliestAnchorSec: Int = 0
    private var latestAnchorDate: LocalDate? = null
    private var latestAnchorSec: Int = 0
    private var previousNonDirectMaxTransfers: Int = 3

    fun search(query: RouteQuery) {
        if (query.preferences.maxTransfers > 0) {
            previousNonDirectMaxTransfers = query.preferences.maxTransfers
        }
        searchInternal(query = query, excludeItineraryKey = null)
    }

    fun reverseDirection() {
        val base = _uiState.value.query ?: return
        searchInternal(
            query = base.copy(origin = base.destination, destination = base.origin),
            excludeItineraryKey = null,
        )
    }

    fun updateQueryDateTime(isArriveBy: Boolean, serviceDate: LocalDate, timeSec: Int) {
        val base = _uiState.value.query ?: return
        searchInternal(
            query = base.copy(
                serviceDate = serviceDate,
                departureTimeSec = timeSec.coerceIn(0, 86_399),
                isArriveBy = isArriveBy,
            ),
            excludeItineraryKey = null,
        )
    }

    fun shiftQueryTimeByMinutes(deltaMinutes: Int) {
        val base = _uiState.value.query ?: return
        val (newDate, newSec) = shiftDateTime(base.serviceDate, base.departureTimeSec, deltaMinutes * 60)
        searchInternal(
            query = base.copy(serviceDate = newDate, departureTimeSec = newSec),
            excludeItineraryKey = null,
        )
    }

    fun toggleDirectOnly() {
        val base = _uiState.value.query ?: return
        val currentMax = base.preferences.maxTransfers
        val newMax = if (currentMax == 0) {
            previousNonDirectMaxTransfers.coerceAtLeast(1)
        } else {
            previousNonDirectMaxTransfers = currentMax
            0
        }
        searchInternal(
            query = base.copy(preferences = base.preferences.copy(maxTransfers = newMax)),
            excludeItineraryKey = null,
        )
    }

    /**
     * 1-tap "Nájsť alternatívu" action triggered from an at-risk or canceled connection banner.
     * Runs a fresh forward search starting at `max(nowSec, itinerary.departureTimeSec + 60)`
     * and returns to the updated results list while excluding the disrupted departure.
     */
    fun findAlternativeFor(itinerary: Itinerary) {
        val baseQuery = _uiState.value.query ?: return
        val zone = runCatching { ZoneId.of(baseQuery.timezone) }.getOrElse { ZoneId.of("Europe/Prague") }
        val nowZdt = clock.instant().atZone(zone)
        val nowDate = nowZdt.toLocalDate()
        val nowSec = nowZdt.toLocalTime().toSecondOfDay()

        val itineraryDate = parseServiceDate(itinerary.serviceDateIso) ?: baseQuery.serviceDate
        val (depPlus60Date, depPlus60Sec) = normalizeDateAndSec(itineraryDate, itinerary.departureTimeSec + 60)

        val (targetDate, targetSec) = when {
            depPlus60Date.isAfter(nowDate) -> depPlus60Date to depPlus60Sec
            depPlus60Date.isBefore(nowDate) -> nowDate to nowSec
            else -> nowDate to max(nowSec, depPlus60Sec)
        }

        val altQuery = baseQuery.copy(
            serviceDate = targetDate,
            departureTimeSec = targetSec,
            isArriveBy = false,
        )
        searchInternal(query = altQuery, excludeItineraryKey = itineraryStableKey(itinerary))
    }

    /**
     * Mid-journey transfer rescue (DB Navigator style): when a transfer is at risk or missed due
     * to a delayed first leg, re-routes directly from that transfer stop at the delayed arrival
     * time to the original destination. Falls back to [findAlternativeFor] if no disrupted
     * transfer stop is found.
     */
    fun findAlternativeFromDisruptedTransfer(itinerary: Itinerary) {
        val baseQuery = _uiState.value.query ?: return
        val zone = runCatching { ZoneId.of(baseQuery.timezone) }.getOrElse { ZoneId.of("Europe/Prague") }
        val nowZdt = clock.instant().atZone(zone)
        val itineraryDate = parseServiceDate(itinerary.serviceDateIso) ?: baseQuery.serviceDate
        val rescueQuery = TransferRescueResolver.buildRescueQuery(
            baseQuery = baseQuery,
            itinerary = itinerary,
            serviceDate = itineraryDate,
            nowDate = nowZdt.toLocalDate(),
            nowSec = nowZdt.toLocalTime().toSecondOfDay(),
        )
        if (rescueQuery != null) {
            searchInternal(query = rescueQuery, excludeItineraryKey = null)
        } else {
            findAlternativeFor(itinerary)
        }
    }

    private fun searchInternal(
        query: RouteQuery,
        excludeItineraryKey: String?,
    ) {
        searchJob?.cancel()
        realtimeOverlayJob?.cancel()
        earlierJob?.cancel()
        laterJob?.cancel()
        liveStopsJob?.cancel()
        silentRealtimeRefreshJob?.cancel()
        elevatorOutagesJob?.cancel()
        observePinnedState(query)

        earliestAnchorDate = query.serviceDate
        earliestAnchorSec = query.departureTimeSec
        latestAnchorDate = query.serviceDate
        latestAnchorSec = query.departureTimeSec

        searchJob = viewModelScope.launch {
            _uiState.update { current ->
                ConnectionResultsUiState(
                    query = query,
                    isLoading = true,
                    isRoutePinned = if (current.query?.regionId == query.regionId &&
                        current.query.origin == query.origin &&
                        current.query.destination == query.destination
                    ) {
                        current.isRoutePinned
                    } else {
                        false
                    },
                )
            }

            when (val result = repository.planRoute(query)) {
                is RoutingResult.Success -> {
                    val filtered = if (excludeItineraryKey != null) {
                        result.itineraries.filterNot { itineraryStableKey(it) == excludeItineraryKey }
                    } else {
                        result.itineraries
                    }
                    val sorted = sortChronologically(deduplicateItineraries(filtered))
                    updateAnchorsFromList(sorted, query)

                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            itineraries = sorted,
                            computeTimeMs = result.computeTimeMs,
                            emptyReason = null,
                            hasMoreEarlier = true,
                            hasMoreLater = sorted.isNotEmpty(),
                        )
                    }

                    // Run live GTFS-RT delay/cancellation overlay in a separate non-blocking coroutine
                    // so weak mobile data (EDGE) never stalls offline RAPTOR results.
                    realtimeOverlayJob?.cancel()
                    realtimeOverlayJob = viewModelScope.launch {
                        overlayRealtimeForCurrentList(query)
                    }
                }

                is RoutingResult.NoRouteFound -> {
                    val reason = if (result.reason.contains("same stop", ignoreCase = true)) {
                        ResultsEmptyReason.SAME_STOP
                    } else {
                        ResultsEmptyReason.NO_ROUTE
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            itineraries = emptyList(),
                            // Keep null so ConnectionResultsScreen displays the localized SK/CS empty message
                            errorMessage = null,
                            emptyReason = reason,
                            hasMoreEarlier = true,
                            hasMoreLater = false,
                        )
                    }
                }

                is RoutingResult.RegionNotInstalled -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            itineraries = emptyList(),
                            errorMessage = null,
                            emptyReason = ResultsEmptyReason.REGION_NOT_INSTALLED,
                            hasMoreEarlier = false,
                            hasMoreLater = false,
                        )
                    }
                }

                is RoutingResult.Error -> {
                    val userFacingMessage = result.message.takeUnless {
                        it.isBlank() || it.equals("Routing failed unexpectedly", ignoreCase = true)
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            itineraries = emptyList(),
                            errorMessage = userFacingMessage,
                            emptyReason = ResultsEmptyReason.GENERIC_ERROR,
                            hasMoreEarlier = false,
                            hasMoreLater = false,
                        )
                    }
                }
            }
        }
    }

    fun togglePinCurrentRoute() {
        val state = _uiState.value
        val query = state.query ?: return
        val originSpec = PinnedRouteMapper.toPlaceSpec(query.origin)
        val destSpec = PinnedRouteMapper.toPlaceSpec(query.destination)

        viewModelScope.launch {
            if (state.isRoutePinned) {
                repository.unpinRoute(query.regionId, originSpec.id, destSpec.id)
            } else {
                val pinned = PinnedRouteMapper.toPinnedRoute(
                    regionId = query.regionId,
                    origin = query.origin,
                    destination = query.destination,
                )
                repository.pinRoute(pinned)
            }
        }
    }

    /**
     * Loads earlier connections and prepends unique results into the current list
     * (triggered by pulling down at the top of the results list).
     */
    fun loadEarlier() {
        val state = _uiState.value
        val baseQuery = state.query ?: return
        if (state.isLoading || state.isLoadingEarlier || !state.hasMoreEarlier) return

        val anchorDate = earliestAnchorDate ?: baseQuery.serviceDate
        val anchorSec = earliestAnchorSec
        val existingKeys = state.itineraries.mapTo(HashSet()) { itineraryStableKey(it) }

        earlierJob?.cancel()
        earlierJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingEarlier = true) }

            val stepBackWindows = intArrayOf(35 * 60, 90 * 60)
            var foundNew = emptyList<Itinerary>()
            var lastTriedDate = anchorDate
            var lastTriedSec = anchorSec

            for (stepBack in stepBackWindows) {
                val (targetDate, targetSec) = shiftDateTime(anchorDate, anchorSec, -stepBack)
                lastTriedDate = targetDate
                lastTriedSec = targetSec
                val earlierQuery = baseQuery.copy(
                    serviceDate = targetDate,
                    departureTimeSec = targetSec,
                    isArriveBy = false,
                )
                val res = repository.planRoute(earlierQuery)
                if (res is RoutingResult.Success) {
                    val fresh = res.itineraries.filter { cand ->
                        itineraryStableKey(cand) !in existingKeys &&
                            compareDateAndTime(cand, anchorDate, anchorSec) <= 0
                    }
                    if (fresh.isNotEmpty()) {
                        foundNew = fresh
                        break
                    }
                }
            }

            if (foundNew.isEmpty()) {
                earliestAnchorDate = lastTriedDate
                earliestAnchorSec = lastTriedSec
                _uiState.update {
                    it.copy(
                        isLoadingEarlier = false,
                        hasMoreEarlier = false,
                    )
                }
                return@launch
            }

            // Emit offline RAPTOR results immediately; never block on live network overlay
            _uiState.update { current ->
                val merged = sortChronologically(deduplicateItineraries(foundNew + current.itineraries))
                updateAnchorsFromList(merged, baseQuery)
                current.copy(
                    isLoadingEarlier = false,
                    itineraries = merged,
                    hasMoreEarlier = true,
                    errorMessage = null,
                )
            }

            viewModelScope.launch {
                overlayRealtimeForBatch(baseQuery, foundNew)
            }
        }
    }

    /**
     * Loads later connections and appends unique results to the bottom of the current list
     * (triggered automatically by infinite scroll near the end of the list).
     */
    fun loadLater() {
        val state = _uiState.value
        val baseQuery = state.query ?: return
        if (state.isLoading || state.isLoadingLater || !state.hasMoreLater) return

        val anchorDate = latestAnchorDate ?: baseQuery.serviceDate
        val anchorSec = latestAnchorSec
        val existingKeys = state.itineraries.mapTo(HashSet()) { itineraryStableKey(it) }

        laterJob?.cancel()
        laterJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingLater = true) }

            val stepForwardOffsets = intArrayOf(60, 45 * 60)
            var foundNew = emptyList<Itinerary>()
            var lastTriedDate = anchorDate
            var lastTriedSec = anchorSec

            for (offsetSec in stepForwardOffsets) {
                val (targetDate, targetSec) = shiftDateTime(anchorDate, anchorSec, offsetSec)
                lastTriedDate = targetDate
                lastTriedSec = targetSec
                val laterQuery = baseQuery.copy(
                    serviceDate = targetDate,
                    departureTimeSec = targetSec,
                    isArriveBy = false,
                )
                val res = repository.planRoute(laterQuery)
                if (res is RoutingResult.Success) {
                    val fresh = res.itineraries.filter { cand ->
                        itineraryStableKey(cand) !in existingKeys
                    }
                    if (fresh.isNotEmpty()) {
                        foundNew = fresh
                        break
                    }
                }
            }

            if (foundNew.isEmpty()) {
                latestAnchorDate = lastTriedDate
                latestAnchorSec = lastTriedSec
                _uiState.update {
                    it.copy(
                        isLoadingLater = false,
                        hasMoreLater = false,
                    )
                }
                return@launch
            }

            // Emit offline RAPTOR results immediately; never block on live network overlay
            _uiState.update { current ->
                val merged = sortChronologically(deduplicateItineraries(current.itineraries + foundNew))
                updateAnchorsFromList(merged, baseQuery)
                current.copy(
                    isLoadingLater = false,
                    itineraries = merged,
                    hasMoreLater = true,
                    errorMessage = null,
                )
            }

            viewModelScope.launch {
                overlayRealtimeForBatch(baseQuery, foundNew)
            }
        }
    }

    fun selectItinerary(itinerary: Itinerary) {
        shiftLegJob?.cancel()
        carouselPreloadJob?.cancel()
        carouselEdgeJobs.values.forEach { it.cancel() }
        carouselEdgeJobs.clear()
        exhaustedEarlierLegs.clear()
        exhaustedLaterLegs.clear()

        val initialCarousel = itinerary.legs.mapIndexedNotNull { idx, leg ->
            if (leg is ItineraryLeg.TransitLeg) idx to listOf(leg) else null
        }.toMap()

        _uiState.update {
            it.copy(
                selectedItinerary = itinerary,
                legCarouselOptions = initialCarousel,
                shiftingLegIndex = null,
                legShiftNotice = null,
                liveVehicleStopsByTripId = emptyMap(),
                relevantElevatorOutages = emptyList(),
            )
        }
        preloadLegCarousels(itinerary)
        refreshLiveVehicleStops()
        refreshElevatorOutages()
    }

    fun clearSelectedItinerary() {
        liveStopsJob?.cancel()
        elevatorOutagesJob?.cancel()
        shiftLegJob?.cancel()
        carouselPreloadJob?.cancel()
        carouselEdgeJobs.values.forEach { it.cancel() }
        carouselEdgeJobs.clear()
        exhaustedEarlierLegs.clear()
        exhaustedLaterLegs.clear()
        _uiState.update {
            it.copy(
                selectedItinerary = null,
                legCarouselOptions = emptyMap(),
                shiftingLegIndex = null,
                legShiftNotice = null,
                liveVehicleStopsByTripId = emptyMap(),
                relevantElevatorOutages = emptyList(),
            )
        }
    }

    /**
     * Immediately switches a single transit leg inside the selected itinerary to a carousel card
     * already loaded in [ConnectionResultsUiState.legCarouselOptions], recalculating transfer
     * margins, transfer risk, total duration, and mini-map without waiting on SQLite.
     * Automatically prefetches more earlier/later departures when nearing either edge of the carousel.
     */
    fun selectTransitLegFromCarousel(legIndex: Int, replacementLeg: ItineraryLeg.TransitLeg) {
        val state = _uiState.value
        val query = state.query ?: return
        val itinerary = state.selectedItinerary ?: return
        val currentLeg = itinerary.legs.getOrNull(legIndex) as? ItineraryLeg.TransitLeg ?: return
        if (legIdentityKey(currentLeg) == legIdentityKey(replacementLeg)) return

        val shiftedBase = ItineraryLegShifter.replaceTransitLeg(
            itinerary = itinerary,
            legIndex = legIndex,
            replacementLeg = replacementLeg,
            minTransferTimeSec = query.preferences.minTransferTimeSec,
        )

        _uiState.update { current ->
            val updatedOptions = mergeCarouselLegs(
                current.legCarouselOptions[legIndex].orEmpty(),
                listOf(replacementLeg),
            )
            current.copy(
                selectedItinerary = shiftedBase,
                legCarouselOptions = current.legCarouselOptions + (legIndex to updatedOptions),
                shiftingLegIndex = null,
                legShiftNotice = null,
            )
        }

        // Extend the carousel seamlessly if the user swiped close to either end
        val options = _uiState.value.legCarouselOptions[legIndex].orEmpty()
        val chosenIdx = options.indexOfFirst { legIdentityKey(it) == legIdentityKey(replacementLeg) }
        val effectiveDate = parseServiceDate(itinerary.serviceDateIso) ?: query.serviceDate
        if (chosenIdx in 0..1 && legIndex !in exhaustedEarlierLegs) {
            extendLegCarouselEdge(query.regionId, effectiveDate, legIndex, options.first(), direction = -1)
        }
        if (chosenIdx >= 0 && chosenIdx >= options.lastIndex - 1 && legIndex !in exhaustedLaterLegs) {
            extendLegCarouselEdge(query.regionId, effectiveDate, legIndex, options.last(), direction = +1)
        }

        shiftLegJob?.cancel()
        shiftLegJob = viewModelScope.launch {
            val overlaid = applyRealtimeToBatch(query, listOf(shiftedBase)).firstOrNull()
            if (overlaid != null && overlaid != shiftedBase) {
                val overlaidLeg = overlaid.legs.getOrNull(legIndex) as? ItineraryLeg.TransitLeg
                _uiState.update { current ->
                    if (current.selectedItinerary == shiftedBase) {
                        val refreshedOptions = if (overlaidLeg != null) {
                            current.legCarouselOptions[legIndex].orEmpty().map { opt ->
                                if (legIdentityKey(opt) == legIdentityKey(overlaidLeg)) overlaidLeg else opt
                            }
                        } else {
                            current.legCarouselOptions[legIndex].orEmpty()
                        }
                        current.copy(
                            selectedItinerary = overlaid,
                            legCarouselOptions = current.legCarouselOptions + (legIndex to refreshedOptions),
                        )
                    } else {
                        current
                    }
                }
            }
            refreshLiveVehicleStops()
            refreshElevatorOutages()
        }
    }

    private fun preloadLegCarousels(itinerary: Itinerary) {
        val query = _uiState.value.query ?: return
        val effectiveDate = parseServiceDate(itinerary.serviceDateIso) ?: query.serviceDate
        val transitEntries = itinerary.legs.mapIndexedNotNull { idx, leg ->
            (leg as? ItineraryLeg.TransitLeg)?.let { idx to it }
        }
        if (transitEntries.isEmpty()) return

        carouselPreloadJob = viewModelScope.launch {
            for ((legIdx, leg) in transitEntries) {
                val earlier = runCatching {
                    repository.findAdjacentTransitLegs(
                        regionId = query.regionId,
                        serviceDate = effectiveDate,
                        leg = leg,
                        direction = -1,
                        limit = CAROUSEL_WINDOW_SIDE,
                    )
                }.getOrDefault(emptyList())
                val later = runCatching {
                    repository.findAdjacentTransitLegs(
                        regionId = query.regionId,
                        serviceDate = effectiveDate,
                        leg = leg,
                        direction = +1,
                        limit = CAROUSEL_WINDOW_SIDE,
                    )
                }.getOrDefault(emptyList())

                if (earlier.size < CAROUSEL_WINDOW_SIDE) exhaustedEarlierLegs.add(legIdx)
                if (later.size < CAROUSEL_WINDOW_SIDE) exhaustedLaterLegs.add(legIdx)

                _uiState.update { current ->
                    val activeSelected = current.selectedItinerary ?: return@update current
                    val activeLeg = activeSelected.legs.getOrNull(legIdx) as? ItineraryLeg.TransitLeg
                        ?: return@update current
                    val merged = mergeCarouselLegs(
                        existing = current.legCarouselOptions[legIdx].orEmpty(),
                        additions = earlier + listOf(activeLeg) + later,
                    )
                    current.copy(
                        legCarouselOptions = current.legCarouselOptions + (legIdx to merged),
                    )
                }
            }
        }
    }

    private fun extendLegCarouselEdge(
        regionId: String,
        serviceDate: LocalDate,
        legIndex: Int,
        anchorLeg: ItineraryLeg.TransitLeg,
        direction: Int,
    ) {
        val edgeKey = "${legIndex}_$direction"
        if (carouselEdgeJobs[edgeKey]?.isActive == true) return
        carouselEdgeJobs[edgeKey] = viewModelScope.launch {
            val extra = runCatching {
                repository.findAdjacentTransitLegs(
                    regionId = regionId,
                    serviceDate = serviceDate,
                    leg = anchorLeg,
                    direction = direction,
                    limit = CAROUSEL_WINDOW_SIDE,
                )
            }.getOrDefault(emptyList())

            if (extra.size < CAROUSEL_WINDOW_SIDE) {
                if (direction < 0) exhaustedEarlierLegs.add(legIndex) else exhaustedLaterLegs.add(legIndex)
            }
            if (extra.isEmpty()) return@launch

            _uiState.update { current ->
                if (current.selectedItinerary == null) return@update current
                val merged = mergeCarouselLegs(
                    existing = current.legCarouselOptions[legIndex].orEmpty(),
                    additions = extra,
                )
                current.copy(
                    legCarouselOptions = current.legCarouselOptions + (legIndex to merged),
                )
            }
        }
    }

    fun clearLegShiftNotice() {
        _uiState.update { it.copy(legShiftNotice = null) }
    }

    /**
     * Independently shifts a single transit leg inside the selected itinerary to the previous
     * (`direction < 0`) or next (`direction > 0`) departure of that same line, leaving all other
     * legs untouched while recalculating transfer wait times, transfer risks, and total duration.
     */
    fun shiftTransitLeg(legIndex: Int, direction: Int) {
        if (direction == 0) return
        val state = _uiState.value
        val query = state.query ?: return
        val itinerary = state.selectedItinerary ?: return
        val targetLeg = itinerary.legs.getOrNull(legIndex) as? ItineraryLeg.TransitLeg ?: return
        if (state.shiftingLegIndex != null) return

        val effectiveDate = parseServiceDate(itinerary.serviceDateIso) ?: query.serviceDate

        shiftLegJob?.cancel()
        shiftLegJob = viewModelScope.launch {
            _uiState.update { it.copy(shiftingLegIndex = legIndex, legShiftNotice = null) }

            val replacement = repository.findAdjacentTransitLeg(
                regionId = query.regionId,
                serviceDate = effectiveDate,
                leg = targetLeg,
                direction = direction,
            )

            if (replacement == null) {
                _uiState.update { current ->
                    current.copy(
                        shiftingLegIndex = null,
                        legShiftNotice = LegShiftNotice(
                            legIndex = legIndex,
                            routeShortName = targetLeg.routeShortName,
                            direction = if (direction < 0) LegShiftDirection.EARLIER else LegShiftDirection.LATER,
                        ),
                    )
                }
                return@launch
            }

            // Recalculate itinerary immediately so the swipe feels instant
            val shiftedBase = ItineraryLegShifter.replaceTransitLeg(
                itinerary = itinerary,
                legIndex = legIndex,
                replacementLeg = replacement,
                minTransferTimeSec = query.preferences.minTransferTimeSec,
            )

            _uiState.update { current ->
                val merged = mergeCarouselLegs(
                    existing = current.legCarouselOptions[legIndex].orEmpty(),
                    additions = listOf(replacement),
                )
                current.copy(
                    selectedItinerary = shiftedBase,
                    legCarouselOptions = current.legCarouselOptions + (legIndex to merged),
                    shiftingLegIndex = null,
                    legShiftNotice = null,
                )
            }

            // Overlay live delay for the newly chosen trip (if currently tracked) and refresh vehicle banner
            val overlaid = applyRealtimeToBatch(query, listOf(shiftedBase)).firstOrNull()
            if (overlaid != null && overlaid != shiftedBase) {
                _uiState.update { current ->
                    if (current.selectedItinerary == shiftedBase) {
                        current.copy(selectedItinerary = overlaid)
                    } else {
                        current
                    }
                }
            }
            refreshLiveVehicleStops()
            refreshElevatorOutages()
        }
    }

    fun refreshElevatorOutages() {
        val query = _uiState.value.query ?: return
        val itinerary = _uiState.value.selectedItinerary ?: return
        elevatorOutagesJob?.cancel()
        elevatorOutagesJob = viewModelScope.launch {
            val allOutages = withTimeoutOrNull(REALTIME_OVERLAY_TIMEOUT_MS) {
                runCatching { repository.loadElevatorOutages(query.regionId) }.getOrDefault(emptyList())
            }.orEmpty()
            val relevant = ItineraryElevatorOutageMatcher.matchForItinerary(itinerary, allOutages)
            _uiState.update { current ->
                if (current.selectedItinerary == itinerary) {
                    current.copy(relevantElevatorOutages = relevant)
                } else {
                    current
                }
            }
        }
    }

    /**
     * Quietly re-fetches live vehicle delays and service alerts for the active [RouteQuery] and
     * re-applies [RealtimeItineraryOverlay.applyDelays] onto both [ConnectionResultsUiState.itineraries]
     * and [ConnectionResultsUiState.selectedItinerary] (preserving any user-swiped carousel legs
     * and updating [ConnectionResultsUiState.liveVehicleStopsByTripId] + [ConnectionResultsUiState.relevantAlerts]).
     *
     * Guarantees zero flicker: never sets `isLoading = true`, never clears `itineraries`, and keeps
     * [itineraryStableKey] stable so list scroll position and carousel pager state never jump.
     */
    fun refreshRealtimeSilently() {
        val snapshot = _uiState.value
        val query = snapshot.query ?: return
        if (snapshot.isLoading) return
        if (snapshot.itineraries.isEmpty() && snapshot.selectedItinerary == null) return
        if (silentRealtimeRefreshJob?.isActive == true) return

        silentRealtimeRefreshJob = viewModelScope.launch {
            val startState = _uiState.value
            if (startState.query != query || startState.isLoading) return@launch

            val affectedLines = buildSet {
                startState.itineraries.forEach { itin ->
                    itin.transitLegs.forEach { leg ->
                        if (leg.routeShortName.isNotBlank()) add(leg.routeShortName)
                    }
                }
                startState.selectedItinerary?.transitLegs?.forEach { leg ->
                    if (leg.routeShortName.isNotBlank()) add(leg.routeShortName)
                }
            }

            val fetched = withTimeoutOrNull(REALTIME_OVERLAY_TIMEOUT_MS) {
                coroutineScope {
                    val vehiclesDeferred = async {
                        repository.loadRealtimeVehicles(
                            regionId = query.regionId,
                            routeShortNames = affectedLines.ifEmpty { null },
                        )
                    }
                    val tripUpdatesDeferred = async {
                        repository.loadTripUpdates(query.regionId)
                    }
                    val alertsDeferred = async {
                        repository.loadServiceAlerts(query.regionId)
                    }
                    Triple(
                        vehiclesDeferred.await(),
                        tripUpdatesDeferred.await(),
                        alertsDeferred.await(),
                    )
                }
            } ?: return@launch

            val (vehiclesResult, tripUpdatesResult, alertsResult) = fetched
            if (vehiclesResult.isFailure && tripUpdatesResult.isFailure && alertsResult.isFailure) return@launch

            val vehicles = vehiclesResult.getOrNull()
            val tripUpdates = tripUpdatesResult.getOrNull()
            val delaysByTripId = buildMap<String, Int> {
                tripUpdates?.forEach { tu ->
                    val tid = tu.tripId
                    if (!tu.isCanceled && !tid.isNullOrBlank()) {
                        put(tid, tu.delaySeconds)
                    }
                }
                vehicles?.liveGpsDelaysByTripId()?.let { putAll(it) }
            }
            val canceledTripIds = buildSet<String> {
                vehicles?.liveGpsCanceledTripIds()?.let { addAll(it) }
                tripUpdates?.forEach { tu ->
                    val tid = tu.tripId
                    if (tu.isCanceled && !tid.isNullOrBlank()) add(tid)
                }
            }
            val hasRealtimeTripData = vehicles != null || tripUpdates != null

            val preUpdateState = _uiState.value
            if (preUpdateState.query != query || preUpdateState.isLoading) return@launch

            val selectedSnapshot = preUpdateState.selectedItinerary
            val resolvedLiveStops = if (vehicles != null && selectedSnapshot != null) {
                resolveLiveVehicleStopsMap(query.regionId, selectedSnapshot, vehicles)
            } else {
                null
            }

            _uiState.update { current ->
                if (current.query != query || current.isLoading) return@update current

                val minTransferSec = query.preferences.minTransferTimeSec
                val updatedItineraries = if (hasRealtimeTripData && current.itineraries.isNotEmpty()) {
                    val baseItineraries = current.itineraries.map(::stripRealtimeFromItinerary)
                    RealtimeItineraryOverlay.applyDelaysAndCancellations(
                        itineraries = baseItineraries,
                        delaysByTripId = delaysByTripId,
                        canceledTripIds = canceledTripIds,
                        minTransferTimeSec = minTransferSec,
                    )
                } else {
                    current.itineraries
                }

                val updatedSelected = if (hasRealtimeTripData && current.selectedItinerary != null) {
                    val baseSelected = stripRealtimeFromItinerary(current.selectedItinerary)
                    RealtimeItineraryOverlay.applyDelaysAndCancellations(
                        itinerary = baseSelected,
                        delaysByTripId = delaysByTripId,
                        canceledTripIds = canceledTripIds,
                        minTransferTimeSec = minTransferSec,
                    )
                } else {
                    current.selectedItinerary
                }

                val currentLines = buildSet {
                    updatedItineraries.forEach { itin ->
                        itin.transitLegs.forEach { leg ->
                            if (leg.routeShortName.isNotBlank()) add(leg.routeShortName)
                        }
                    }
                    updatedSelected?.transitLegs?.forEach { leg ->
                        if (leg.routeShortName.isNotBlank()) add(leg.routeShortName)
                    }
                }
                val updatedAlerts = alertsResult.getOrNull()?.filter { alert ->
                    alert.affectedRouteShortNames.any { it in currentLines }
                } ?: current.relevantAlerts

                val updatedCarousels = if (updatedSelected != null && current.legCarouselOptions.isNotEmpty()) {
                    current.legCarouselOptions.mapValues { (legIdx, opts) ->
                        val activeTransit = updatedSelected.legs.getOrNull(legIdx) as? ItineraryLeg.TransitLeg
                        if (activeTransit != null) {
                            val activeKey = legIdentityKey(activeTransit)
                            opts.map { opt -> if (legIdentityKey(opt) == activeKey) activeTransit else opt }
                        } else {
                            opts
                        }
                    }
                } else {
                    current.legCarouselOptions
                }

                val canUpdateLiveStops = resolvedLiveStops != null &&
                    selectedSnapshot != null &&
                    current.selectedItinerary != null &&
                    itineraryStableKey(current.selectedItinerary) == itineraryStableKey(selectedSnapshot)

                current.copy(
                    itineraries = updatedItineraries,
                    selectedItinerary = updatedSelected,
                    legCarouselOptions = updatedCarousels,
                    relevantAlerts = updatedAlerts,
                    liveVehicleStopsByTripId = if (canUpdateLiveStops) {
                        resolvedLiveStops ?: current.liveVehicleStopsByTripId
                    } else {
                        current.liveVehicleStopsByTripId
                    },
                )
            }
        }
    }

    fun refreshLiveVehicleStops() {
        val query = _uiState.value.query ?: return
        val itinerary = _uiState.value.selectedItinerary ?: return
        val activeLegs = itinerary.transitLegs.filter { it.tripId.isNotBlank() }
        if (activeLegs.isEmpty()) return

        liveStopsJob?.cancel()
        liveStopsJob = viewModelScope.launch {
            val lines = activeLegs.map { it.routeShortName }.toSet()
            val vehicles = withTimeoutOrNull(REALTIME_OVERLAY_TIMEOUT_MS) {
                repository
                    .loadRealtimeVehicles(query.regionId, lines.ifEmpty { null })
                    .getOrDefault(emptyList())
            } ?: return@launch

            val resolved = resolveLiveVehicleStopsMap(query.regionId, itinerary, vehicles)

            _uiState.update { current ->
                if (current.selectedItinerary == itinerary) {
                    current.copy(liveVehicleStopsByTripId = resolved)
                } else {
                    current
                }
            }
        }
    }

    private suspend fun resolveLiveVehicleStopsMap(
        regionId: String,
        itinerary: Itinerary,
        vehicles: List<VehiclePosition>,
    ): Map<String, LiveVehicleStopInfo> {
        val activeLegs = itinerary.transitLegs.filter { it.tripId.isNotBlank() }
        if (activeLegs.isEmpty()) return emptyMap()
        val liveByTrip = vehicles
            .filter { it.source == VehiclePositionSource.LIVE_GPS }
            .associateByTripId()

        val resolved = linkedMapOf<String, LiveVehicleStopInfo>()
        for (leg in activeLegs) {
            val vehicle = liveByTrip[leg.tripId] ?: continue
            val stopName = resolveVehicleStopName(regionId, vehicle, leg) ?: continue
            resolved[leg.tripId] = LiveVehicleStopInfo(
                tripId = leg.tripId,
                stopName = stopName,
                delaySeconds = vehicle.delaySeconds ?: leg.delaySeconds,
                isLiveGps = true,
            )
        }
        return resolved
    }

    private suspend fun overlayRealtimeForCurrentList(query: RouteQuery) {
        val currentList = _uiState.value.itineraries
        if (currentList.isEmpty()) return
        val affectedLines = currentList
            .flatMap { it.transitLegs }
            .map { it.routeShortName }
            .toSet()

        val result = withTimeoutOrNull(REALTIME_OVERLAY_TIMEOUT_MS) {
            coroutineScope {
                val overlaidDeferred = async { applyRealtimeToBatch(query, currentList) }
                val alertsDeferred = async {
                    repository.loadServiceAlerts(query.regionId).getOrDefault(emptyList())
                }
                overlaidDeferred.await() to alertsDeferred.await()
            }
        } ?: return

        val (overlaid, alerts) = result
        val relevantAlerts = alerts.filter { alert ->
            alert.affectedRouteShortNames.any { it in affectedLines }
        }

        _uiState.update { current ->
            if (current.query == query) {
                val overlaidByKey = overlaid.associateBy { itineraryStableKey(it) }
                val updated = current.itineraries.map { existing ->
                    overlaidByKey[itineraryStableKey(existing)] ?: existing
                }
                current.copy(
                    itineraries = updated,
                    relevantAlerts = relevantAlerts,
                )
            } else {
                current
            }
        }
    }

    private suspend fun overlayRealtimeForBatch(
        query: RouteQuery,
        batch: List<Itinerary>,
    ) {
        if (batch.isEmpty()) return
        val overlaid = applyRealtimeToBatch(query, batch)
        if (overlaid == batch) return
        val overlaidByKey = overlaid.associateBy { itineraryStableKey(it) }
        _uiState.update { current ->
            if (current.query == query) {
                val updated = current.itineraries.map { existing ->
                    overlaidByKey[itineraryStableKey(existing)] ?: existing
                }
                current.copy(itineraries = updated)
            } else {
                current
            }
        }
    }

    private suspend fun applyRealtimeToBatch(
        query: RouteQuery,
        batch: List<Itinerary>,
    ): List<Itinerary> {
        if (batch.isEmpty()) return batch
        val affectedLines = batch
            .flatMap { it.transitLegs }
            .map { it.routeShortName }
            .toSet()
        val fetched = withTimeoutOrNull(REALTIME_OVERLAY_TIMEOUT_MS) {
            coroutineScope {
                val vehiclesDeferred = async {
                    repository
                        .loadRealtimeVehicles(query.regionId, affectedLines.ifEmpty { null })
                        .getOrDefault(emptyList())
                }
                val tripUpdatesDeferred = async {
                    repository.loadTripUpdates(query.regionId).getOrDefault(emptyList())
                }
                vehiclesDeferred.await() to tripUpdatesDeferred.await()
            }
        } ?: return batch

        val (vehicles, tripUpdates) = fetched
        val delaysByTripId = buildMap<String, Int> {
            tripUpdates.forEach { tu ->
                val tid = tu.tripId
                if (!tu.isCanceled && !tid.isNullOrBlank()) {
                    put(tid, tu.delaySeconds)
                }
            }
            putAll(vehicles.liveGpsDelaysByTripId())
        }
        val canceledTripIds = buildSet<String> {
            addAll(vehicles.liveGpsCanceledTripIds())
            tripUpdates.forEach { tu ->
                val tid = tu.tripId
                if (tu.isCanceled && !tid.isNullOrBlank()) add(tid)
            }
        }
        return if (delaysByTripId.isNotEmpty() || canceledTripIds.isNotEmpty()) {
            RealtimeItineraryOverlay.applyDelaysAndCancellations(
                itineraries = batch,
                delaysByTripId = delaysByTripId,
                canceledTripIds = canceledTripIds,
                minTransferTimeSec = query.preferences.minTransferTimeSec,
            )
        } else {
            batch
        }
    }

    private fun updateAnchorsFromList(list: List<Itinerary>, fallbackQuery: RouteQuery) {
        val first = list.firstOrNull()
        val last = list.lastOrNull()
        if (first != null) {
            val (d, s) = normalizeDateAndSec(
                parseServiceDate(first.serviceDateIso) ?: fallbackQuery.serviceDate,
                first.departureTimeSec,
            )
            earliestAnchorDate = d
            earliestAnchorSec = s
        }
        if (last != null) {
            val (d, s) = normalizeDateAndSec(
                parseServiceDate(last.serviceDateIso) ?: fallbackQuery.serviceDate,
                last.departureTimeSec,
            )
            latestAnchorDate = d
            latestAnchorSec = s
        }
    }

    private suspend fun resolveVehicleStopName(
        regionId: String,
        vehicle: VehiclePosition,
        leg: ItineraryLeg.TransitLeg,
    ): String? {
        val rawLastStopId = vehicle.lastStopId?.trim()?.takeIf { it.isNotEmpty() }
        if (rawLastStopId != null) {
            repository.resolveStopName(regionId, rawLastStopId)?.let { return it }

            val normalizedTarget = StopIdNormalizer.normalize(rawLastStopId)
            if (leg.fromStopId == rawLastStopId || StopIdNormalizer.normalize(leg.fromStopId) == normalizedTarget) {
                return leg.fromStopName
            }
            if (leg.toStopId == rawLastStopId || StopIdNormalizer.normalize(leg.toStopId) == normalizedTarget) {
                return leg.toStopName
            }
            leg.intermediateStops.firstOrNull { mid ->
                mid.stopId == rawLastStopId || StopIdNormalizer.normalize(mid.stopId) == normalizedTarget
            }?.let { return it.stopName }
        }
        vehicle.nextStopName?.takeIf { it.isNotBlank() }?.let { return it }

        // Pure-GTFS-RT VehiclePositions fallback: snap to closest stop along this leg within 1.2 km
        if (GeoCoordinates.isValid(vehicle.lat, vehicle.lon)) {
            var bestStopName: String? = null
            var bestDistMeters = 1_200.0
            fun checkCandidate(name: String, lat: Double, lon: Double) {
                if (name.isBlank() || !GeoCoordinates.isValid(lat, lon)) return
                val dist = GeoCoordinates.haversineMeters(vehicle.lat, vehicle.lon, lat, lon)
                if (dist <= bestDistMeters) {
                    bestDistMeters = dist
                    bestStopName = name
                }
            }
            checkCandidate(leg.fromStopName, leg.fromLat, leg.fromLon)
            for (mid in leg.intermediateStops) {
                checkCandidate(mid.stopName, mid.lat, mid.lon)
            }
            checkCandidate(leg.toStopName, leg.toLat, leg.toLon)
            if (bestStopName != null) return bestStopName
        }

        return null
    }

    private fun observePinnedState(query: RouteQuery) {
        pinnedObserveJob?.cancel()
        val originId = PinnedRouteMapper.toPlaceSpec(query.origin).id
        val destId = PinnedRouteMapper.toPlaceSpec(query.destination).id
        pinnedObserveJob = viewModelScope.launch {
            repository.observeIsRoutePinned(query.regionId, originId, destId).collectLatest { pinned ->
                _uiState.update { current ->
                    if (current.query?.regionId == query.regionId &&
                        current.query.origin == query.origin &&
                        current.query.destination == query.destination
                    ) {
                        current.copy(isRoutePinned = pinned)
                    } else {
                        current
                    }
                }
            }
        }
    }

    companion object {
        private const val SECONDS_PER_DAY = 86_400
        private const val CAROUSEL_WINDOW_SIDE = 5
        internal const val REALTIME_OVERLAY_TIMEOUT_MS = 4_500L

        fun legIdentityKey(leg: ItineraryLeg.TransitLeg): String =
            "${leg.tripId}_${leg.scheduledStartTimeSec}"

        private fun stripRealtimeFromItinerary(itinerary: Itinerary): Itinerary {
            val cleanLegs = itinerary.legs.map { leg ->
                if (leg is ItineraryLeg.TransitLeg) {
                    val priorDelay = leg.delaySeconds ?: 0
                    val baseIntermediates = if (priorDelay != 0 && leg.realtimeStatus == RealtimeTripStatus.LIVE) {
                        leg.intermediateStops.map { mid ->
                            mid.copy(
                                arrivalSec = mid.arrivalSec - priorDelay,
                                departureSec = mid.departureSec - priorDelay,
                            )
                        }
                    } else {
                        leg.intermediateStops
                    }
                    leg.copy(
                        startTimeSec = leg.scheduledStartTimeSec,
                        endTimeSec = leg.scheduledEndTimeSec,
                        intermediateStops = baseIntermediates,
                        delaySeconds = null,
                        realtimeStatus = RealtimeTripStatus.SCHEDULED,
                        transferRisk = TransferRisk.SAFE,
                        transferMarginSec = null,
                    )
                } else {
                    leg
                }
            }
            return itinerary.copy(
                legs = cleanLegs,
                hasAtRiskTransfer = false,
                hasCanceledLeg = false,
            )
        }

        private fun mergeCarouselLegs(
            existing: List<ItineraryLeg.TransitLeg>,
            additions: List<ItineraryLeg.TransitLeg>,
        ): List<ItineraryLeg.TransitLeg> {
            val byKey = LinkedHashMap<String, ItineraryLeg.TransitLeg>(existing.size + additions.size)
            for (item in existing) {
                byKey[legIdentityKey(item)] = item
            }
            for (item in additions) {
                val key = legIdentityKey(item)
                val prev = byKey[key]
                // Prefer the version that already carries live delay info if present
                if (prev == null || (prev.delaySeconds == null && item.delaySeconds != null)) {
                    byKey[key] = item
                }
            }
            return byKey.values.sortedWith(
                compareBy<ItineraryLeg.TransitLeg> { it.scheduledStartTimeSec }
                    .thenBy { it.scheduledEndTimeSec }
                    .thenBy { it.tripId }
            )
        }

        fun itineraryStableKey(itinerary: Itinerary): String {
            val transitLegs = itinerary.transitLegs
            if (transitLegs.isNotEmpty()) {
                val legsKey = transitLegs.joinToString("|") { leg ->
                    "${leg.tripId}:${leg.fromStopId}->${leg.toStopId}:${leg.scheduledStartTimeSec}"
                }
                return "${itinerary.serviceDateIso.orEmpty()}_$legsKey"
            }
            return "${itinerary.serviceDateIso.orEmpty()}_${itinerary.departureTimeSec}_${itinerary.arrivalTimeSec}"
        }

        private fun deduplicateItineraries(list: List<Itinerary>): List<Itinerary> {
            val seen = LinkedHashMap<String, Itinerary>(list.size)
            for (item in list) {
                seen.putIfAbsent(itineraryStableKey(item), item)
            }
            return seen.values.toList()
        }

        private fun sortChronologically(list: List<Itinerary>): List<Itinerary> =
            list.sortedWith(
                compareBy<Itinerary> { it.serviceDateIso.orEmpty() }
                    .thenBy { it.departureTimeSec }
                    .thenBy { it.arrivalTimeSec }
                    .thenBy { it.transferCount }
            )

        private fun parseServiceDate(iso: String?): LocalDate? =
            iso?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

        private fun normalizeDateAndSec(date: LocalDate, sec: Int): Pair<LocalDate, Int> {
            var d = date
            var s = sec
            while (s < 0) {
                d = d.minusDays(1)
                s += SECONDS_PER_DAY
            }
            while (s >= SECONDS_PER_DAY) {
                d = d.plusDays(1)
                s -= SECONDS_PER_DAY
            }
            return d to s
        }

        private fun shiftDateTime(date: LocalDate, sec: Int, deltaSec: Int): Pair<LocalDate, Int> =
            normalizeDateAndSec(date, sec + deltaSec)

        private fun compareDateAndTime(itinerary: Itinerary, date: LocalDate, sec: Int): Int {
            val (itDate, itSec) = normalizeDateAndSec(
                parseServiceDate(itinerary.serviceDateIso) ?: date,
                itinerary.departureTimeSec,
            )
            val cmp = itDate.compareTo(date)
            return if (cmp != 0) cmp else itSec.compareTo(sec)
        }
    }
}
