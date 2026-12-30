package dev.spoj.transit.feature.search

import dev.spoj.transit.core.routing.Itinerary
import dev.spoj.transit.core.routing.ItineraryLeg
import dev.spoj.transit.core.routing.RoutePlace
import dev.spoj.transit.data.realtime.GeoMath
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.math.max
import kotlin.math.roundToInt

enum class SearchTimeMode {
    NOW,
    DEPART_AT,
    ARRIVE_BY,
}

data class SearchTimeSelection(
    val mode: SearchTimeMode = SearchTimeMode.NOW,
    val serviceDate: LocalDate,
    val timeSec: Int,
) {
    fun plusMinutes(minutes: Int): SearchTimeSelection {
        val total = timeSec + minutes * 60
        return if (total >= 86_400) {
            copy(
                mode = if (mode == SearchTimeMode.NOW) SearchTimeMode.DEPART_AT else mode,
                serviceDate = serviceDate.plusDays(1),
                timeSec = total - 86_400,
            )
        } else {
            copy(
                mode = if (mode == SearchTimeMode.NOW) SearchTimeMode.DEPART_AT else mode,
                timeSec = total,
            )
        }
    }

    companion object {
        fun now(zonedNow: ZonedDateTime): SearchTimeSelection = SearchTimeSelection(
            mode = SearchTimeMode.NOW,
            serviceDate = zonedNow.toLocalDate(),
            timeSec = zonedNow.toLocalTime().toSecondOfDay(),
        )

        fun tomorrowMorning(zonedNow: ZonedDateTime, hour: Int = 7, minute: Int = 30): SearchTimeSelection =
            SearchTimeSelection(
                mode = SearchTimeMode.DEPART_AT,
                serviceDate = zonedNow.toLocalDate().plusDays(1),
                timeSec = LocalTime.of(hour, minute).toSecondOfDay(),
            )
    }
}

/**
 * Pure Kotlin compass helper producing Czech/Slovak 8-point cardinal labels (`S`, `SV`, `V`, `JV`, `J`, `JZ`, `Z`, `SZ`).
 */
object CompassHelper {
    private val LABELS = listOf("S", "SV", "V", "JV", "J", "JZ", "Z", "SZ")

    fun bearingDegrees(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): Float =
        GeoMath.bearingDegrees(fromLat, fromLon, toLat, toLon)

    fun cardinalLabel(bearingDegrees: Float): String {
        val normalized = ((bearingDegrees % 360f) + 360f) % 360f
        val idx = ((normalized + 22.5f) / 45f).toInt() % 8
        return LABELS[idx]
    }
}

fun RoutePlace.displayLabel(myLocationLabel: String = "Moja poloha"): String = when (this) {
    is RoutePlace.StopPlace -> stopName
    is RoutePlace.StationGroupPlace -> stationName
    is RoutePlace.CoordinatePlace -> label?.takeIf { it.isNotBlank() } ?: myLocationLabel
}

data class TripCompanionSnapshot(
    val itinerary: Itinerary,
    val activeTransitLegIndex: Int,
    val routeShortName: String,
    val headsign: String,
    val targetStopName: String,
    val isTransferTarget: Boolean,
    val remainingStopsCount: Int,
    val minutesToTarget: Int,
    val isApproachingTarget: Boolean,
    val isCompleted: Boolean = false,
    val totalStopsCount: Int = 1,
    val completedStopsCount: Int = 0,
)

/**
 * Pure Kotlin engine tracking active itinerary progress for the "Idem týmto spojom" Trip Companion.
 */
object TripCompanionTracker {

    const val APPROACHING_DISTANCE_METERS = 250.0
    const val APPROACHING_MINUTES_THRESHOLD = 2

    fun evaluateProgress(
        itinerary: Itinerary,
        nowSec: Int,
        currentLat: Double? = null,
        currentLon: Double? = null,
    ): TripCompanionSnapshot? {
        val transitLegs = itinerary.transitLegs
        if (transitLegs.isEmpty()) return null

        val activeIndex = transitLegs.indexOfFirst { nowSec <= it.endTimeSec }
        if (activeIndex < 0) {
            val last = transitLegs.last()
            val lastTotalStops = (last.intermediateStops.size + 1).coerceAtLeast(1)
            return TripCompanionSnapshot(
                itinerary = itinerary,
                activeTransitLegIndex = transitLegs.lastIndex,
                routeShortName = last.routeShortName,
                headsign = last.headsign,
                targetStopName = last.toStopName,
                isTransferTarget = false,
                remainingStopsCount = 0,
                minutesToTarget = 0,
                isApproachingTarget = false,
                isCompleted = true,
                totalStopsCount = lastTotalStops,
                completedStopsCount = lastTotalStops,
            )
        }

        val leg = transitLegs[activeIndex]
        val isTransfer = activeIndex < transitLegs.lastIndex

        // Total stops to pass on this leg = intermediate stops + final alighting/transfer stop
        val totalStops = (leg.intermediateStops.size + 1).coerceAtLeast(1)
        // Count intermediate stops still ahead + the target alighting stop itself
        val remainingIntermediates = leg.intermediateStops.count { it.arrivalSec > nowSec }
        val remainingStops = remainingIntermediates + 1
        val completedStops = (totalStops - remainingStops).coerceIn(0, totalStops)

        val remainingSec = max(0, leg.endTimeSec - nowSec)
        val minutesToTarget = (remainingSec / 60.0).roundToInt()

        val nearByGps = if (
            currentLat != null &&
            currentLon != null &&
            leg.toLat > 1.0 &&
            leg.toLon > 1.0
        ) {
            GeoMath.haversineMeters(currentLat, currentLon, leg.toLat, leg.toLon) <= APPROACHING_DISTANCE_METERS
        } else {
            false
        }

        val isApproaching = remainingStops <= 1 ||
            minutesToTarget <= APPROACHING_MINUTES_THRESHOLD ||
            nearByGps

        return TripCompanionSnapshot(
            itinerary = itinerary,
            activeTransitLegIndex = activeIndex,
            routeShortName = leg.routeShortName,
            headsign = leg.headsign,
            targetStopName = leg.toStopName,
            isTransferTarget = isTransfer,
            remainingStopsCount = remainingStops,
            minutesToTarget = minutesToTarget,
            isApproachingTarget = isApproaching,
            isCompleted = false,
            totalStopsCount = totalStops,
            completedStopsCount = completedStops,
        )
    }
}

/**
 * Deduplicating one-shot trigger gate for approaching-alight/transfer alerts & haptic feedback.
 * Guarantees at most one trigger per transit leg so repeated ticks never spam vibrations.
 */
class TripCompanionAlertGate {
    private val alertedLegIndices = mutableSetOf<Int>()

    fun shouldTriggerAlightAlert(snapshot: TripCompanionSnapshot): Boolean {
        if (snapshot.isCompleted) return false
        if (!snapshot.isApproachingTarget) return false
        return alertedLegIndices.add(snapshot.activeTransitLegIndex)
    }

    fun reset() {
        alertedLegIndices.clear()
    }
}

/**
 * Shared in-process state holder allowing [TripCompanionService] and Compose UI to stay in sync.
 */
object TripCompanionStateHolder {
    private val _activeTrip = MutableStateFlow<TripCompanionSnapshot?>(null)
    val activeTrip: StateFlow<TripCompanionSnapshot?> = _activeTrip.asStateFlow()

    fun update(snapshot: TripCompanionSnapshot?) {
        _activeTrip.value = snapshot
    }

    fun clear() {
        _activeTrip.value = null
    }
}
