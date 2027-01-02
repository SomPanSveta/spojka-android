package dev.spojka.transit.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class OccupancyStatus {
    UNKNOWN,
    EMPTY,
    MANY_SEATS_AVAILABLE,
    FEW_SEATS_AVAILABLE,
    STANDING_ROOM_ONLY,
    CRUSHED_STANDING_ROOM_ONLY,
    FULL,
    NOT_ACCEPTING_PASSENGERS;

    companion object {
        /**
         * Maps GTFS-Realtime `VehiclePosition.OccupancyStatus` protobuf varint values (0..6)
         * to [OccupancyStatus], falling back to [UNKNOWN] for unrecognized/NO_DATA values.
         */
        fun fromGtfsRtCode(code: Int): OccupancyStatus = when (code) {
            0 -> EMPTY
            1 -> MANY_SEATS_AVAILABLE
            2 -> FEW_SEATS_AVAILABLE
            3 -> STANDING_ROOM_ONLY
            4 -> CRUSHED_STANDING_ROOM_ONLY
            5 -> FULL
            6 -> NOT_ACCEPTING_PASSENGERS
            else -> UNKNOWN
        }
    }
}

@Serializable
enum class VehiclePositionSource {
    /** Real-time GPS telemetry from transit agency API (e.g. Brno DPMB/IDS JMK). */
    LIVE_GPS,
    /** Estimated vehicle position interpolated from static GTFS shapes + stop_times. */
    SCHEDULE_ESTIMATED,
}

@Serializable
data class VehiclePosition(
    val vehicleId: String,
    val regionId: String,
    val routeShortName: String,
    val routeId: String? = null,
    val routeType: RouteType = RouteType.BUS,
    val tripId: String? = null,
    val headsign: String? = null,
    val lat: Double,
    val lon: Double,
    val bearing: Float? = null,
    val speedMps: Float? = null,
    val delaySeconds: Int? = null,
    val isLowFloor: Boolean? = null,
    val nextStopId: String? = null,
    val nextStopName: String? = null,
    val lastStopId: String? = null,
    val isAtStop: Boolean = false,
    val progressFraction: Double? = null,
    val source: VehiclePositionSource,
    val timestampEpochMs: Long,
    val occupancyStatus: OccupancyStatus = OccupancyStatus.UNKNOWN,
    val vehicleLabel: String? = null,
    val isCanceled: Boolean = false,
)

@Serializable
data class TripDelayUpdate(
    val tripId: String? = null,
    val routeShortName: String,
    val delaySeconds: Int,
    val vehicleId: String? = null,
    val lastStopId: String? = null,
    val timestampEpochMs: Long,
    val isCanceled: Boolean = false,
)

@Serializable
enum class AlertSeverity {
    INFO,
    WARNING,
    SEVERE,
}

@Serializable
enum class AlertEffect {
    NO_SERVICE,
    REDUCED_SERVICE,
    SIGNIFICANT_DELAYS,
    DETOUR,
    MODIFIED_SERVICE,
    STOP_MOVED,
    OTHER,
}

@Serializable
data class ServiceAlert(
    val id: String,
    val regionId: String,
    val title: String,
    val description: String,
    val severity: AlertSeverity = AlertSeverity.WARNING,
    val effect: AlertEffect = AlertEffect.OTHER,
    val affectedRouteShortNames: List<String> = emptyList(),
    val affectedStopIds: List<String> = emptyList(),
    val activeFromEpochMs: Long? = null,
    val activeUntilEpochMs: Long? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val url: String? = null,
)

@Serializable
data class BikeshareStation(
    val stationId: String,
    val providerName: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val bikesAvailable: Int,
    val docksAvailable: Int? = null,
    val isFreeFloating: Boolean = false,
)

@Serializable
data class ElevatorOutage(
    val id: String,
    val stationName: String,
    val description: String,
    val validFromIso: String? = null,
    val validToIso: String? = null,
)
