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
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

@Immutable
data class CrossRegionStopMatch(
    val regionId: String,
    val regionName: String,
    val stopGroup: StopGroup,
)

@Immutable
data class PlaceSearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val stopGroups: List<StopGroup> = emptyList(),
    val expandedStopGroupKeys: Set<String> = emptySet(),
    val addresses: List<GeocodedAddress> = emptyList(),
    val isAddressesOffline: Boolean = false,
    val matchingRoutes: List<Route> = emptyList(),
    val crossRegionMatches: List<CrossRegionStopMatch> = emptyList(),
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
                    crossRegionMatches = emptyList(),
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

            // 2b. Cross-region fallback across other installed regions when active region has no clear match
            val shouldSearchOtherRegions = trimmed.length >= 2 && (
                stops.isEmpty() ||
                    (trimmed.length >= 3 && stops.size <= 3 &&
                        stops.none { TextNormalizer.toAsciiLowercase(it.primaryStop.stopName) == normQuery })
                )
            if (!shouldSearchOtherRegions) {
                _uiState.update { it.copy(crossRegionMatches = emptyList()) }
            } else {
                val otherIds = repository.getInstalledRegionIds().filter { it != regionId }
                if (otherIds.isEmpty()) {
                    _uiState.update { it.copy(crossRegionMatches = emptyList()) }
                } else {
                    val defsById = repository.getAllRegionDefinitions().associateBy { it.id }
                    val storedLang = repository.observeSettings().firstOrNull()?.appLanguage
                    val lang = when (storedLang) {
                        "CS" -> "cs"
                        "SK" -> "sk"
                        else -> if (Locale.getDefault().language.equals("cs", ignoreCase = true)) "cs" else "sk"
                    }
                    val activeDef = defsById[regionId]
                    val rankedOtherIds = otherIds.sortedWith(
                        compareByDescending<String> { id ->
                            val def = defsById[id]
                            activeDef != null && def != null &&
                                def.bbox.contains(activeDef.defaultCenterLat, activeDef.defaultCenterLon)
                        }.thenBy { id ->
                            defsById[id]?.name?.forLocale(lang) ?: id
                        }
                    )
                    val collected = ArrayList<CrossRegionStopMatch>(8)
                    for (otherId in rankedOtherIds) {
                        if (collected.size >= 8) break
                        val matches = runCatching {
                            repository.searchStopsGrouped(otherId, trimmed, limit = 3)
                        }.getOrDefault(emptyList())
                        if (matches.isEmpty()) continue
                        val regionLabel = defsById[otherId]?.name?.forLocale(lang) ?: otherId
                        for (group in matches.take(3)) {
                            if (collected.size >= 8) break
                            collected.add(
                                CrossRegionStopMatch(
                                    regionId = otherId,
                                    regionName = regionLabel,
                                    stopGroup = group,
                                )
                            )
                        }
                    }
                    _uiState.update { it.copy(crossRegionMatches = collected) }
                }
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
