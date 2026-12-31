package dev.spojka.transit.update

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
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.spojka.transit.BuildConfig
import dev.spojka.transit.MainActivity
import dev.spojka.transit.R
import dev.spojka.transit.core.network.AppUpdateChecker
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

/**
 * Periodic 24-hour WorkManager job checking GitHub Releases for newer Spojka versions
 * and posting a single localized notification per release opening `spojka://update`.
 */
class AppUpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val appUpdateChecker: AppUpdateChecker by inject()
    private val updatePrefs: AppUpdatePreferences by inject()

    override suspend fun doWork(): Result {
        return runCatching {
            val checkResult = appUpdateChecker.checkForUpdate(BuildConfig.VERSION_NAME)
            val release = checkResult.getOrNull() ?: return Result.success()
            updatePrefs.setLastCheckEpochMs(System.currentTimeMillis())

            if (AppUpdatePolicy.shouldNotifyInBackground(
                    remoteVersion = release.versionName,
                    skippedVersion = updatePrefs.getSkippedVersion(),
                    lastNotifiedVersion = updatePrefs.getLastNotifiedVersion(),
                )
            ) {
                updatePrefs.setLastNotifiedVersion(
                    AppUpdateChecker.normalizeVersionTag(release.versionName)
                )
                postUpdateNotification(release.tagName)
            }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    private fun postUpdateNotification(tagName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureNotificationChannel(applicationContext)

        val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse("spojka://update"), applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(applicationContext.getString(R.string.app_update_notif_title))
            .setContentText(applicationContext.getString(R.string.app_update_notif_body, tagName))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "spojka_app_update_periodic_check"
        const val CHANNEL_ID = "spojka_app_updates"
        const val NOTIFICATION_ID = 4102

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<AppUpdateCheckWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        private fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.app_update_notif_channel),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    )
                    nm.createNotificationChannel(channel)
                }
            }
        }
    }
}
