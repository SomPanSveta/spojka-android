package dev.spojka.transit.feature.search

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.spojka.transit.core.database.meta.CommuteWatchEntity
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.routing.RealtimeItineraryOverlay
import dev.spojka.transit.core.routing.RouteQuery
import dev.spojka.transit.core.routing.RoutingResult
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Periodic WorkManager worker (15-min cadence) powering "Dochádzkový strážca" (Commute Watch).
 * Uses [KoinComponent] so it runs cleanly with WorkManager's default factory without requiring
 * a custom WorkerFactory registration in `:app`.
 */
class CommuteWatchWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    override suspend fun doWork(): Result {
        val repository = runCatching { get<SearchRepository>() }.getOrNull()
            ?: return Result.success()

        val enabledWatches = runCatching { repository.getAllEnabledCommuteWatches() }
            .getOrDefault(emptyList())

        if (enabledWatches.isEmpty()) {
            CommuteWatchScheduler.syncSchedule(applicationContext, hasEnabledWatches = false)
            return Result.success()
        }

        for (watch in enabledWatches) {
            runCatching { evaluateAndNotifyWatch(repository, watch) }
        }

        return Result.success()
    }

    private suspend fun evaluateAndNotifyWatch(
        repository: SearchRepository,
        watch: CommuteWatchEntity,
    ) {
        val tz = repository.getRegionTimezone(watch.regionId)
        val zone = runCatching { ZoneId.of(tz) }.getOrElse { ZoneId.of("Europe/Prague") }
        val nowZdt = ZonedDateTime.now(zone)
        val today = nowZdt.toLocalDate()
        val nowMinutes = nowZdt.hour * 60 + nowZdt.minute

        if (!CommuteWatchEvaluator.isWatchDue(watch, today, nowMinutes)) return

        val pinnedRoute = repository.getPinnedRouteById(watch.regionId, watch.pinnedRouteId) ?: return
        val query = RouteQuery(
            regionId = watch.regionId,
            origin = PinnedRouteMapper.toOriginPlace(pinnedRoute),
            destination = PinnedRouteMapper.toDestinationPlace(pinnedRoute),
            serviceDate = today,
            departureTimeSec = watch.departureMinutesOfDay * 60,
            maxItineraries = 3,
            timezone = tz,
        )

        val routingResult = repository.planRoute(query)
        val baseItinerary = (routingResult as? RoutingResult.Success)?.itineraries?.firstOrNull()
            ?: return

        val affectedLines = baseItinerary.transitLegs.map { it.routeShortName }.toSet()
        val vehicles = repository
            .loadRealtimeVehicles(watch.regionId, affectedLines.ifEmpty { null })
            .getOrDefault(emptyList())
        val delaysByTripId = vehicles
            .filter { it.source == VehiclePositionSource.LIVE_GPS && !it.tripId.isNullOrBlank() && it.delaySeconds != null }
            .associate { it.tripId!! to it.delaySeconds!! }

        val overlaidItinerary = if (delaysByTripId.isNotEmpty()) {
            RealtimeItineraryOverlay.applyDelays(
                itineraries = listOf(baseItinerary),
                delaysByTripId = delaysByTripId,
            ).firstOrNull() ?: baseItinerary
        } else {
            baseItinerary
        }

        val alerts = repository.loadServiceAlerts(watch.regionId).getOrDefault(emptyList())
        val evaluation = CommuteWatchEvaluator.evaluateRoute(watch, overlaidItinerary, alerts)
        if (!evaluation.shouldNotify) return

        postNotification(watch, pinnedRoute, evaluation)
        repository.markCommuteWatchNotified(watch.pinnedRouteId, today.toString())
    }

    private fun postNotification(
        watch: CommuteWatchEntity,
        pinnedRoute: PinnedRoute,
        evaluation: CommuteWatchEvaluation,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val nm = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                applicationContext.getString(R.string.commute_watch_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            )
            nm.createNotificationChannel(channel)
        }

        val routeLabel = watch.label.ifBlank { "${pinnedRoute.originLabel} → ${pinnedRoute.destLabel}" }
        val title = applicationContext.getString(R.string.commute_watch_notif_title, routeLabel)
        val body = when {
            evaluation.hasCanceledLeg -> applicationContext.getString(R.string.commute_watch_notif_canceled)
            evaluation.hasAtRiskTransfer -> applicationContext.getString(R.string.commute_watch_notif_at_risk)
            evaluation.maxDelayMinutes >= watch.delayThresholdMinutes ->
                applicationContext.getString(R.string.commute_watch_notif_delay, evaluation.maxDelayMinutes)
            evaluation.relevantAlerts.isNotEmpty() ->
                applicationContext.getString(
                    R.string.commute_watch_notif_alert,
                    evaluation.relevantAlerts.first().title,
                )
            else -> applicationContext.getString(R.string.commute_watch_notif_at_risk)
        }

        val baseReqCode = (4300 + (watch.pinnedRouteId % 10_000L).toInt())
        val openDeepLink = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("spojka://route/pinned/${watch.pinnedRouteId}"),
        ).apply {
            `package` = applicationContext.packageName
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val contentPending = PendingIntent.getActivity(
            applicationContext,
            baseReqCode,
            openDeepLink,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val altDeepLink = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("spojka://route/pinned/${watch.pinnedRouteId}?alternative=1"),
        ).apply {
            `package` = applicationContext.packageName
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val altPending = PendingIntent.getActivity(
            applicationContext,
            baseReqCode + 10_000,
            altDeepLink,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val altAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_directions,
            applicationContext.getString(R.string.action_find_alternative),
            altPending,
        ).build()

        val wearableExtender = NotificationCompat.WearableExtender()
            .addAction(altAction)
            .setBridgeTag("spojka_commute_watch")

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentPending)
            .addAction(altAction)
            .extend(wearableExtender)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .build()

        runCatching { nm.notify(baseReqCode, notification) }
    }

    companion object {
        const val CHANNEL_ID = "spoj_commute_watch_alerts"
    }
}
