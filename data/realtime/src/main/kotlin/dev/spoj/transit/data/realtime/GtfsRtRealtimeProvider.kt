package dev.spoj.transit.data.realtime

import dev.spoj.transit.core.model.BoundingBox
import dev.spoj.transit.core.model.RouteType
import dev.spoj.transit.core.model.ServiceAlert
import dev.spoj.transit.core.model.VehiclePosition
import dev.spoj.transit.core.model.VehiclePositionSource
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess

/**
 * Unified GTFS-Realtime provider implementing both [RealtimeVehicleProvider] and [ServiceAlertProvider]
 * over standard binary Protobuf feeds using [GtfsRtProtoDecoder].
 *
 * When a vehicle endpoint is unconfigured, fails, or returns an empty list, automatically falls back
 * to [fallbackEstimatedProvider] (backed by [SchedulePositionInterpolator]) if supplied.
 */
class GtfsRtRealtimeProvider(
    private val httpClient: HttpClient,
    override val regionId: String,
    private val vehiclePositionsUrl: String? = null,
    private val tripUpdatesUrl: String? = null,
    private val alertsUrl: String? = null,
    private val fallbackEstimatedProvider: RealtimeVehicleProvider? = null,
    private val routeShortNameResolver: (routeId: String?) -> String? = { it },
    private val routeTypeResolver: (routeId: String?) -> RouteType = { RouteType.BUS },
) : RealtimeVehicleProvider, ServiceAlertProvider {

    override val source: VehiclePositionSource = VehiclePositionSource.LIVE_GPS

    override suspend fun fetchVehicles(
        bbox: BoundingBox?,
        routeShortNames: Set<String>?,
    ): Result<List<VehiclePosition>> {
        val url = vehiclePositionsUrl?.takeIf { it.isNotBlank() }
        if (url == null) {
            return fallbackEstimatedProvider?.fetchVehicles(bbox, routeShortNames)
                ?: Result.success(emptyList())
        }

        val liveResult = runCatching {
            val bytes = fetchBytes(url)
            val feed = GtfsRtProtoDecoder.decodeFeed(bytes)
            val delaysByTripId = loadTripDelaysSafe()
            val nowMs = System.currentTimeMillis()

            feed.vehiclePositions.mapNotNull { vp ->
                if (!SchedulePositionInterpolator.isValidCoordinate(vp.lat, vp.lon)) {
                    return@mapNotNull null
                }
                if (bbox != null && !bbox.contains(vp.lat, vp.lon)) {
                    return@mapNotNull null
                }

                val shortName = routeShortNameResolver(vp.routeId)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: vp.routeId?.takeIf { it.isNotBlank() }
                    ?: vp.vehicleLabel?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null

                if (!routeShortNames.isNullOrEmpty() && shortName !in routeShortNames) {
                    return@mapNotNull null
                }

                VehiclePosition(
                    vehicleId = vp.vehicleId ?: vp.entityId.ifBlank { "${shortName}_${vp.tripId ?: nowMs}" },
                    regionId = regionId,
                    routeShortName = shortName,
                    routeId = vp.routeId,
                    routeType = routeTypeResolver(vp.routeId),
                    tripId = vp.tripId,
                    lat = vp.lat,
                    lon = vp.lon,
                    bearing = vp.bearing,
                    speedMps = vp.speedMps,
                    delaySeconds = vp.tripId?.let { delaysByTripId[it] },
                    lastStopId = vp.stopId,
                    isAtStop = vp.isAtStop,
                    source = VehiclePositionSource.LIVE_GPS,
                    timestampEpochMs = vp.timestampEpochSec?.let { it * 1_000L } ?: nowMs,
                )
            }
        }

        if (liveResult.isSuccess) {
            val vehicles = liveResult.getOrThrow()
            if (vehicles.isNotEmpty()) {
                return Result.success(vehicles)
            }
        }

        if (fallbackEstimatedProvider != null) {
            return fallbackEstimatedProvider.fetchVehicles(bbox, routeShortNames)
        }

        return liveResult
    }

    suspend fun fetchTripUpdates(): Result<List<GtfsRtTripUpdate>> = runCatching {
        val url = tripUpdatesUrl?.takeIf { it.isNotBlank() } ?: return@runCatching emptyList()
        val bytes = fetchBytes(url)
        GtfsRtProtoDecoder.decodeFeed(bytes).tripUpdates
    }

    override suspend fun fetchAlerts(): Result<List<ServiceAlert>> = runCatching {
        val url = alertsUrl?.takeIf { it.isNotBlank() } ?: return@runCatching emptyList()
        val bytes = fetchBytes(url)
        val feed = GtfsRtProtoDecoder.decodeFeed(bytes)

        feed.alerts.map { alert ->
            val firstPeriod = alert.activePeriods.firstOrNull()
            ServiceAlert(
                id = "gtfsrt_${regionId}_${alert.entityId.ifBlank { alert.headerText.hashCode().toString() }}",
                regionId = regionId,
                title = alert.headerText,
                description = alert.descriptionText,
                severity = alert.severity,
                effect = alert.effect,
                affectedRouteShortNames = alert.routeIds.mapNotNull { routeShortNameResolver(it) ?: it }.distinct(),
                affectedStopIds = alert.stopIds,
                activeFromEpochMs = firstPeriod?.startEpochSec?.let { it * 1_000L },
                activeUntilEpochMs = firstPeriod?.endEpochSec?.let { it * 1_000L },
                url = alert.url,
            )
        }
    }

    private suspend fun loadTripDelaysSafe(): Map<String, Int> {
        if (tripUpdatesUrl.isNullOrBlank()) return emptyMap()
        return fetchTripUpdates()
            .getOrDefault(emptyList())
            .mapNotNull { tu ->
                val tid = tu.tripId ?: return@mapNotNull null
                val delay = tu.delaySeconds ?: return@mapNotNull null
                tid to delay
            }
            .toMap()
    }

    private suspend fun fetchBytes(url: String): ByteArray {
        val response = httpClient.get(url)
        check(response.status.isSuccess()) {
            "GTFS-RT feed $url returned HTTP ${response.status.value}"
        }
        return response.readRawBytes()
    }
}
