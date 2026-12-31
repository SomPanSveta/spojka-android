package dev.spojka.transit.feature.search

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.spojka.transit.core.model.WearDepartureItem
import dev.spojka.transit.core.model.WearNotificationFormatter
import dev.spojka.transit.core.routing.Itinerary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.ZoneId
import java.util.Locale

/**
 * Foreground Service powering "Idem týmto spojom" (Trip Companion):
 *  - Persistent notification showing remaining stops count & live countdown to next alight/transfer stop
 *  - High-priority alert notification when approaching alight/transfer stop (deduplicated per leg)
 *  - "Ukončiť sledovanie" stop action button directly on the notification
 */
class TripCompanionService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var trackingJob: Job? = null
    private val alertGate = TripCompanionAlertGate()

    @Volatile
    private var lastLat: Double? = null

    @Volatile
    private var lastLon: Double? = null

    private var locationManager: LocationManager? = null
    private var locationListener: LocationListener? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTrackingAndSelf()
            return START_NOT_STICKY
        }

        val itinerary = activeItineraryRef
        ensureChannels()
        alertGate.reset()
        registerLocationUpdates()

        val initialSnapshot = itinerary?.let { computeSnapshot(it) }
        if (itinerary == null || initialSnapshot == null || initialSnapshot.isCompleted) {
            // Satisfy Android 14+ startForegroundService() contract before stopping immediately
            val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            val placeholder = NotificationCompat.Builder(this, CHANNEL_ONGOING)
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentTitle(getString(R.string.detail_companion_active))
                .build()
            ServiceCompat.startForeground(this, ONGOING_NOTIFICATION_ID, placeholder, fgType)
            stopTrackingAndSelf()
            return START_NOT_STICKY
        }

        TripCompanionStateHolder.update(initialSnapshot)
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            ONGOING_NOTIFICATION_ID,
            buildOngoingNotification(initialSnapshot),
            fgType,
        )

        if (alertGate.shouldTriggerAlightAlert(initialSnapshot)) {
            notifyApproachingAlert(initialSnapshot)
            triggerAlightHaptic()
        }

        trackingJob?.cancel()
        trackingJob = serviceScope.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                val snap = computeSnapshot(itinerary)
                if (snap == null || snap.isCompleted) {
                    stopTrackingAndSelf()
                    break
                }
                TripCompanionStateHolder.update(snap)
                notifyOngoing(snap)

                if (alertGate.shouldTriggerAlightAlert(snap)) {
                    notifyApproachingAlert(snap)
                    triggerAlightHaptic()
                }
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        unregisterLocationUpdates()
        trackingJob?.cancel()
        serviceScope.cancel()
        TripCompanionStateHolder.clear()
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    private fun registerLocationUpdates() {
        val fineGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) return

        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        unregisterLocationUpdates()

        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        val bestLast = providers
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
        if (bestLast != null) {
            lastLat = bestLast.latitude
            lastLon = bestLast.longitude
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                lastLat = location.latitude
                lastLon = location.longitude
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }

        for (provider in providers) {
            runCatching {
                if (lm.isProviderEnabled(provider)) {
                    lm.requestLocationUpdates(
                        provider,
                        GPS_MIN_TIME_MS,
                        GPS_MIN_DISTANCE_M,
                        listener,
                        Looper.getMainLooper(),
                    )
                }
            }
        }
        locationManager = lm
        locationListener = listener
    }

    private fun unregisterLocationUpdates() {
        val lm = locationManager
        val listener = locationListener
        if (lm != null && listener != null) {
            runCatching { lm.removeUpdates(listener) }
        }
        locationListener = null
        locationManager = null
    }

    private fun computeSnapshot(itinerary: Itinerary): TripCompanionSnapshot? {
        val zone = runCatching { ZoneId.of(itinerary.timezone) }.getOrElse { ZoneId.of("Europe/Prague") }
        val rawNowSec = Clock.systemUTC().instant().atZone(zone).toLocalTime().toSecondOfDay()
        val effectiveNowSec = if (itinerary.departureTimeSec >= 86_400 && rawNowSec < 6 * 3600) {
            rawNowSec + 86_400
        } else {
            rawNowSec
        }
        return TripCompanionTracker.evaluateProgress(
            itinerary = itinerary,
            nowSec = effectiveNowSec,
            currentLat = lastLat,
            currentLon = lastLon,
        )
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val ongoing = NotificationChannel(
                CHANNEL_ONGOING,
                getString(R.string.companion_channel_ongoing),
                NotificationManager.IMPORTANCE_LOW,
            )
            val alerts = NotificationChannel(
                CHANNEL_ALERTS,
                getString(R.string.companion_channel_alerts),
                NotificationManager.IMPORTANCE_HIGH,
            )
            nm.createNotificationChannel(ongoing)
            nm.createNotificationChannel(alerts)
        }
    }

    private fun buildStopPendingIntent(): PendingIntent {
        val stopIntent = Intent(this, TripCompanionService::class.java).apply {
            action = ACTION_STOP
        }
        return PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildOngoingNotification(snapshot: TripCompanionSnapshot): Notification {
        val stopPending = buildStopPendingIntent()
        val wearStopAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.companion_wear_stop_short),
            stopPending,
        ).build()

        val activeLeg = snapshot.itinerary.transitLegs.getOrNull(snapshot.activeTransitLegIndex)
        val nextLeg = snapshot.itinerary.transitLegs.getOrNull(snapshot.activeTransitLegIndex + 1)
        val delayMin = activeLeg?.delaySeconds?.let { it / 60 } ?: 0
        val wearCopy = WearNotificationFormatter.formatDeparture(
            item = WearDepartureItem(
                lineShortName = snapshot.routeShortName,
                headsign = snapshot.targetStopName,
                countdownMinutes = snapshot.minutesToTarget,
                delayMinutes = delayMin,
                platformCode = activeLeg?.toPlatformCode,
            ),
            languageTag = Locale.getDefault().language,
        )

        val title = wearCopy.title
        val baseBody = getString(
            R.string.companion_notif_body,
            snapshot.remainingStopsCount,
            snapshot.targetStopName,
            snapshot.minutesToTarget,
        )
        val delaySuffix = if (delayMin > 0) {
            getString(R.string.companion_notif_delay_suffix, delayMin)
        } else {
            ""
        }
        val transferSuffix = if (snapshot.isTransferTarget && activeLeg != null && nextLeg != null) {
            val activeArrival = activeLeg.endTimeSec + (activeLeg.delaySeconds ?: 0)
            val nextDeparture = nextLeg.startTimeSec + (nextLeg.delaySeconds ?: 0)
            val transferWaitMin = ((nextDeparture - activeArrival) / 60).coerceAtLeast(0)
            val platformPart = nextLeg.fromPlatformCode?.takeIf { it.isNotBlank() }?.let { code ->
                val formatted = if (nextLeg.routeType == dev.spojka.transit.core.model.RouteType.RAIL) {
                    getString(R.string.detail_track_short, code)
                } else {
                    getString(R.string.detail_platform_short, code)
                }
                getString(R.string.companion_notif_platform_suffix, formatted)
            }.orEmpty()
            getString(
                R.string.companion_notif_transfer_suffix,
                nextLeg.routeShortName,
                transferWaitMin,
            ) + platformPart
        } else {
            ""
        }
        val body = baseBody + delaySuffix + transferSuffix

        val totalStops = snapshot.totalStopsCount.coerceAtLeast(1)
        val completedStops = snapshot.completedStopsCount.coerceIn(0, totalStops)

        val wearableExtender = NotificationCompat.WearableExtender()
            .addAction(wearStopAction)
            .setBridgeTag("spojka_trip_companion")

        val openAppPending = packageManager.getLaunchIntentForPackage(packageName)?.let { launchIntent ->
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            PendingIntent.getActivity(
                this,
                102,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setProgress(totalStops, completedStops, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .apply { if (openAppPending != null) setContentIntent(openAppPending) }
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.detail_companion_stop),
                stopPending,
            )
            .extend(wearableExtender)

        if (Build.VERSION.SDK_INT >= 36) {
            builder.setRequestPromotedOngoing(true)
        }

        return builder.build()
    }

    private fun notifyOngoing(snapshot: TripCompanionSnapshot) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(ONGOING_NOTIFICATION_ID, buildOngoingNotification(snapshot))
    }

    private fun notifyApproachingAlert(snapshot: TripCompanionSnapshot) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val title = if (snapshot.isTransferTarget) {
            getString(R.string.companion_alert_transfer_title, snapshot.targetStopName)
        } else {
            getString(R.string.companion_alert_title, snapshot.targetStopName)
        }
        val body = getString(
            R.string.companion_alert_body,
            snapshot.routeShortName,
            snapshot.targetStopName,
            snapshot.minutesToTarget,
        )
        val wearStopAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.companion_wear_stop_short),
            buildStopPendingIntent(),
        ).build()

        val wearableExtender = NotificationCompat.WearableExtender()
            .addAction(wearStopAction)
            .setBridgeTag("spojka_trip_companion_alert")

        val notif = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .addAction(wearStopAction)
            .extend(wearableExtender)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify(ALERT_NOTIFICATION_ID, notif)
    }

    @SuppressLint("MissingPermission")
    private fun triggerAlightHaptic() {
        val hasVibratePermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.VIBRATE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasVibratePermission) return

        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Vibrator::class.java)
            } ?: return

            if (!vibrator.hasVibrator()) return

            val effect = if (vibrator.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(ALIGHT_VIBRATION_TIMINGS, ALIGHT_VIBRATION_AMPLITUDES, -1)
            } else {
                VibrationEffect.createWaveform(ALIGHT_VIBRATION_TIMINGS, -1)
            }
            vibrator.vibrate(effect)
        }
    }

    private fun stopTrackingAndSelf() {
        unregisterLocationUpdates()
        trackingJob?.cancel()
        activeItineraryRef = null
        TripCompanionStateHolder.clear()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val ACTION_START = "dev.spojka.transit.action.START_TRIP_COMPANION"
        const val ACTION_STOP = "dev.spojka.transit.action.STOP_TRIP_COMPANION"

        private const val CHANNEL_ONGOING = "spoj_trip_companion_ongoing"
        private const val CHANNEL_ALERTS = "spoj_trip_companion_alerts"
        private const val ONGOING_NOTIFICATION_ID = 4101
        private const val ALERT_NOTIFICATION_ID = 4102
        private const val POLL_INTERVAL_MS = 15_000L
        private const val GPS_MIN_TIME_MS = 5_000L
        private const val GPS_MIN_DISTANCE_M = 15f

        // Distinct double-pulse haptic alert when 1 stop before alighting/transferring
        private val ALIGHT_VIBRATION_TIMINGS = longArrayOf(0L, 180L, 110L, 260L)
        private val ALIGHT_VIBRATION_AMPLITUDES = intArrayOf(0, 200, 0, 255)

        @Volatile
        private var activeItineraryRef: Itinerary? = null

        fun start(context: Context, itinerary: Itinerary) {
            activeItineraryRef = itinerary
            val intent = Intent(context, TripCompanionService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            activeItineraryRef = null
            TripCompanionStateHolder.clear()
            val intent = Intent(context, TripCompanionService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
