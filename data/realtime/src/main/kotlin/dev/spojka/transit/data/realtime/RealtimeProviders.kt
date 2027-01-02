package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.TripDelayUpdate
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource

/**
 * Provides vehicle positions for a transit region (either LIVE_GPS or SCHEDULE_ESTIMATED).
 */
interface RealtimeVehicleProvider {
    val regionId: String
    val source: VehiclePositionSource

    suspend fun fetchVehicles(
        bbox: BoundingBox? = null,
        routeShortNames: Set<String>? = null,
    ): Result<List<VehiclePosition>>
}

/**
 * Provides service alerts / disruptions (výluky / mimoriadnosti) for a transit region.
 */
interface ServiceAlertProvider {
    val regionId: String

    suspend fun fetchAlerts(): Result<List<ServiceAlert>>
}

/**
 * Resolves live vs schedule-interpolated vehicle providers and service alerts by region ID.
 * If a region has no live GPS feed (e.g. Trenčín MHD) or its live endpoint fails, automatically
 * falls back to the schedule-estimated provider when registered.
 */
class RealtimeRegistry(
    liveVehicleProviders: List<RealtimeVehicleProvider> = emptyList(),
    estimatedVehicleProviders: List<RealtimeVehicleProvider> = emptyList(),
    alertProviders: List<ServiceAlertProvider> = emptyList(),
) {
    private val liveByRegion = liveVehicleProviders.associateBy { it.regionId }
    private val estimatedByRegion = estimatedVehicleProviders.associateBy { it.regionId }
    private val alertsByRegion = alertProviders.associateBy { it.regionId }

    fun hasLiveVehicles(regionId: String): Boolean = liveByRegion.containsKey(regionId)

    fun hasServiceAlerts(regionId: String): Boolean = alertsByRegion.containsKey(regionId)

    fun hasLiveScheduleMismatch(regionId: String): Boolean =
        (liveByRegion[regionId] as? GtfsRtRealtimeProvider)?.hasScheduleMismatch == true

    suspend fun clearCacheForRegion(regionId: String) {
        (liveByRegion[regionId] as? GtfsRtRealtimeProvider)?.clearCache()
    }

    suspend fun getVehicles(
        regionId: String,
        bbox: BoundingBox? = null,
        routeShortNames: Set<String>? = null,
        allowEstimatedFallback: Boolean = true,
    ): Result<List<VehiclePosition>> {
        val live = liveByRegion[regionId]
        if (live != null) {
            val liveResult = live.fetchVehicles(bbox, routeShortNames)
            if (liveResult.isSuccess) {
                return liveResult
            }
            if (!allowEstimatedFallback) {
                return liveResult
            }
        }

        val estimated = estimatedByRegion[regionId]
        if (allowEstimatedFallback && estimated != null) {
            return estimated.fetchVehicles(bbox, routeShortNames)
        }

        return Result.success(emptyList())
    }

    suspend fun getAlerts(regionId: String): Result<List<ServiceAlert>> {
        val provider = alertsByRegion[regionId] ?: return Result.success(emptyList())
        return provider.fetchAlerts()
    }

    suspend fun getTripUpdates(regionId: String): Result<List<TripDelayUpdate>> {
        val provider = liveByRegion[regionId] as? GtfsRtRealtimeProvider
            ?: return Result.success(emptyList())
        return provider.fetchTripDelayUpdates()
    }
}
