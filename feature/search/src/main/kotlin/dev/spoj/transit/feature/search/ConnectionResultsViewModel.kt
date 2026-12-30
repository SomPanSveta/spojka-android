package dev.spoj.transit.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spoj.transit.core.model.ServiceAlert
import dev.spoj.transit.core.model.VehiclePosition
import dev.spoj.transit.core.model.VehiclePositionSource
import dev.spoj.transit.core.routing.Itinerary
import dev.spoj.transit.core.routing.ItineraryLeg
import dev.spoj.transit.core.routing.RealtimeItineraryOverlay
import dev.spoj.transit.core.routing.RouteQuery
import dev.spoj.transit.core.routing.RoutingResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ConnectionResultsUiState(
    val query: RouteQuery? = null,
    val isLoading: Boolean = false,
    val itineraries: List<Itinerary> = emptyList(),
    val relevantAlerts: List<ServiceAlert> = emptyList(),
    val computeTimeMs: Long? = null,
    val errorMessage: String? = null,
    val selectedItinerary: Itinerary? = null,
    val isRoutePinned: Boolean = false,
    val liveVehicleStopsByTripId: Map<String, LiveVehicleStopInfo> = emptyMap(),
)

class ConnectionResultsViewModel(
    private val repository: SearchRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConnectionResultsUiState())
    val uiState: StateFlow<ConnectionResultsUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var pinnedObserveJob: Job? = null
    private var liveStopsJob: Job? = null

    fun search(query: RouteQuery) {
        searchJob?.cancel()
        liveStopsJob?.cancel()
        observePinnedState(query)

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
                    val baseItineraries = result.itineraries
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            itineraries = baseItineraries,
                            computeTimeMs = result.computeTimeMs,
                        )
                    }

                    // Overlay live delays & contextual alerts asynchronously
                    val affectedLines = baseItineraries
                        .flatMap { it.transitLegs }
                        .map { it.routeShortName }
                        .toSet()

                    val vehicles = repository
                        .loadRealtimeVehicles(query.regionId, affectedLines.ifEmpty { null })
                        .getOrDefault(emptyList())

                    val delaysByTripId = vehicles
                        .filter { it.source == VehiclePositionSource.LIVE_GPS && !it.tripId.isNullOrBlank() && it.delaySeconds != null }
                        .associate { it.tripId!! to it.delaySeconds!! }

                    val overlaid = if (delaysByTripId.isNotEmpty()) {
                        RealtimeItineraryOverlay.applyDelays(
                            itineraries = baseItineraries,
                            delaysByTripId = delaysByTripId,
                            minTransferTimeSec = query.preferences.minTransferTimeSec,
                        )
                    } else {
                        baseItineraries
                    }

                    val alerts = repository.loadServiceAlerts(query.regionId).getOrDefault(emptyList())
                    val relevantAlerts = alerts.filter { alert ->
                        alert.affectedRouteShortNames.any { it in affectedLines }
                    }

                    _uiState.update { current ->
                        current.copy(
                            itineraries = overlaid,
                            relevantAlerts = relevantAlerts,
                        )
                    }
                }

                is RoutingResult.NoRouteFound -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            itineraries = emptyList(),
                            errorMessage = result.reason,
                        )
                    }
                }

                is RoutingResult.RegionNotInstalled -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            itineraries = emptyList(),
                            errorMessage = "Region not installed: ${result.regionId}",
                        )
                    }
                }

                is RoutingResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            itineraries = emptyList(),
                            errorMessage = result.message,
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

    fun loadEarlier() {
        val q = _uiState.value.query ?: return
        val baseSec = _uiState.value.itineraries.firstOrNull()?.departureTimeSec ?: q.departureTimeSec
        val targetSec = baseSec - 30 * 60
        val nextQuery = if (targetSec < 0) {
            q.copy(serviceDate = q.serviceDate.minusDays(1), departureTimeSec = targetSec + 86_400, isArriveBy = false)
        } else {
            q.copy(departureTimeSec = targetSec, isArriveBy = false)
        }
        search(nextQuery)
    }

    fun loadLater() {
        val q = _uiState.value.query ?: return
        val lastDep = _uiState.value.itineraries.lastOrNull()?.departureTimeSec
        val targetSec = if (lastDep != null) lastDep + 60 else q.departureTimeSec + 30 * 60
        val nextQuery = if (targetSec >= 86_400) {
            q.copy(serviceDate = q.serviceDate.plusDays(1), departureTimeSec = targetSec - 86_400, isArriveBy = false)
        } else {
            q.copy(departureTimeSec = targetSec, isArriveBy = false)
        }
        search(nextQuery)
    }

    fun selectItinerary(itinerary: Itinerary) {
        _uiState.update { it.copy(selectedItinerary = itinerary, liveVehicleStopsByTripId = emptyMap()) }
        refreshLiveVehicleStops()
    }

    fun clearSelectedItinerary() {
        liveStopsJob?.cancel()
        _uiState.update { it.copy(selectedItinerary = null, liveVehicleStopsByTripId = emptyMap()) }
    }

    fun refreshLiveVehicleStops() {
        val query = _uiState.value.query ?: return
        val itinerary = _uiState.value.selectedItinerary ?: return
        val activeLegs = itinerary.transitLegs.filter { it.tripId.isNotBlank() }
        if (activeLegs.isEmpty()) return

        liveStopsJob?.cancel()
        liveStopsJob = viewModelScope.launch {
            val lines = activeLegs.map { it.routeShortName }.toSet()
            val vehicles = repository
                .loadRealtimeVehicles(query.regionId, lines.ifEmpty { null })
                .getOrDefault(emptyList())

            val liveByTrip = vehicles
                .filter { it.source == VehiclePositionSource.LIVE_GPS && !it.tripId.isNullOrBlank() }
                .associateBy { it.tripId!! }

            val resolved = linkedMapOf<String, LiveVehicleStopInfo>()
            for (leg in activeLegs) {
                val vehicle = liveByTrip[leg.tripId] ?: continue
                val stopName = resolveVehicleStopName(query.regionId, vehicle, leg) ?: continue
                resolved[leg.tripId] = LiveVehicleStopInfo(
                    tripId = leg.tripId,
                    stopName = stopName,
                    delaySeconds = vehicle.delaySeconds ?: leg.delaySeconds,
                    isLiveGps = true,
                )
            }

            _uiState.update { current ->
                if (current.selectedItinerary == itinerary) {
                    current.copy(liveVehicleStopsByTripId = resolved)
                } else {
                    current
                }
            }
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
        return vehicle.nextStopName?.takeIf { it.isNotBlank() }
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
}
