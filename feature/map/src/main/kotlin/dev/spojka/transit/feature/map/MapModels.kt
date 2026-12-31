package dev.spojka.transit.feature.map

import androidx.compose.runtime.Immutable
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.model.BikeshareStation
import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.OccupancyStatus
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePosition

/**
 * Pure Kotlin geographic coordinate used for polylines and camera requests.
 */
@Immutable
data class GeoPoint(
    val lat: Double,
    val lon: Double,
)

/**
 * Navigation arguments accepted by [TransitMapScreen].
 */
@Immutable
data class MapNavArgs(
    val regionId: String? = null,
    val focusStopId: String? = null,
    val trackTripId: String? = null,
    val filterRouteShortName: String? = null,
    val highlightRoutePolyline: List<GeoPoint> = emptyList(),
    val recenterOnUserNonce: Long = 0L,
)

/**
 * One-shot camera focus request dispatched from [MapViewModel] to the MapLibre host.
 */
@Immutable
data class MapCameraTarget(
    val lat: Double,
    val lon: Double,
    val zoom: Double = 14.0,
    val animate: Boolean = true,
    val requestId: Long = 0L,
)

enum class MapFilterCategory {
    ALL,
    TRAM,
    BUS,
    TROLLEYBUS,
    RAIL,
    FAVORITES,
}

@Immutable
data class MapFilterState(
    val category: MapFilterCategory = MapFilterCategory.ALL,
    val routeShortName: String? = null,
)

@Immutable
data class VehicleStopEta(
    val stopSequence: Int,
    val stopId: String,
    val stopName: String,
    val platformCode: String?,
    val scheduledDepartureSec: Int,
    val estimatedDepartureSec: Int,
    val isPassed: Boolean,
    val isNextStop: Boolean,
    val wheelchairAccessible: Boolean,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
)

@Immutable
data class SelectedStopDetail(
    val stop: Stop,
    val platforms: List<Stop>,
    val isFavorite: Boolean,
    val departures: List<Departure>,
    val alerts: List<ServiceAlert>,
    val elevatorOutages: List<ElevatorOutage> = emptyList(),
    val currentTimeSec: Int = 0,
    val isLoading: Boolean = false,
)

@Immutable
data class SelectedVehicleDetail(
    val vehicle: VehiclePosition,
    val routePolyline: List<GeoPoint>,
    val routeColorHex: String? = null,
    val stops: List<VehicleStopEta> = emptyList(),
    val alerts: List<ServiceAlert> = emptyList(),
    val hasAirConditioning: Boolean = false,
    val bikesAllowed: Boolean = false,
    val isLoading: Boolean = false,
)

@Immutable
data class MapRouteSearchMatch(
    val routeShortName: String,
    val routeType: RouteType,
    val activeVehicleCount: Int,
    val sampleHeadsign: String? = null,
)

@Immutable
data class MapRegionOption(
    val regionId: String,
    val displayName: String,
    val bbox: BoundingBox,
    val isInstalled: Boolean,
)

@Immutable
data class MapUiState(
    val activeRegionId: String = "",
    val activeRegionName: String = "",
    val availableRegions: List<MapRegionOption> = emptyList(),
    val isRegionInstalled: Boolean = false,
    val visibleStops: List<Stop> = emptyList(),
    val favoriteStopIds: Set<String> = emptySet(),
    val allVehicles: List<VehiclePosition> = emptyList(),
    val filteredVehicles: List<VehiclePosition> = emptyList(),
    val liveVehicleCount: Int = 0,
    val estimatedVehicleCount: Int = 0,
    val filter: MapFilterState = MapFilterState(),
    val selectedStop: SelectedStopDetail? = null,
    val selectedVehicle: SelectedVehicleDetail? = null,
    val highlightedPolyline: List<GeoPoint> = emptyList(),
    val highlightedPolylineColorHex: String? = null,
    val highlightedVehicleId: String? = null,
    val highlightedRouteStops: List<VehicleStopEta> = emptyList(),
    val highlightedRouteType: RouteType? = null,
    val highlightedRouteShortName: String? = null,
    val highlightedRouteHeadsign: String? = null,
    val isMapSearchOpen: Boolean = false,
    val mapSearchQuery: String = "",
    val mapSearchRouteMatches: List<MapRouteSearchMatch> = emptyList(),
    val mapSearchStopMatches: List<StopGroup> = emptyList(),
    val hasScheduleUpdateBanner: Boolean = false,
    val scheduleUpdateSizeBytes: Long? = null,
    val scheduleUpdateProgressPct: Int? = null,
    val activeAlerts: List<ServiceAlert> = emptyList(),
    val showStopsLayer: Boolean = false,
    val showBikeshareLayer: Boolean = false,
    val bikeshareStations: List<BikeshareStation> = emptyList(),
    val selectedBikeshareStation: BikeshareStation? = null,
    val hasBikeshareInRegion: Boolean = false,
    val elevatorOutages: List<ElevatorOutage> = emptyList(),
    val cameraTarget: MapCameraTarget? = null,
    val lastVehicleUpdateEpochMs: Long? = null,
    val isPollingVehicles: Boolean = false,
    val userLocation: GeoPoint? = null,
    val errorMessage: String? = null,
)

enum class OccupancyBadgeLevel {
    NONE,
    MANY_SEATS,
    FEW_SEATS,
    STANDING,
    FULL,
}

fun OccupancyStatus.toBadgeLevel(): OccupancyBadgeLevel = when (this) {
    OccupancyStatus.UNKNOWN -> OccupancyBadgeLevel.NONE
    OccupancyStatus.EMPTY,
    OccupancyStatus.MANY_SEATS_AVAILABLE -> OccupancyBadgeLevel.MANY_SEATS
    OccupancyStatus.FEW_SEATS_AVAILABLE -> OccupancyBadgeLevel.FEW_SEATS
    OccupancyStatus.STANDING_ROOM_ONLY -> OccupancyBadgeLevel.STANDING
    OccupancyStatus.CRUSHED_STANDING_ROOM_ONLY,
    OccupancyStatus.FULL,
    OccupancyStatus.NOT_ACCEPTING_PASSENGERS -> OccupancyBadgeLevel.FULL
}
