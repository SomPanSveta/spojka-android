package dev.spojka.transit.feature.search

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dev.spojka.transit.core.database.meta.CommuteWatchEntity
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.TransferRisk
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.TimeUnit

data class CommuteWatchEvaluation(
    val shouldNotify: Boolean,
    val hasCanceledLeg: Boolean,
    val hasAtRiskTransfer: Boolean,
    val maxDelayMinutes: Int,
    val relevantAlerts: List<ServiceAlert>,
    val itinerary: Itinerary?,
)

/**
 * Pure Kotlin evaluator for "Dochádzkový strážca" (Commute Watch):
 *  - checks weekday bitmask (`Mon=1 .. Sun=64`), departure lead window
 *    `[departureMinutesOfDay - leadMinutes, departureMinutesOfDay]`, and daily deduplication
 *    via `lastNotifiedDateIso`
 *  - inspects the planned [Itinerary] and live [ServiceAlert]s to determine whether to alert
 */
object CommuteWatchEvaluator {

    const val WEEKDAYS_MASK: Int = CommuteWatchEntity.WEEKDAYS_MASK
    const val EVERY_DAY_MASK: Int =
        CommuteWatchEntity.DAY_MON or
            CommuteWatchEntity.DAY_TUE or
            CommuteWatchEntity.DAY_WED or
            CommuteWatchEntity.DAY_THU or
            CommuteWatchEntity.DAY_FRI or
            CommuteWatchEntity.DAY_SAT or
            CommuteWatchEntity.DAY_SUN

    fun dayOfWeekBit(dayOfWeek: DayOfWeek): Int = when (dayOfWeek) {
        DayOfWeek.MONDAY -> CommuteWatchEntity.DAY_MON
        DayOfWeek.TUESDAY -> CommuteWatchEntity.DAY_TUE
        DayOfWeek.WEDNESDAY -> CommuteWatchEntity.DAY_WED
        DayOfWeek.THURSDAY -> CommuteWatchEntity.DAY_THU
        DayOfWeek.FRIDAY -> CommuteWatchEntity.DAY_FRI
        DayOfWeek.SATURDAY -> CommuteWatchEntity.DAY_SAT
        DayOfWeek.SUNDAY -> CommuteWatchEntity.DAY_SUN
    }

    fun isWatchDue(
        watch: CommuteWatchEntity,
        today: LocalDate,
        nowMinutesOfDay: Int,
    ): Boolean {
        if (!watch.enabled) return false
        val todayIso = today.toString()
        if (watch.lastNotifiedDateIso == todayIso) return false

        val dayBit = dayOfWeekBit(today.dayOfWeek)
        if ((watch.daysOfWeekMask and dayBit) == 0) return false

        val lead = watch.leadMinutes.coerceAtLeast(1)
        val windowStart = watch.departureMinutesOfDay - lead
        val windowEnd = watch.departureMinutesOfDay
        return nowMinutesOfDay in windowStart..windowEnd
    }

    fun evaluateRoute(
        watch: CommuteWatchEntity,
        itinerary: Itinerary?,
        alerts: List<ServiceAlert>,
    ): CommuteWatchEvaluation {
        if (itinerary == null) {
            return CommuteWatchEvaluation(
                shouldNotify = false,
                hasCanceledLeg = false,
                hasAtRiskTransfer = false,
                maxDelayMinutes = 0,
                relevantAlerts = emptyList(),
                itinerary = null,
            )
        }

        val hasCanceledLeg = itinerary.hasCanceledLeg
        val hasAtRiskTransfer = itinerary.hasAtRiskTransfer ||
            itinerary.legs.any { it.transferRisk != TransferRisk.SAFE }

        val maxDelaySec = itinerary.transitLegs
            .mapNotNull { it.delaySeconds }
            .maxOrNull()
            ?.coerceAtLeast(0)
            ?: 0
        val maxDelayMinutes = maxDelaySec / 60

        val affectedLines = itinerary.transitLegs
            .map { it.routeShortName }
            .filter { it.isNotBlank() }
            .toSet()

        val relevantAlerts = if (affectedLines.isEmpty()) {
            emptyList()
        } else {
            alerts.filter { alert ->
                alert.affectedRouteShortNames.any { it in affectedLines }
            }
        }

        val threshold = watch.delayThresholdMinutes.coerceAtLeast(1)
        val shouldNotify = hasCanceledLeg ||
            hasAtRiskTransfer ||
            maxDelayMinutes >= threshold ||
            relevantAlerts.isNotEmpty()

        return CommuteWatchEvaluation(
            shouldNotify = shouldNotify,
            hasCanceledLeg = hasCanceledLeg,
            hasAtRiskTransfer = hasAtRiskTransfer,
            maxDelayMinutes = maxDelayMinutes,
            relevantAlerts = relevantAlerts,
            itinerary = itinerary,
        )
    }

    fun formatMinutesOfDay(minutesOfDay: Int): String {
        val clamped = ((minutesOfDay % 1440) + 1440) % 1440
        val h = clamped / 60
        val m = clamped % 60
        return "%02d:%02d".format(h, m)
    }
}

/**
 * Schedules or cancels the periodic 15-minute WorkManager job powering Commute Watch.
 */
object CommuteWatchScheduler {

    const val WORK_NAME = "spoj_commute_watch_periodic"

    fun syncSchedule(context: Context, hasEnabledWatches: Boolean) {
        val workManager = runCatching { WorkManager.getInstance(context.applicationContext) }
            .getOrNull() ?: return

        if (hasEnabledWatches) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<CommuteWatchWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        } else {
            workManager.cancelUniqueWork(WORK_NAME)
        }
    }
}
