package dev.spojka.transit.feature.departures

import androidx.compose.runtime.Immutable
import dev.spojka.transit.core.model.associateByTripId
import dev.spojka.transit.core.database.region.StopTimetableGrid
import dev.spojka.transit.core.database.region.TripTimelineStop
import dev.spojka.transit.core.model.BrnoFleetClassifier
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.GtfsStopIdNormalizer
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.OccupancyStatus
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.TextNormalizer
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.data.realtime.ElevatorOutageProvider
import kotlin.math.max

@Immutable
data class DepartureFilterState(
    val selectedLine: String? = null,
    val selectedHeadsign: String? = null,
    val selectedPlatform: String? = null,
) {
    val hasActiveFilter: Boolean
        get() = selectedLine != null || selectedHeadsign != null || selectedPlatform != null
}

@Immutable
data class DepartureRowUiModel(
    val departure: Departure,
    val liveEffectiveTimeSec: Int,
    val delaySeconds: Int?,
    val isRealtime: Boolean,
    val countdownMinutes: Int,
    val formattedClockTime: String,
    val vehicleId: String? = null,
    val vehicleSource: VehiclePositionSource? = null,
    val isLowFloor: Boolean = departure.wheelchairAccessible,
    val hasAirConditioning: Boolean = false,
    val bikesAllowed: Boolean = departure.bikesAllowed,
    val hasWifi: Boolean = false,
    val occupancyStatus: OccupancyStatus = departure.occupancyStatus,
    val isCanceled: Boolean = departure.isCanceled,
)

enum class DepartureOccupancyLevel {
    NONE,
    MANY_SEATS,
    FEW_SEATS,
    STANDING,
    FULL,
}

enum class TripStopStatus {
    PASSED,
    CURRENT,
    UPCOMING,
}

@Immutable
data class TripTimelineRowUiModel(
    val stop: TripTimelineStop,
    val status: TripStopStatus,
    val liveArrivalSec: Int,
    val liveDepartureSec: Int,
    val delaySeconds: Int?,
    val isRealtime: Boolean,
    val formattedTime: String,
)

@Immutable
data class TimetableMinuteCell(
    val minute: Int,
    val isNextDeparture: Boolean,
)

@Immutable
data class TimetableHourRow(
    val hour: Int,
    val minutes: List<TimetableMinuteCell>,
)

/**
 * Pure Kotlin business logic for Departure Board filtering, live delay overlay,
 * contextual service alerts matching, Trip Timeline state computation, and Stop-Pole Timetable grid.
 */
object DeparturesLogic {

    /**
     * Overlays live vehicle delays onto scheduled departures cleanly without mutating the input list.
     * Exact `tripId` matches take priority; if no exact `tripId` match exists, falls back to matching
     * a live GPS vehicle on the same `routeShortName` and compatible headsign.
     *
     * Departures remain sorted by their live effective departure time (with scheduled time as stable tie-breaker).
     */
    fun mergeLiveDelays(
        scheduled: List<Departure>,
        vehicles: List<VehiclePosition>,
        nowSec: Int,
        canceledTripIds: Set<String> = emptySet(),
    ): List<DepartureRowUiModel> {
        val vehiclesByTripId = vehicles.associateByTripId()

        val liveGpsByLine = vehicles
            .filter { it.source == VehiclePositionSource.LIVE_GPS && !it.isCanceled }
            .groupBy { it.routeShortName }

        return scheduled.mapIndexed { index, dep ->
            val exactTripVehicle = vehiclesByTripId[dep.tripId]
            val matchedVehicle = exactTripVehicle
                ?: liveGpsByLine[dep.routeShortName]?.let { candidates ->
                    val depHeadsignNorm = TextNormalizer.toAsciiLowercase(dep.headsign)
                    candidates.firstOrNull { v ->
                        val vHeadsign = v.headsign
                        vHeadsign.isNullOrBlank() ||
                            TextNormalizer.toAsciiLowercase(vHeadsign) == depHeadsignNorm
                    }
                }

            val isCanceled = dep.isCanceled ||
                dep.tripId in canceledTripIds ||
                (exactTripVehicle?.source == VehiclePositionSource.LIVE_GPS && exactTripVehicle.isCanceled)
            val isLiveGps = matchedVehicle?.source == VehiclePositionSource.LIVE_GPS
            val delaySec = if (isCanceled) null else if (isLiveGps) matchedVehicle?.delaySeconds else dep.delaySeconds
            val isRealtime = isCanceled || (isLiveGps && delaySec != null) || dep.isRealtime
            val liveEffectiveSec = if (isCanceled) dep.effectiveTimeSec else dep.effectiveTimeSec + (delaySec ?: 0)
            val remainingSec = liveEffectiveSec - nowSec
            val countdownMin = if (remainingSec <= 0) 0 else remainingSec / 60
            val resolvedOccupancy = if (isLiveGps && !isCanceled) {
                matchedVehicle?.occupancyStatus
                    ?.takeIf { it != OccupancyStatus.UNKNOWN }
                    ?: dep.occupancyStatus
            } else {
                dep.occupancyStatus
            }
            val enrichedDeparture = if (
                resolvedOccupancy != dep.occupancyStatus ||
                delaySec != dep.delaySeconds ||
                isRealtime != dep.isRealtime ||
                isCanceled != dep.isCanceled
            ) {
                dep.copy(
                    delaySeconds = delaySec,
                    isRealtime = isRealtime,
                    isCanceled = isCanceled,
                    occupancyStatus = resolvedOccupancy,
                )
            } else {
                dep
            }

            IndexedValue(
                index = index,
                value = DepartureRowUiModel(
                    departure = enrichedDeparture,
                    liveEffectiveTimeSec = liveEffectiveSec,
                    delaySeconds = delaySec,
                    isRealtime = isRealtime,
                    countdownMinutes = max(0, countdownMin),
                    formattedClockTime = GtfsTime.formatToDisplayTime(liveEffectiveSec),
                    vehicleId = matchedVehicle?.vehicleId,
                    vehicleSource = matchedVehicle?.source,
                    isLowFloor = matchedVehicle?.isLowFloor ?: dep.wheelchairAccessible,
                    hasAirConditioning = matchedVehicle?.let { BrnoFleetClassifier.classify(it)?.hasAirConditioning } == true,
                    bikesAllowed = dep.bikesAllowed,
                    occupancyStatus = resolvedOccupancy,
                    isCanceled = isCanceled,
                ),
            )
        }
            .sortedWith(
                compareBy<IndexedValue<DepartureRowUiModel>> { it.value.liveEffectiveTimeSec }
                    .thenBy { it.value.departure.effectiveTimeSec }
                    .thenBy { it.index }
            )
            .map { it.value }
    }

    fun applyFilters(
        rows: List<DepartureRowUiModel>,
        filter: DepartureFilterState,
    ): List<DepartureRowUiModel> {
        if (!filter.hasActiveFilter) return rows
        return rows.filter { row ->
            val dep = row.departure
            val lineOk = filter.selectedLine == null || dep.routeShortName == filter.selectedLine
            val headsignOk = filter.selectedHeadsign == null || dep.headsign == filter.selectedHeadsign
            val platformOk = filter.selectedPlatform == null || dep.platformCode == filter.selectedPlatform
            lineOk && headsignOk && platformOk
        }
    }

    fun filterRelevantAlerts(
        alerts: List<ServiceAlert>,
        stopIds: Set<String>,
        departingLines: Set<String>,
    ): List<ServiceAlert> {
        if (alerts.isEmpty()) return emptyList()
        return alerts.filter { alert ->
            val affectsStop = alert.affectedStopIds.any { it in stopIds }
            val affectsLine = alert.affectedRouteShortNames.any { it in departingLines }
            affectsStop || affectsLine
        }
    }

    fun filterElevatorOutagesForStop(
        outages: List<ElevatorOutage>,
        stopName: String,
    ): List<ElevatorOutage> = ElevatorOutageProvider.forStationName(outages, stopName)

    fun classifyOccupancy(status: OccupancyStatus): DepartureOccupancyLevel = when (status) {
        OccupancyStatus.UNKNOWN -> DepartureOccupancyLevel.NONE
        OccupancyStatus.EMPTY,
        OccupancyStatus.MANY_SEATS_AVAILABLE -> DepartureOccupancyLevel.MANY_SEATS
        OccupancyStatus.FEW_SEATS_AVAILABLE -> DepartureOccupancyLevel.FEW_SEATS
        OccupancyStatus.STANDING_ROOM_ONLY -> DepartureOccupancyLevel.STANDING
        OccupancyStatus.CRUSHED_STANDING_ROOM_ONLY,
        OccupancyStatus.FULL,
        OccupancyStatus.NOT_ACCEPTING_PASSENGERS -> DepartureOccupancyLevel.FULL
    }

    /**
     * Classifies each stop in a trip's vertical timeline as PASSED, CURRENT, or UPCOMING
     * and propagates live vehicle delay to upcoming ETAs.
     */
    fun buildTripTimelineRows(
        stops: List<TripTimelineStop>,
        nowSec: Int,
        matchedVehicle: VehiclePosition? = null,
    ): List<TripTimelineRowUiModel> {
        if (stops.isEmpty()) return emptyList()
        val ordered = stops.sortedBy { it.stopSequence }
        val isLiveGps = matchedVehicle?.source == VehiclePositionSource.LIVE_GPS
        val delaySec = if (isLiveGps) matchedVehicle?.delaySeconds else null
        val appliedDelay = delaySec ?: 0

        // Determine current stop index from vehicle telemetry (supporting zero-padded KORDIS stop IDs)
        val currentIdx: Int = run {
            val vehicleNextId = matchedVehicle?.nextStopId
            if (!vehicleNextId.isNullOrBlank()) {
                val normNext = GtfsStopIdNormalizer.normalize(vehicleNextId)
                val idx = ordered.indexOfFirst { GtfsStopIdNormalizer.normalize(it.stopId) == normNext }
                if (idx >= 0) return@run idx
            }
            val vehicleLastId = matchedVehicle?.lastStopId
            if (!vehicleLastId.isNullOrBlank()) {
                val normLast = GtfsStopIdNormalizer.normalize(vehicleLastId)
                val lastIdx = ordered.indexOfFirst { GtfsStopIdNormalizer.normalize(it.stopId) == normLast }
                if (lastIdx >= 0) {
                    // In GTFS-RT (KORDIS, PID, ZSR), `VehiclePosition.stop_id` already names the
                    // current stop (STOPPED_AT) or target next stop (IN_TRANSIT_TO), matching MapViewModel.
                    return@run lastIdx
                }
            }
            val firstNotPassed = ordered.indexOfFirst { stop ->
                (stop.departureSec + appliedDelay) >= nowSec
            }
            if (firstNotPassed >= 0) firstNotPassed else ordered.lastIndex
        }

        return ordered.mapIndexed { idx, stop ->
            val status = when {
                idx < currentIdx -> TripStopStatus.PASSED
                idx == currentIdx -> TripStopStatus.CURRENT
                else -> TripStopStatus.UPCOMING
            }
            val liveArr = stop.arrivalSec + appliedDelay
            val liveDep = stop.departureSec + appliedDelay
            TripTimelineRowUiModel(
                stop = stop,
                status = status,
                liveArrivalSec = liveArr,
                liveDepartureSec = liveDep,
                delaySeconds = delaySec,
                isRealtime = isLiveGps && delaySec != null,
                formattedTime = GtfsTime.formatToDisplayTime(liveDep),
            )
        }
    }

    /**
     * Computes the initial scroll index for the Trip Timeline list so the user immediately sees
     * 1 recently passed stop for context followed by the highlighted CURRENT vehicle stop.
     */
    fun initialTimelineScrollIndex(rows: List<TripTimelineRowUiModel>): Int {
        val currentIdx = rows.indexOfFirst { it.status == TripStopStatus.CURRENT }
        return if (currentIdx > 0) currentIdx - 1 else 0
    }

    /**
     * Converts a [StopTimetableGrid] into sorted hour rows and highlights the single
     * next departure at or after [nowSec] (if provided).
     */
    fun buildStopPoleGridRows(
        grid: StopTimetableGrid,
        nowSec: Int? = null,
    ): List<TimetableHourRow> {
        if (grid.departuresByHour.isEmpty()) return emptyList()

        val nowMinuteOfDay = nowSec?.let {
            val wrapped = ((it % GtfsTime.SECONDS_PER_DAY) + GtfsTime.SECONDS_PER_DAY) % GtfsTime.SECONDS_PER_DAY
            wrapped / 60
        }

        var nextHighlightKey: Pair<Int, Int>? = null
        if (nowMinuteOfDay != null) {
            outer@ for ((hour, mins) in grid.departuresByHour.entries.sortedBy { it.key }) {
                for (m in mins.sorted()) {
                    if (hour * 60 + m >= nowMinuteOfDay) {
                        nextHighlightKey = hour to m
                        break@outer
                    }
                }
            }
        }

        return grid.departuresByHour.entries
            .sortedBy { it.key }
            .map { (hour, mins) ->
                TimetableHourRow(
                    hour = hour,
                    minutes = mins.sorted().map { minute ->
                        TimetableMinuteCell(
                            minute = minute,
                            isNextDeparture = nextHighlightKey == (hour to minute),
                        )
                    },
                )
            }
    }
}
