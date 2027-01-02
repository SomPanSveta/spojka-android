package dev.spojka.transit.pass

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.spojka.transit.MainActivity
import dev.spojka.transit.R
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Daily 100% offline WorkManager job checking saved local transit passes and posting
 * a local reminder notification when `<= 3` days remain before expiry.
 */
class TransitPassExpiryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return runCatching {
            val storage = TransitPassStorage(applicationContext)
            val today = LocalDate.now()
            val duePasses = storage.passesDueForNotification(today)
            if (duePasses.isEmpty()) return Result.success()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    applicationContext,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return Result.success()
            }

            ensureNotificationChannel(applicationContext)

            duePasses.forEach { pass ->
                val days = TransitPassLogic.daysRemaining(pass.expiryDate, today)
                postExpiryNotification(pass = pass, daysRemaining = days)
                storage.markNotified(pass.id, today)
            }
            Result.success()
        }.getOrElse {
            Result.success()
        }
    }

    private fun postExpiryNotification(
        pass: TransitPass,
        daysRemaining: Long,
    ) {
        val notificationId = NOTIFICATION_ID_BASE + (pass.id.hashCode() and 0x0FFF)
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val bodyText = when {
            daysRemaining <= 0L -> applicationContext.getString(R.string.pass_notif_body_today, pass.name)
            daysRemaining == 1L -> applicationContext.getString(R.string.pass_notif_body_one_day, pass.name)
            else -> applicationContext.getString(
                R.string.pass_notif_body_days,
                pass.name,
                daysRemaining.toInt(),
            )
        }

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(applicationContext.getString(R.string.pass_notif_title))
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(notificationId, notification)
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "spojka_transit_pass_expiry_check"
        const val CHANNEL_ID = "spojka_transit_pass_expiry"
        const val NOTIFICATION_ID_BASE = 4200

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<TransitPassExpiryWorker>(24, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        private fun ensureNotificationChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.pass_notif_channel),
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
                nm.createNotificationChannel(channel)
            }
        }
    }
}
