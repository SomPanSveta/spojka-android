package dev.spojka.transit.feature.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Coordinates immediate widget data loading, cache updates, Glance state bumps, and RemoteViews push.
 */
object WidgetRefreshCoordinator {
    suspend fun refreshWidget(
        context: Context,
        glanceId: GlanceId,
        forceFreshRealtime: Boolean = false,
    ) {
        val manager = GlanceAppWidgetManager(context)
        val appWidgetId = runCatching { manager.getAppWidgetId(glanceId) }.getOrNull()
        val prefs = getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
        val binding = prefs.toWidgetStopBinding()

        if (forceFreshRealtime && binding != null) {
            runCatching {
                WidgetServiceLocator.realtimeRegistryOrNull()?.clearCacheForRegion(binding.regionId)
            }
        }

        val state = WidgetServiceLocator.dataLoader(context).load(binding)
        if (appWidgetId != null && appWidgetId != -1) {
            WidgetSnapshotCache.put(appWidgetId, state)
        }

        updateAppWidgetState(
            context = context,
            definition = PreferencesGlanceStateDefinition,
            glanceId = glanceId,
        ) { current ->
            current.toMutablePreferences().apply {
                this[WidgetStateKeys.LAST_REFRESH_TRIGGER_MS] = System.currentTimeMillis()
            }
        }

        NextDeparturesWidget().update(context, glanceId)
    }

    suspend fun refreshAllWidgets(context: Context): Int {
        val manager = GlanceAppWidgetManager(context)
        val glanceIds = manager.getGlanceIds(NextDeparturesWidget::class.java)
        for (glanceId in glanceIds) {
            runCatching { refreshWidget(context, glanceId) }
        }
        return glanceIds.size
    }
}

/**
 * Periodic WorkManager worker refreshing all pinned [NextDeparturesWidget] instances every 15 minutes.
 * Automatically cancels itself if no widgets remain pinned on the home screen.
 */
class WidgetRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val count = runCatching {
            WidgetRefreshCoordinator.refreshAllWidgets(applicationContext)
        }.getOrElse {
            return if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }

        if (count == 0) {
            cancelPeriodic(applicationContext)
        }
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "spoj_next_departures_widget_refresh_15m"
        const val REPEAT_INTERVAL_MINUTES = 15L
        private const val MAX_RETRIES = 2

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(
                REPEAT_INTERVAL_MINUTES,
                TimeUnit.MINUTES,
            ).build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
