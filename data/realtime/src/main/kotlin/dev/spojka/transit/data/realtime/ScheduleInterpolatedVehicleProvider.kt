package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

/**
 * Decoupled data port providing currently active trip snapshots from a local region SQLite DB
 * so [ScheduleInterpolatedVehicleProvider] stays pure JVM and testable without Android dependencies.
 */
interface ActiveTripDataSource {
    suspend fun loadActiveTrips(
        regionId: String,
        serviceDate: LocalDate,
        currentTimeSec: Int,
        routeShortNames: Set<String>?,
    ): List<TripInterpolationInput>
}

/**
 * Offline-capable vehicle position provider that interpolates estimated positions along
 * GTFS `shapes` + `stop_times`. Every vehicle is tagged [VehiclePositionSource.SCHEDULE_ESTIMATED].
 */
class ScheduleInterpolatedVehicleProvider(
    override val regionId: String,
    private val timezone: ZoneId,
    private val dataSource: ActiveTripDataSource,
    private val clock: Clock = Clock.systemUTC(),
) : RealtimeVehicleProvider {

    override val source: VehiclePositionSource = VehiclePositionSource.SCHEDULE_ESTIMATED

    override suspend fun fetchVehicles(
        bbox: BoundingBox?,
        routeShortNames: Set<String>?,
    ): Result<List<VehiclePosition>> = runCatching {
        val nowInstant = clock.instant()
        val zonedNow = nowInstant.atZone(timezone)
        val serviceDate = zonedNow.toLocalDate()
        val currentSec = zonedNow.hour * 3600 + zonedNow.minute * 60 + zonedNow.second
        val epochMs = nowInstant.toEpochMilli()

        val activeTrips = dataSource.loadActiveTrips(
            regionId = regionId,
            serviceDate = serviceDate,
            currentTimeSec = currentSec,
            routeShortNames = routeShortNames,
        )

        activeTrips.mapNotNull { tripInput ->
            val pos = SchedulePositionInterpolator.interpolateTrip(
                input = tripInput,
                currentTimeSec = currentSec,
                nowEpochMs = epochMs,
            ) ?: return@mapNotNull null

            if (bbox != null && !bbox.contains(pos.lat, pos.lon)) {
                return@mapNotNull null
            }
            pos
        }
    }
}
