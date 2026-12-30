package dev.spojka.transit.feature.search

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.TextNormalizer
import dev.spojka.transit.core.network.GeocodedAddress
import dev.spojka.transit.core.network.GeocoderResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class PlaceSearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val stopGroups: List<StopGroup> = emptyList(),
    val expandedStopGroupKeys: Set<String> = emptySet(),
    val addresses: List<GeocodedAddress> = emptyList(),
    val isAddressesOffline: Boolean = false,
    val matchingRoutes: List<Route> = emptyList(),
)

/**
 * Unified fuzzy search ViewModel combining offline grouped GTFS stops (FTS5 + diacritics + CZ/SK
 * abbreviations), OSM Photon/Nominatim addresses scoped to the active region bbox, and line numbers.
 */
class PlaceSearchViewModel(
    private val repository: SearchRepository,
    private val debounceMs: Long = 180L,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlaceSearchUiState())
    val uiState: StateFlow<PlaceSearchUiState> = _uiState.asStateFlow()

    private var cachedRoutesRegionId: String? = null
    private var cachedRoutes: List<Route> = emptyList()
    private var searchJob: Job? = null

    fun onQueryChanged(regionId: String?, query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()

        val trimmed = query.trim()
        if (regionId == null || trimmed.isEmpty()) {
            _uiState.update {
                it.copy(
                    isSearching = false,
                    stopGroups = emptyList(),
                    addresses = emptyList(),
                    matchingRoutes = emptyList(),
                    isAddressesOffline = false,
                )
            }
            return
        }

        searchJob = viewModelScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            _uiState.update { it.copy(isSearching = true) }

            // 1. Offline grouped stops (FTS5 + diacritics + CZ/SK abbreviations)
            val stops = if (trimmed.length >= 2) {
                repository.searchStopsGrouped(regionId, trimmed, limit = 20)
            } else {
                emptyList()
            }

            // 2. Offline route / line numbers (matches even 1-char lines like "1", "4", "E76", "N94")
            val routes = loadRoutesCached(regionId)
            val normQuery = TextNormalizer.toAsciiLowercase(trimmed)
            val matchingRoutes = routes.filter { r ->
                val shortNorm = TextNormalizer.toAsciiLowercase(r.shortName)
                val longNorm = r.longName?.let { TextNormalizer.toAsciiLowercase(it) }.orEmpty()
                shortNorm.startsWith(normQuery) || (normQuery.length >= 3 && longNorm.contains(normQuery))
            }.take(8)

            _uiState.update {
                it.copy(
                    stopGroups = stops,
                    matchingRoutes = matchingRoutes,
                )
            }

            // 3. Online OSM address geocoder (offline-safe & bbox-scoped)
            if (trimmed.length >= 3) {
                val bbox = repository.getRegionBoundingBox(regionId)
                when (val geo = repository.searchAddresses(trimmed, bbox = bbox, limit = 5)) {
                    is GeocoderResult.Success -> _uiState.update {
                        it.copy(
                            isSearching = false,
                            addresses = geo.addresses,
                            isAddressesOffline = false,
                        )
                    }
                    is GeocoderResult.OfflineOrError -> _uiState.update {
                        it.copy(
                            isSearching = false,
                            addresses = emptyList(),
                            isAddressesOffline = true,
                        )
                    }
                }
            } else {
                _uiState.update { it.copy(isSearching = false, addresses = emptyList(), isAddressesOffline = false) }
            }
        }
    }

    fun toggleStopGroupExpanded(primaryStopId: String) {
        _uiState.update { current ->
            val next = if (primaryStopId in current.expandedStopGroupKeys) {
                current.expandedStopGroupKeys - primaryStopId
            } else {
                current.expandedStopGroupKeys + primaryStopId
            }
            current.copy(expandedStopGroupKeys = next)
        }
    }

    fun reset() {
        searchJob?.cancel()
        _uiState.value = PlaceSearchUiState()
    }

    private suspend fun loadRoutesCached(regionId: String): List<Route> {
        if (cachedRoutesRegionId != regionId) {
            cachedRoutes = repository.loadAllRoutes(regionId)
            cachedRoutesRegionId = regionId
        }
        return cachedRoutes
    }
}
