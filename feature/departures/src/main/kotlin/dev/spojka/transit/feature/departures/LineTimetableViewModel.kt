package dev.spojka.transit.feature.departures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spojka.transit.core.database.region.RouteDirectionInfo
import dev.spojka.transit.core.database.region.ServiceDayKind
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import dev.spojka.transit.core.ui.theme.TransportVisualCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.ZoneId

data class LineTimetableUiState(
    val activeRegionId: String? = null,
    val isLoadingRoutes: Boolean = true,
    val allRoutes: List<Route> = emptyList(),
    val filteredRoutes: List<Route> = emptyList(),
    val selectedCategory: TransportVisualCategory? = null,
    val availableCategories: List<TransportVisualCategory> = emptyList(),
    // Route detail (directions + stop sequence)
    val selectedRoute: Route? = null,
    val directions: List<RouteDirectionInfo> = emptyList(),
    val selectedDirectionId: Int = 0,
    val routeStops: List<Stop> = emptyList(),
    // Classic stop-pole timetable grid
    val selectedStop: Stop? = null,
    val selectedDayKind: ServiceDayKind = ServiceDayKind.WORKDAYS,
    val timetableHeadsign: String? = null,
    val timetableRows: List<TimetableHourRow> = emptyList(),
    val isLoadingTimetable: Boolean = false,
)

class LineTimetableViewModel(
    private val repository: DeparturesRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zoneId: ZoneId = ZoneId.of("Europe/Prague"),
) : ViewModel() {

    private val _uiState = MutableStateFlow(LineTimetableUiState())
    val uiState: StateFlow<LineTimetableUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeActiveRegionId().collectLatest { regionId ->
                if (regionId == null) {
                    _uiState.value = LineTimetableUiState(isLoadingRoutes = false)
                } else {
                    loadRoutesForRegion(regionId)
                }
            }
        }
    }

    fun loadRoutesForRegion(regionId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(activeRegionId = regionId, isLoadingRoutes = true) }
            val routes = repository.loadAllRoutes(regionId)
            val categories = routes
                .map { TransportModeStyles.classify(it.routeType, it.shortName) }
                .distinct()
            _uiState.update { current ->
                val cat = current.selectedCategory?.takeIf { it in categories }
                current.copy(
                    isLoadingRoutes = false,
                    allRoutes = routes,
                    availableCategories = categories,
                    selectedCategory = cat,
                    filteredRoutes = filterRoutesByCategory(routes, cat),
                    selectedRoute = null,
                    selectedStop = null,
                )
            }
        }
    }

    fun selectCategory(category: TransportVisualCategory?) {
        _uiState.update { current ->
            val next = if (current.selectedCategory == category) null else category
            current.copy(
                selectedCategory = next,
                filteredRoutes = filterRoutesByCategory(current.allRoutes, next),
            )
        }
    }

    fun selectRoute(route: Route) {
        val regionId = _uiState.value.activeRegionId ?: return
        viewModelScope.launch {
            val dirs = repository.loadRouteDirections(regionId, route.routeId)
            val initialDir = dirs.firstOrNull()?.directionId ?: 0
            val stops = repository.loadRouteStops(regionId, route.routeId, initialDir)
            _uiState.update {
                it.copy(
                    selectedRoute = route,
                    directions = dirs,
                    selectedDirectionId = initialDir,
                    routeStops = stops,
                    selectedStop = null,
                    timetableRows = emptyList(),
                )
            }
        }
    }

    fun selectDirection(directionId: Int) {
        val regionId = _uiState.value.activeRegionId ?: return
        val route = _uiState.value.selectedRoute ?: return
        viewModelScope.launch {
            val stops = repository.loadRouteStops(regionId, route.routeId, directionId)
            _uiState.update {
                it.copy(
                    selectedDirectionId = directionId,
                    routeStops = stops,
                    selectedStop = null,
                    timetableRows = emptyList(),
                )
            }
        }
    }

    fun selectStopForTimetable(stop: Stop) {
        _uiState.update { it.copy(selectedStop = stop) }
        loadTimetable(_uiState.value.selectedDayKind)
    }

    fun selectDayKind(dayKind: ServiceDayKind) {
        _uiState.update { it.copy(selectedDayKind = dayKind) }
        loadTimetable(dayKind)
    }

    fun navigateBackFromTimetable() {
        _uiState.update { it.copy(selectedStop = null, timetableRows = emptyList()) }
    }

    fun navigateBackFromRoute() {
        _uiState.update {
            it.copy(
                selectedRoute = null,
                directions = emptyList(),
                routeStops = emptyList(),
                selectedStop = null,
                timetableRows = emptyList(),
            )
        }
    }

    private fun loadTimetable(dayKind: ServiceDayKind) {
        val state = _uiState.value
        val regionId = state.activeRegionId ?: return
        val route = state.selectedRoute ?: return
        val stop = state.selectedStop ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingTimetable = true) }
            val grid = repository.loadStopTimetable(
                regionId = regionId,
                stopId = stop.stopId,
                routeId = route.routeId,
                directionId = state.selectedDirectionId,
                dayKind = dayKind,
            )
            val zoned = clock.instant().atZone(zoneId)
            val nowSec = zoned.hour * 3600 + zoned.minute * 60 + zoned.second
            val rows = DeparturesLogic.buildStopPoleGridRows(grid, nowSec = nowSec)
            _uiState.update {
                it.copy(
                    isLoadingTimetable = false,
                    timetableHeadsign = grid.headsign,
                    timetableRows = rows,
                )
            }
        }
    }

    private fun filterRoutesByCategory(
        routes: List<Route>,
        category: TransportVisualCategory?,
    ): List<Route> {
        if (category == null) return routes
        return routes.filter { TransportModeStyles.classify(it.routeType, it.shortName) == category }
    }
}
