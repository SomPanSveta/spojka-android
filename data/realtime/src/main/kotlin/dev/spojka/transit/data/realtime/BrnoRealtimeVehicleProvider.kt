package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ArcGisErrorDto(
    val code: Int? = null,
    val message: String? = null,
)

@Serializable
data class BrnoArcGisResponseDto(
    val features: List<BrnoArcGisFeatureDto> = emptyList(),
    val error: ArcGisErrorDto? = null,
)

@Serializable
data class BrnoArcGisFeatureDto(
    val attributes: BrnoVehicleAttributesDto? = null,
    val geometry: BrnoVehicleGeometryDto? = null,
)

@Serializable
data class BrnoVehicleGeometryDto(
    val x: Double? = null,
    val y: Double? = null,
)

/**
 * DTO matching Brno IDS JMK / DPMB ODAE ArcGIS FeatureServer attributes.
 * Nullable fields protect against occasional upstream schema/value quirks.
 */
@Serializable
data class BrnoVehicleAttributesDto(
    @SerialName("id")
    val id: Long? = null,
    @SerialName("vtype")
    val vehicleType: Int? = null,
    @SerialName("ltype")
    val lineType: Int? = null,
    @SerialName("lat")
    val lat: Double? = null,
    @SerialName("lng")
    val lng: Double? = null,
    @SerialName("bearing")
    val bearing: Int? = null,
    @SerialName("lineid")
    val lineId: Int? = null,
    @SerialName("linename")
    val lineName: String? = null,
    @SerialName("routeid")
    val routeId: Int? = null,
    @SerialName("course")
    val course: String? = null,
    @SerialName("lf")
    val lowFloor: String? = null,
    @SerialName("delay")
    val delayMinutes: Int? = null,
    @SerialName("laststopid")
    val lastStopId: Int? = null,
    @SerialName("finalstopid")
    val finalStopId: Int? = null,
    @SerialName("finalstopname")
    val finalStopName: String? = null,
    @SerialName("isinactive")
    val isInactive: String? = null,
    @SerialName("lastupdate")
    val lastUpdateEpochMs: Long? = null,
)

/**
 * Live GPS vehicle position provider for Brno & IDS JMK via configured ArcGIS FeatureServer endpoint.
 * When the endpoint requires auth (HTTP 401/403 or Esri error code 499) or is unavailable,
 * returns [Result.failure] so [RealtimeRegistry] seamlessly falls back to [SchedulePositionInterpolator]
 * (`VehiclePositionSource.SCHEDULE_ESTIMATED`).
 */
class BrnoRealtimeVehicleProvider(
    private val httpClient: HttpClient,
    private val endpointUrl: String = DEFAULT_ENDPOINT_URL,
    private val authToken: String? = null,
    override val regionId: String = "cz_brno_jmk",
) : RealtimeVehicleProvider {

    override val source: VehiclePositionSource = VehiclePositionSource.LIVE_GPS

    override suspend fun fetchVehicles(
        bbox: BoundingBox?,
        routeShortNames: Set<String>?,
    ): Result<List<VehiclePosition>> = runCatching {
        val response = httpClient.get(endpointUrl) {
            if (!authToken.isNullOrBlank()) {
                parameter("token", authToken)
            }
        }
        check(response.status.isSuccess()) {
            "Brno vehicle feed returned HTTP ${response.status.value}"
        }
        val payload: BrnoArcGisResponseDto = response.body()
        if (payload.error != null) {
            error("ArcGIS error ${payload.error.code}: ${payload.error.message}")
        }
        val now = System.currentTimeMillis()
        payload.features.mapNotNull { feature ->
            val attrs = feature.attributes ?: return@mapNotNull null
            if (attrs.isInactive.equals("true", ignoreCase = true)) return@mapNotNull null

            val lat = attrs.lat ?: feature.geometry?.y ?: return@mapNotNull null
            val lon = attrs.lng ?: feature.geometry?.x ?: return@mapNotNull null
            if (!SchedulePositionInterpolator.isValidCoordinate(lat, lon)) return@mapNotNull null

            if (bbox != null && !bbox.contains(lat, lon)) return@mapNotNull null

            val shortName = attrs.lineName?.trim()?.takeIf { it.isNotEmpty() }
                ?: attrs.lineId?.toString()
                ?: return@mapNotNull null

            if (!routeShortNames.isNullOrEmpty() && shortName !in routeShortNames) {
                return@mapNotNull null
            }

            VehiclePosition(
                vehicleId = (attrs.id ?: "${shortName}_${attrs.course}").toString(),
                regionId = regionId,
                routeShortName = shortName,
                routeId = attrs.lineId?.toString(),
                routeType = mapBrnoVehicleType(attrs.vehicleType),
                tripId = attrs.course,
                headsign = attrs.finalStopName,
                lat = lat,
                lon = lon,
                bearing = attrs.bearing?.toFloat(),
                delaySeconds = attrs.delayMinutes?.let { it * 60 },
                isLowFloor = attrs.lowFloor?.equals("true", ignoreCase = true),
                lastStopId = attrs.lastStopId?.toString(),
                source = VehiclePositionSource.LIVE_GPS,
                timestampEpochMs = attrs.lastUpdateEpochMs ?: now,
            )
        }
    }

    private fun mapBrnoVehicleType(vtype: Int?): RouteType = when (vtype) {
        1 -> RouteType.TRAM
        2 -> RouteType.TROLLEYBUS
        3 -> RouteType.BUS
        4 -> RouteType.RAIL
        5 -> RouteType.FERRY
        else -> RouteType.BUS
    }

    companion object {
        const val DEFAULT_ENDPOINT_URL =
            "https://gis.brno.cz/ags1/rest/services/ODAE/ODAE_public_transit_positional_feature_service/FeatureServer/0/query?where=1%3D1&outFields=*&f=json"
    }
}
