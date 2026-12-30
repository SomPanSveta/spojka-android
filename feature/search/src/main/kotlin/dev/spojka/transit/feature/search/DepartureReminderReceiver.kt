package dev.spojka.transit.feature.search

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.spojka.transit.core.model.WearDepartureItem
import dev.spojka.transit.core.model.WearNotificationFormatter
import dev.spojka.transit.core.routing.Itinerary
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

data class DepartureReminderSpec(
    val triggerAtEpochMillis: Long,
    val leadMinutes: Int,
    val routeShortName: String,
    val stopName: String,
    val headsign: String,
    val requestCode: Int,
)

sealed interface ReminderScheduleOutcome {
    data class Scheduled(
        val spec: DepartureReminderSpec,
        val isExact: Boolean,
    ) : ReminderScheduleOutcome

    data object DepartureTooSoon : ReminderScheduleOutcome
    data object NoTransitLeg : ReminderScheduleOutcome
    data class Failed(val reason: String) : ReminderScheduleOutcome
}

/**
 * Pure lead-time calculator + Android 8–16 safe [AlarmManager] scheduler for departure reminders.
 */
object DepartureReminderScheduler {

    const val ACTION_DEPARTURE_REMINDER = "dev.spojka.transit.action.DEPARTURE_REMINDER"
    const val EXTRA_LEAD_MINUTES = "extra_lead_minutes"
    const val EXTRA_ROUTE_SHORT_NAME = "extra_route_short_name"
    const val EXTRA_STOP_NAME = "extra_stop_name"
    const val EXTRA_HEADSIGN = "extra_headsign"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

    private const val SECONDS_PER_DAY = 86_400

    /**
     * Computes exact trigger time and notification payload for the first transit leg of [itinerary].
     * Returns null when there is no transit leg or the computed trigger time is already in the past.
     */
    fun computeSpec(
        itinerary: Itinerary,
        serviceDate: LocalDate,
        leadMinutes: Int,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): DepartureReminderSpec? {
        val firstLeg = itinerary.transitLegs.firstOrNull() ?: return null
        val sanitizedLead = leadMinutes.coerceAtLeast(1)
        val zone = runCatching { ZoneId.of(itinerary.timezone) }.getOrElse { ZoneId.of("Europe/Prague") }

        val dayOffset = (firstLeg.startTimeSec / SECONDS_PER_DAY).toLong()
        val secOfDay = (firstLeg.startTimeSec % SECONDS_PER_DAY).toLong().coerceAtLeast(0L)
        val departureEpochMillis = serviceDate
            .plusDays(dayOffset)
            .atStartOfDay(zone)
            .plusSeconds(secOfDay)
            .toInstant()
            .toEpochMilli()

        val triggerAtEpochMillis = departureEpochMillis - sanitizedLead * 60_000L
        if (triggerAtEpochMillis <= nowEpochMillis) return null

        val requestCode = buildRequestCode(firstLeg.tripId, serviceDate, sanitizedLead)
        return DepartureReminderSpec(
            triggerAtEpochMillis = triggerAtEpochMillis,
            leadMinutes = sanitizedLead,
            routeShortName = firstLeg.routeShortName,
            stopName = firstLeg.fromStopName,
            headsign = firstLeg.headsign,
            requestCode = requestCode,
        )
    }

    @SuppressLint("MissingPermission")
    fun schedule(
        context: Context,
        itinerary: Itinerary,
        serviceDate: LocalDate,
        leadMinutes: Int,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): ReminderScheduleOutcome {
        if (itinerary.transitLegs.isEmpty()) return ReminderScheduleOutcome.NoTransitLeg
        val spec = computeSpec(itinerary, serviceDate, leadMinutes, nowEpochMillis)
            ?: return ReminderScheduleOutcome.DepartureTooSoon

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return ReminderScheduleOutcome.Failed("AlarmManager unavailable")

        val pendingIntent = buildPendingIntent(context, spec)

        return runCatching {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
            } else {
                true
            }

            var usedExact = false
            if (canExact) {
                val exactAttempt = runCatching {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        spec.triggerAtEpochMillis,
                        pendingIntent,
                    )
                }
                if (exactAttempt.isSuccess) {
                    usedExact = true
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        spec.triggerAtEpochMillis,
                        pendingIntent,
                    )
                }
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    spec.triggerAtEpochMillis,
                    pendingIntent,
                )
            }

            ReminderScheduleOutcome.Scheduled(spec = spec, isExact = usedExact)
        }.getOrElse { err ->
            ReminderScheduleOutcome.Failed(err.message ?: "Failed to schedule alarm")
        }
    }

    fun cancel(
        context: Context,
        itinerary: Itinerary,
        serviceDate: LocalDate,
        leadMinutes: Int,
    ) {
        val firstLeg = itinerary.transitLegs.firstOrNull() ?: return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val requestCode = buildRequestCode(firstLeg.tripId, serviceDate, leadMinutes.coerceAtLeast(1))
        val intent = Intent(context, DepartureReminderReceiver::class.java).apply {
            action = ACTION_DEPARTURE_REMINDER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    internal fun buildRequestCode(tripId: String, serviceDate: LocalDate, leadMinutes: Int): Int {
        val raw = "${tripId}_${serviceDate}_$leadMinutes".hashCode()
        return (raw and 0x7FFF_FFFF).coerceAtLeast(1)
    }

    private fun buildPendingIntent(context: Context, spec: DepartureReminderSpec): PendingIntent {
        val intent = Intent(context, DepartureReminderReceiver::class.java).apply {
            action = ACTION_DEPARTURE_REMINDER
            putExtra(EXTRA_LEAD_MINUTES, spec.leadMinutes)
            putExtra(EXTRA_ROUTE_SHORT_NAME, spec.routeShortName)
            putExtra(EXTRA_STOP_NAME, spec.stopName)
            putExtra(EXTRA_HEADSIGN, spec.headsign)
            putExtra(EXTRA_NOTIFICATION_ID, spec.requestCode)
        }
        return PendingIntent.getBroadcast(
            context,
            spec.requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/**
 * BroadcastReceiver triggered by [DepartureReminderScheduler] to alert the commuter
 * X minutes before their planned transit departure.
 */
class DepartureReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return

        val leadMinutes = intent.getIntExtra(DepartureReminderScheduler.EXTRA_LEAD_MINUTES, 5)
        val routeShortName = intent.getStringExtra(DepartureReminderScheduler.EXTRA_ROUTE_SHORT_NAME).orEmpty()
        val stopName = intent.getStringExtra(DepartureReminderScheduler.EXTRA_STOP_NAME).orEmpty()
        val headsign = intent.getStringExtra(DepartureReminderScheduler.EXTRA_HEADSIGN).orEmpty()
        val notificationId = intent.getIntExtra(
            DepartureReminderScheduler.EXTRA_NOTIFICATION_ID,
            DEFAULT_NOTIFICATION_ID,
        )

        if (routeShortName.isBlank() || stopName.isBlank()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.reminder_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            )
            nm.createNotificationChannel(channel)
        }

        val wearCopy = WearNotificationFormatter.formatDeparture(
            item = WearDepartureItem(
                lineShortName = routeShortName,
                headsign = headsign.ifBlank { stopName },
                countdownMinutes = leadMinutes,
            ),
            languageTag = Locale.getDefault().language,
        )
        val title = wearCopy.title
        val body = context.getString(R.string.reminder_notif_body, leadMinutes, routeShortName, stopName)

        val wearableExtender = NotificationCompat.WearableExtender()
            .setBridgeTag("spojka_departure_reminder")

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .extend(wearableExtender)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        runCatching { nm.notify(notificationId, notification) }
    }

    companion object {
        const val CHANNEL_ID = "spoj_departure_reminders"
        private const val DEFAULT_NOTIFICATION_ID = 4201
    }
}
