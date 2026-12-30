package dev.spoj.transit.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spoj.transit.core.model.ServiceAlert
import dev.spoj.transit.core.model.VehiclePositionSource
import dev.spoj.transit.core.routing.Itinerary
import dev.spoj.transit.core.routing.RealtimeItineraryOverlay
import dev.spoj.transit.core.routing.RouteQuery
import dev.spoj.transit.core.routing.RoutingResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
)

class ConnectionResultsViewModel(
    private val repository: SearchRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConnectionResultsUiState())
    val uiState: StateFlow<ConnectionResultsUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    fun search(query: RouteQuery) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.value = ConnectionResultsUiState(
                query = query,
                isLoading = true,
            )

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
        _uiState.update { it.copy(selectedItinerary = itinerary) }
    }

    fun clearSelectedItinerary() {
        _uiState.update { it.copy(selectedItinerary = null) }
    }
}
