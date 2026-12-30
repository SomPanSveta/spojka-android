package dev.spojka.transit.core.model

import kotlinx.serialization.Serializable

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
)

@Serializable
data class TripDelayUpdate(
    val tripId: String? = null,
    val routeShortName: String,
    val delaySeconds: Int,
    val vehicleId: String? = null,
    val lastStopId: String? = null,
    val timestampEpochMs: Long,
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
