package dev.spojka.transit.data.gtfs

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.spojka.transit.core.database.meta.InstalledRegionDao
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

/**
 * 24-hour background WorkManager worker that keeps installed regional GTFS databases up to date
 * using UNMETERED Wi-Fi (when wifiOnlyUpdates is enabled) and BatteryNotLow constraints.
 */
class RegionAutoUpdateWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val installedRegionDao: InstalledRegionDao by inject()
    private val userPreferencesDao: UserPreferencesDao by inject()
    private val regionUpdater: RegionUpdater by inject()

    override suspend fun doWork(): Result {
        val prefs = userPreferencesDao.get()?.toModel()
        if (prefs != null && !prefs.autoUpdateEnabled) {
            return Result.success()
        }

        val installed = installedRegionDao.getAll()
        if (installed.isEmpty()) {
            return Result.success()
        }

        var hadTransientFailure = false
        for (region in installed) {
            val outcome = regionUpdater.installOrUpdate(
                regionId = region.regionId,
                force = false,
            )
            if (outcome is RegionUpdateOutcome.Failed) {
                hadTransientFailure = true
            }
        }

        return if (hadTransientFailure && runAttemptCount < MAX_RETRIES) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "spoj_region_auto_update_24h"
        private const val REPEAT_INTERVAL_HOURS = 24L
        private const val MAX_RETRIES = 3

        fun buildConstraints(wifiOnly: Boolean): Constraints =
            Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

        fun schedulePeriodic(
            context: Context,
            wifiOnly: Boolean = true,
        ) {
            val request = PeriodicWorkRequestBuilder<RegionAutoUpdateWorker>(
                REPEAT_INTERVAL_HOURS,
                TimeUnit.HOURS,
            )
                .setConstraints(buildConstraints(wifiOnly))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
