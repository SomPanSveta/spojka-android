package dev.spojka.transit.feature.departures

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.FavoriteStop
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.TextNormalizer
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.liveGpsCanceledTripIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

enum class DeparturesModeTab {
    BOARD,
    LINES,
}

@Immutable
data class DeparturesUiState(
    val activeRegionId: String? = null,
    val selectedStopGroup: StopGroup? = null,
    val isFavorite: Boolean = false,
    val favoriteStops: List<FavoriteStop> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<StopGroup> = emptyList(),
    val isLoadingInitial: Boolean = true,
    val isRefreshing: Boolean = false,
    val isRefreshingRealtime: Boolean = false,
    val allDepartures: List<DepartureRowUiModel> = emptyList(),
    val filteredDepartures: List<DepartureRowUiModel> = emptyList(),
    val filter: DepartureFilterState = DepartureFilterState(),
    val availableLines: List<String> = emptyList(),
    val availableHeadsigns: List<String> = emptyList(),
    val availablePlatforms: List<String> = emptyList(),
    val relevantAlerts: List<ServiceAlert> = emptyList(),
    val elevatorOutages: List<ElevatorOutage> = emptyList(),
    val selectedDepartureForTimeline: DepartureRowUiModel? = null,
    val selectedTab: DeparturesModeTab = DeparturesModeTab.BOARD,
    val customDate: LocalDate? = null,
    val customTimeSec: Int? = null,
) {
    val isCustomTime: Boolean
        get() = customDate != null && customTimeSec != null
}

class DeparturesViewModel(
    private val repository: DeparturesRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zoneId: ZoneId = ZoneId.of("Europe/Prague"),
) : ViewModel() {

    private val _uiState = MutableStateFlow(DeparturesUiState())
    val uiState: StateFlow<DeparturesUiState> = _uiState.asStateFlow()

    private var scheduledCache: List<Departure> = emptyList()
    private var vehiclesCache: List<VehiclePosition> = emptyList()
    private var canceledTripIdsCache: Set<String> = emptySet()
    private var favoriteObserveJob: Job? = null
    private var favoritesListJob: Job? = null
    private var refreshJob: Job? = null
    private var realtimeOverlayJob: Job? = null
    private var searchJob: Job? = null
    private var explicitStopSelection: Pair<String, String>? = null
    private var lastUserLocation: Pair<Double, Double>? = null
    private var appliedGpsDefaultForRegion: String? = null

    init {
        viewModelScope.launch {
            repository.observeActiveRegionId().collectLatest { regionId ->
                if (regionId == null) {
                    explicitStopSelection = null
                    _uiState.update {
                        it.copy(
                            activeRegionId = null,
                            selectedStopGroup = null,
                            isLoadingInitial = false,
                            allDepartures = emptyList(),
                            filteredDepartures = emptyList(),
                            elevatorOutages = emptyList(),
                        )
                    }
                    return@collectLatest
                }

                // Clear previous stop pin when user switches active region (e.g. Brno -> Trencin)
                if (explicitStopSelection != null && explicitStopSelection?.first != regionId) {
                    explicitStopSelection = null
                }

                val targetRegion = regionId
                _uiState.update { it.copy(activeRegionId = targetRegion) }
                observeFavoritesForRegion(targetRegion)

                val stopId = explicitStopSelection?.second
                val group = if (stopId != null) {
                    repository.loadStopGroup(targetRegion, stopId)
                } else {
                    val hasFavorites = runCatching {
                        repository.observeFavoriteStops(targetRegion).first().isNotEmpty()
                    }.getOrDefault(false)
                    val gps = lastUserLocation
                    val nearest = if (!hasFavorites && gps != null) {
                        repository.loadNearestStopGroup(targetRegion, gps.first, gps.second)?.also {
                            appliedGpsDefaultForRegion = targetRegion
                        }
                    } else {
                        null
                    }
                    nearest ?: repository.loadDefaultStopGroup(targetRegion)
                }
                if (group != null) {
                    selectStopGroupInternal(targetRegion, group)
                } else {
                    _uiState.update {
                        it.copy(
                            selectedStopGroup = null,
                            isLoadingInitial = false,
                            allDepartures = emptyList(),
                            filteredDepartures = emptyList(),
                            elevatorOutages = emptyList(),
                        )
                    }
                }
            }
        }
    }

    fun selectTab(tab: DeparturesModeTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    /**
     * Switches the auto-selected default stop to the nearest GPS stop in the active region when
     * the user has not explicitly chosen a stop and has no favorites in that region.
     */
    fun onUserLocationAvailable(lat: Double, lon: Double) {
        lastUserLocation = lat to lon
        val regionId = _uiState.value.activeRegionId ?: return
        if (explicitStopSelection != null) return
        if (appliedGpsDefaultForRegion == regionId) return
        if (_uiState.value.favoriteStops.isNotEmpty() || _uiState.value.isFavorite) return

        viewModelScope.launch {
            val hasFavorites = runCatching {
                repository.observeFavoriteStops(regionId).first().isNotEmpty()
            }.getOrDefault(false)
            if (hasFavorites || explicitStopSelection != null || _uiState.value.activeRegionId != regionId) {
                return@launch
            }
            val nearest = runCatching {
                repository.loadNearestStopGroup(regionId, lat, lon)
            }.getOrNull() ?: return@launch
            if (explicitStopSelection != null || _uiState.value.activeRegionId != regionId) {
                return@launch
            }
            appliedGpsDefaultForRegion = regionId
            if (_uiState.value.selectedStopGroup?.primaryStop?.stopId != nearest.primaryStop.stopId) {
                selectStopGroupInternal(regionId, nearest)
            }
        }
    }

    /**
     * Opens a specific stop (e.g. from Search, Map, or Widget deep link).
     */
    fun openStop(regionId: String, stopId: String) {
        explicitStopSelection = regionId to stopId
        viewModelScope.launch {
            _uiState.update { it.copy(activeRegionId = regionId, isLoadingInitial = true) }
            observeFavoritesForRegion(regionId)
            val group = repository.loadStopGroup(regionId, stopId)
            if (group != null) {
                selectStopGroupInternal(regionId, group)
            } else {
                _uiState.update { it.copy(isLoadingInitial = false) }
            }
        }
    }

    /**
     * Switches to [regionId] and selects the best stop matching [stationQuery] (e.g. 1-tap
     * "Živé vlaky (ZSSK)" jump from Trenčín Železničná stanica to `sk_national_rail`).
     */
    fun openStationByName(regionId: String, stationQuery: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(activeRegionId = regionId, isLoadingInitial = true) }
            observeFavoritesForRegion(regionId)
            val matches = runCatching {
                repository.searchStopGroups(regionId, stationQuery, limit = 10)
            }.getOrDefault(emptyList())
            val normalizedQuery = TextNormalizer.toAsciiLowercase(stationQuery)
            val best = matches.firstOrNull {
                TextNormalizer.toAsciiLowercase(it.primaryStop.stopName) == normalizedQuery
            } ?: matches.firstOrNull()
            if (best != null) {
                explicitStopSelection = regionId to best.primaryStop.stopId
                selectStopGroupInternal(regionId, best)
            } else {
                _uiState.update { it.copy(isLoadingInitial = false) }
            }
        }
    }

    fun selectStopGroup(group: StopGroup) {
        val regionId = _uiState.value.activeRegionId ?: return
        explicitStopSelection = regionId to group.primaryStop.stopId
        _uiState.update { it.copy(searchQuery = "", searchResults = emptyList()) }
        selectStopGroupInternal(regionId, group)
    }

    fun updateStopSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        val regionId = _uiState.value.activeRegionId ?: return
        if (query.trim().length < 2) {
            _uiState.update { it.copy(searchResults = emptyList()) }
            return
        }
        searchJob = viewModelScope.launch {
            val results = repository.searchStopGroups(regionId, query, limit = 15)
            _uiState.update { it.copy(searchResults = results) }
        }
    }

    fun toggleFavorite() {
        val regionId = _uiState.value.activeRegionId ?: return
        val primary = _uiState.value.selectedStopGroup?.primaryStop ?: return
        viewModelScope.launch {
            repository.toggleFavorite(regionId, primary)
        }
    }

    fun selectLineFilter(line: String?) {
        updateFilter { current ->
            current.copy(selectedLine = if (current.selectedLine == line) null else line)
        }
    }

    fun selectHeadsignFilter(headsign: String?) {
        updateFilter { current ->
            current.copy(selectedHeadsign = if (current.selectedHeadsign == headsign) null else headsign)
        }
    }

    fun selectPlatformFilter(platform: String?) {
        updateFilter { current ->
            current.copy(selectedPlatform = if (current.selectedPlatform == platform) null else platform)
        }
    }

    fun resetFilters() {
        updateFilter { DepartureFilterState() }
    }

    fun openTripTimeline(row: DepartureRowUiModel) {
        _uiState.update { it.copy(selectedDepartureForTimeline = row) }
    }

    fun dismissTripTimeline() {
        _uiState.update { it.copy(selectedDepartureForTimeline = null) }
    }

    fun refreshNow() {
        val regionId = _uiState.value.activeRegionId ?: return
        val group = _uiState.value.selectedStopGroup ?: return
        loadBoardForStopGroup(
            regionId = regionId,
            group = group,
            showSkeleton = false,
            showPullToRefresh = true,
        )
    }

    fun refreshSilently() {
        if (_uiState.value.isCustomTime) return
        val regionId = _uiState.value.activeRegionId ?: return
        val group = _uiState.value.selectedStopGroup ?: return
        loadBoardForStopGroup(
            regionId = regionId,
            group = group,
            showSkeleton = false,
            showPullToRefresh = false,
        )
    }

    fun setCustomDateTime(date: LocalDate, timeSec: Int) {
        _uiState.update {
            it.copy(
                customDate = date,
                customTimeSec = timeSec.coerceIn(0, SECONDS_PER_DAY - 1),
            )
        }
        val regionId = _uiState.value.activeRegionId ?: return
        val group = _uiState.value.selectedStopGroup ?: return
        loadBoardForStopGroup(
            regionId = regionId,
            group = group,
            showSkeleton = false,
            showPullToRefresh = false,
        )
    }

    fun shiftBoardTimeMinutes(deltaMinutes: Int) {
        val current = _uiState.value
        val zoned = clock.instant().atZone(zoneId)
        var d = current.customDate ?: zoned.toLocalDate()
        var s = (current.customTimeSec ?: (zoned.hour * 3600 + zoned.minute * 60 + zoned.second)) +
            deltaMinutes * 60
        while (s < 0) {
            d = d.minusDays(1)
            s += SECONDS_PER_DAY
        }
        while (s >= SECONDS_PER_DAY) {
            d = d.plusDays(1)
            s -= SECONDS_PER_DAY
        }
        setCustomDateTime(d, s)
    }

    fun resetToNow() {
        _uiState.update { it.copy(customDate = null, customTimeSec = null) }
        val regionId = _uiState.value.activeRegionId ?: return
        val group = _uiState.value.selectedStopGroup ?: return
        loadBoardForStopGroup(
            regionId = regionId,
            group = group,
            showSkeleton = false,
            showPullToRefresh = false,
        )
    }

    private fun selectStopGroupInternal(regionId: String, group: StopGroup) {
        _uiState.update {
            it.copy(
                selectedStopGroup = group,
                filter = DepartureFilterState(),
                isLoadingInitial = true,
            )
        }

        favoriteObserveJob?.cancel()
        favoriteObserveJob = viewModelScope.launch {
            repository.observeIsFavorite(regionId, group.primaryStop.stopId).collectLatest { fav ->
                _uiState.update { it.copy(isFavorite = fav) }
            }
        }

        loadBoardForStopGroup(
            regionId = regionId,
            group = group,
            showSkeleton = true,
            showPullToRefresh = false,
        )
    }

    private fun loadBoardForStopGroup(
        regionId: String,
        group: StopGroup,
        showSkeleton: Boolean,
        showPullToRefresh: Boolean,
    ) {
        refreshJob?.cancel()
        realtimeOverlayJob?.cancel()
        refreshJob = viewModelScope.launch {
            val zoned = clock.instant().atZone(zoneId)
            val currentCustomDate = _uiState.value.customDate
            val currentCustomSec = _uiState.value.customTimeSec
            val isCustom = currentCustomDate != null && currentCustomSec != null
            val serviceDate = currentCustomDate ?: zoned.toLocalDate()
            val nowSec = currentCustomSec ?: (zoned.hour * 3600 + zoned.minute * 60 + zoned.second)

            _uiState.update { current ->
                current.copy(
                    isLoadingInitial = if (showSkeleton) true else current.isLoadingInitial,
                    isRefreshing = showPullToRefresh,
                )
            }

            try {
                // Phase 1: Instant local SQLite schedule render (never blocked by network)
                val scheduled = repository.loadDepartures(
                    regionId = regionId,
                    stopIds = group.allStopIds,
                    serviceDate = serviceDate,
                    nowSec = nowSec,
                )
                scheduledCache = scheduled
                if (showSkeleton || isCustom) {
                    vehiclesCache = emptyList()
                    canceledTripIdsCache = emptySet()
                }

                val initialRows = DeparturesLogic.mergeLiveDelays(
                    scheduled = scheduled,
                    vehicles = vehiclesCache,
                    nowSec = nowSec,
                    canceledTripIds = canceledTripIdsCache,
                )
                val lines = scheduled.map { it.routeShortName }.distinct()
                val headsigns = scheduled.map { it.headsign }.filter { it.isNotBlank() }.distinct()
                val platforms = scheduled.mapNotNull { it.platformCode?.takeIf(String::isNotBlank) }.distinct().sorted()

                if (isCustom) {
                    _uiState.update { current ->
                        current.copy(
                            isLoadingInitial = false,
                            isRefreshing = false,
                            isRefreshingRealtime = false,
                            allDepartures = initialRows,
                            filteredDepartures = DeparturesLogic.applyFilters(initialRows, current.filter),
                            availableLines = lines,
                            availableHeadsigns = headsigns,
                            availablePlatforms = platforms,
                            relevantAlerts = emptyList(),
                            elevatorOutages = emptyList(),
                        )
                    }
                    return@launch
                }

                _uiState.update { current ->
                    current.copy(
                        isLoadingInitial = false,
                        isRefreshingRealtime = true,
                        allDepartures = initialRows,
                        filteredDepartures = DeparturesLogic.applyFilters(initialRows, current.filter),
                        availableLines = lines,
                        availableHeadsigns = headsigns,
                        availablePlatforms = platforms,
                        elevatorOutages = if (showSkeleton) emptyList() else current.elevatorOutages,
                    )
                }

                // Phase 2: Separate non-blocking async overlay with short timeout so weak EDGE
                // mobile data never stalls or freezes the offline departure board.
                val lineSet = lines.toSet()
                realtimeOverlayJob = viewModelScope.launch {
                    try {
                        val overlayData = withTimeoutOrNull(REALTIME_OVERLAY_TIMEOUT_MS) {
                            coroutineScope {
                                val vehiclesDeferred = async {
                                    repository.loadRealtimeVehicles(regionId, lineSet.ifEmpty { null })
                                        .getOrDefault(emptyList())
                                }
                                val tripUpdatesDeferred = async {
                                    repository.loadTripUpdates(regionId).getOrDefault(emptyList())
                                }
                                val alertsDeferred = async {
                                    repository.loadServiceAlerts(regionId).getOrDefault(emptyList())
                                }
                                val outagesDeferred = async {
                                    repository.loadElevatorOutages(regionId).getOrDefault(emptyList())
                                }
                                RealtimeBoardOverlay(
                                    vehicles = vehiclesDeferred.await(),
                                    canceledTripIds = tripUpdatesDeferred.await()
                                        .filter { it.isCanceled }
                                        .mapNotNull { it.tripId?.takeIf(String::isNotBlank) }
                                        .toSet(),
                                    alerts = alertsDeferred.await(),
                                    elevatorOutages = outagesDeferred.await(),
                                )
                            }
                        }

                        if (overlayData != null) {
                            val combinedCanceledIds = overlayData.canceledTripIds +
                                overlayData.vehicles.liveGpsCanceledTripIds()
                            vehiclesCache = overlayData.vehicles
                            canceledTripIdsCache = combinedCanceledIds

                            val overlaidRows = DeparturesLogic.mergeLiveDelays(
                                scheduled = scheduled,
                                vehicles = overlayData.vehicles,
                                nowSec = nowSec,
                                canceledTripIds = combinedCanceledIds,
                            )
                            val relevantAlerts = DeparturesLogic.filterRelevantAlerts(
                                alerts = overlayData.alerts,
                                stopIds = group.allStopIds.toSet(),
                                departingLines = lineSet,
                            )
                            val matchingElevatorOutages = DeparturesLogic.filterElevatorOutagesForStop(
                                outages = overlayData.elevatorOutages,
                                stopName = group.primaryStop.stopName,
                            )

                            _uiState.update { current ->
                                if (current.activeRegionId == regionId &&
                                    current.selectedStopGroup?.primaryStop?.stopId == group.primaryStop.stopId &&
                                    !current.isCustomTime
                                ) {
                                    current.copy(
                                        isRefreshing = false,
                                        isRefreshingRealtime = false,
                                        allDepartures = overlaidRows,
                                        filteredDepartures = DeparturesLogic.applyFilters(overlaidRows, current.filter),
                                        relevantAlerts = relevantAlerts,
                                        elevatorOutages = matchingElevatorOutages,
                                    )
                                } else {
                                    current.copy(
                                        isRefreshing = false,
                                        isRefreshingRealtime = false,
                                    )
                                }
                            }
                        } else {
                            // Timed out on weak signal — keep offline departure board intact
                            _uiState.update { current ->
                                current.copy(
                                    isRefreshing = false,
                                    isRefreshingRealtime = false,
                                )
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        _uiState.update { current ->
                            current.copy(
                                isRefreshing = false,
                                isRefreshingRealtime = false,
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update { current ->
                    current.copy(
                        isLoadingInitial = false,
                        isRefreshing = false,
                        isRefreshingRealtime = false,
                    )
                }
            }
        }
    }

    private fun observeFavoritesForRegion(regionId: String) {
        favoritesListJob?.cancel()
        favoritesListJob = viewModelScope.launch {
            repository.observeFavoriteStops(regionId).collectLatest { favs ->
                _uiState.update { it.copy(favoriteStops = favs) }
            }
        }
    }

    private fun updateFilter(transform: (DepartureFilterState) -> DepartureFilterState) {
        _uiState.update { current ->
            val next = transform(current.filter)
            current.copy(
                filter = next,
                filteredDepartures = DeparturesLogic.applyFilters(current.allDepartures, next),
            )
        }
    }

    private data class RealtimeBoardOverlay(
        val vehicles: List<VehiclePosition>,
        val canceledTripIds: Set<String>,
        val alerts: List<ServiceAlert>,
        val elevatorOutages: List<ElevatorOutage>,
    )

    companion object {
        private const val SECONDS_PER_DAY = 86_400
        internal const val REALTIME_OVERLAY_TIMEOUT_MS = 4_500L
    }
}
