package dev.spojka.transit.feature.departures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.OccupancyStatus
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.ZoneId

data class TripTimelineUiState(
    val regionId: String? = null,
    val departure: Departure? = null,
    val isLoading: Boolean = false,
    val rows: List<TripTimelineRowUiModel> = emptyList(),
    val matchedVehicle: VehiclePosition? = null,
    val vehicleSource: VehiclePositionSource = VehiclePositionSource.SCHEDULE_ESTIMATED,
    val occupancyStatus: OccupancyStatus = OccupancyStatus.UNKNOWN,
)

class TripTimelineViewModel(
    private val repository: DeparturesRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zoneId: ZoneId = ZoneId.of("Europe/Prague"),
) : ViewModel() {

    private val _uiState = MutableStateFlow(TripTimelineUiState())
    val uiState: StateFlow<TripTimelineUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    fun loadTrip(regionId: String, departure: Departure) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = TripTimelineUiState(
                regionId = regionId,
                departure = departure,
                isLoading = true,
                occupancyStatus = departure.occupancyStatus,
            )

            val stops = repository.loadTripTimeline(regionId, departure.tripId)
            val zoned = clock.instant().atZone(zoneId)
            val spilloverOffsetSec = (departure.scheduledDepartureSec - departure.effectiveTimeSec)
                .coerceAtLeast(0)
            val nowSec = zoned.hour * 3600 + zoned.minute * 60 + zoned.second + spilloverOffsetSec

            val vehicles = repository
                .loadRealtimeVehicles(regionId, setOf(departure.routeShortName))
                .getOrDefault(emptyList())

            val matched = vehicles.firstOrNull { it.tripId == departure.tripId }
                ?: vehicles.firstOrNull { it.routeShortName == departure.routeShortName }

            val timelineRows = DeparturesLogic.buildTripTimelineRows(
                stops = stops,
                nowSec = nowSec,
                matchedVehicle = matched,
            )

            val resolvedOccupancy = matched?.occupancyStatus
                ?.takeIf { it != OccupancyStatus.UNKNOWN }
                ?: departure.occupancyStatus

            _uiState.update {
                it.copy(
                    isLoading = false,
                    rows = timelineRows,
                    matchedVehicle = matched,
                    vehicleSource = matched?.source ?: VehiclePositionSource.SCHEDULE_ESTIMATED,
                    occupancyStatus = resolvedOccupancy,
                )
            }
        }
    }
}
