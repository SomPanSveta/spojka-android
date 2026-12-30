package dev.spojka.transit.feature.departures

import dev.spojka.transit.core.database.region.StopTimetableGrid
import dev.spojka.transit.core.database.region.TripTimelineStop
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.TextNormalizer
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import kotlin.math.max

data class DepartureFilterState(
    val selectedLine: String? = null,
    val selectedHeadsign: String? = null,
    val selectedPlatform: String? = null,
) {
    val hasActiveFilter: Boolean
        get() = selectedLine != null || selectedHeadsign != null || selectedPlatform != null
}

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
)

enum class TripStopStatus {
    PASSED,
    CURRENT,
    UPCOMING,
}

data class TripTimelineRowUiModel(
    val stop: TripTimelineStop,
    val status: TripStopStatus,
    val liveArrivalSec: Int,
    val liveDepartureSec: Int,
    val delaySeconds: Int?,
    val isRealtime: Boolean,
    val formattedTime: String,
)

data class TimetableMinuteCell(
    val minute: Int,
    val isNextDeparture: Boolean,
)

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
    ): List<DepartureRowUiModel> {
        val vehiclesByTripId = vehicles
            .filter { !it.tripId.isNullOrBlank() }
            .associateBy { it.tripId!! }

        val liveGpsByLine = vehicles
            .filter { it.source == VehiclePositionSource.LIVE_GPS }
            .groupBy { it.routeShortName }

        return scheduled.mapIndexed { index, dep ->
            val matchedVehicle = vehiclesByTripId[dep.tripId]
                ?: liveGpsByLine[dep.routeShortName]?.firstOrNull { v ->
                    v.headsign.isNullOrBlank() ||
                        TextNormalizer.toAsciiLowercase(v.headsign!!) ==
                        TextNormalizer.toAsciiLowercase(dep.headsign)
                }

            val isLiveGps = matchedVehicle?.source == VehiclePositionSource.LIVE_GPS
            val delaySec = if (isLiveGps) matchedVehicle?.delaySeconds else dep.delaySeconds
            val isRealtime = (isLiveGps && delaySec != null) || dep.isRealtime
            val liveEffectiveSec = dep.effectiveTimeSec + (delaySec ?: 0)
            val remainingSec = liveEffectiveSec - nowSec
            val countdownMin = if (remainingSec <= 0) 0 else remainingSec / 60

            IndexedValue(
                index = index,
                value = DepartureRowUiModel(
                    departure = dep,
                    liveEffectiveTimeSec = liveEffectiveSec,
                    delaySeconds = delaySec,
                    isRealtime = isRealtime,
                    countdownMinutes = max(0, countdownMin),
                    formattedClockTime = GtfsTime.formatToDisplayTime(liveEffectiveSec),
                    vehicleId = matchedVehicle?.vehicleId,
                    vehicleSource = matchedVehicle?.source,
                    isLowFloor = matchedVehicle?.isLowFloor ?: dep.wheelchairAccessible,
                    bikesAllowed = dep.bikesAllowed,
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

        // Determine current stop index from vehicle telemetry if available, else from live clock time
        val currentIdx: Int = run {
            val vehicleNextId = matchedVehicle?.nextStopId
            if (!vehicleNextId.isNullOrBlank()) {
                val idx = ordered.indexOfFirst { it.stopId == vehicleNextId }
                if (idx >= 0) return@run idx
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
