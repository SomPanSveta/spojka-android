package dev.spojka.transit.feature.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import dev.spojka.transit.core.model.RouteType
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

enum class WidgetDelayStatus {
    ON_TIME,
    LATE,
    EARLY,
    SCHEDULED,
}

data class WidgetDepartureItem(
    val tripId: String,
    val routeId: String,
    val routeShortName: String,
    val routeType: RouteType,
    val routeColorHex: String?,
    val routeTextColorHex: String?,
    val headsign: String,
    val platformCode: String?,
    val countdownLabel: String,
    val exactTimeLabel: String,
    val delayLabel: String,
    val delayStatus: WidgetDelayStatus,
    val delayMinutes: Int? = null,
    val isRealtime: Boolean,
    val minutesUntilDeparture: Int,
) {
    /** Live-shifted whole minutes until departure (`0` when `< 1 min`). */
    val minutesUntil: Int
        get() = minutesUntilDeparture
}

sealed interface WidgetUiState {
    data object NoRegionInstalled : WidgetUiState
    data object NoStopSelected : WidgetUiState
    data class Ready(
        val regionId: String,
        val regionLabel: String,
        val stopId: String,
        val stopName: String,
        val platformLabel: String?,
        val departures: List<WidgetDepartureItem>,
        val lastRefreshedLabel: String,
        val isLiveData: Boolean,
    ) : WidgetUiState
}

data class WidgetStopBinding(
    val regionId: String,
    val regionLabel: String,
    val stopId: String,
    val stopName: String,
    val platformCode: String? = null,
    val stopIds: List<String> = listOf(stopId),
)

object WidgetStateKeys {
    val REGION_ID = stringPreferencesKey("widget_region_id")
    val REGION_LABEL = stringPreferencesKey("widget_region_label")
    val STOP_ID = stringPreferencesKey("widget_stop_id")
    val STOP_IDS = stringPreferencesKey("widget_stop_ids")
    val STOP_NAME = stringPreferencesKey("widget_stop_name")
    val PLATFORM_CODE = stringPreferencesKey("widget_platform_code")
    val LAST_REFRESH_TRIGGER_MS = longPreferencesKey("widget_last_refresh_trigger_ms")
}

fun Preferences.toWidgetStopBinding(): WidgetStopBinding? {
    val regionId = this[WidgetStateKeys.REGION_ID]?.takeIf { it.isNotBlank() } ?: return null
    val stopId = this[WidgetStateKeys.STOP_ID]?.takeIf { it.isNotBlank() } ?: return null
    val stopName = this[WidgetStateKeys.STOP_NAME]?.takeIf { it.isNotBlank() } ?: stopId
    val regionLabel = this[WidgetStateKeys.REGION_LABEL]?.takeIf { it.isNotBlank() } ?: regionId
    val platformCode = this[WidgetStateKeys.PLATFORM_CODE]?.takeIf { it.isNotBlank() }
    val parsedStopIds = this[WidgetStateKeys.STOP_IDS]
        ?.split(',')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.distinct()
        ?.takeIf { it.isNotEmpty() }
        ?: listOf(stopId)
    return WidgetStopBinding(
        regionId = regionId,
        regionLabel = regionLabel,
        stopId = stopId,
        stopName = stopName,
        platformCode = platformCode,
        stopIds = parsedStopIds,
    )
}

suspend fun saveWidgetBinding(
    context: Context,
    glanceId: GlanceId,
    binding: WidgetStopBinding,
    refreshTriggerMs: Long = System.currentTimeMillis(),
) {
    updateAppWidgetState(
        context = context,
        definition = PreferencesGlanceStateDefinition,
        glanceId = glanceId,
    ) { prefs ->
        prefs.toMutablePreferences().apply {
            this[WidgetStateKeys.REGION_ID] = binding.regionId
            this[WidgetStateKeys.REGION_LABEL] = binding.regionLabel
            this[WidgetStateKeys.STOP_ID] = binding.stopId
            val normalizedIds = (listOf(binding.stopId) + binding.stopIds)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            this[WidgetStateKeys.STOP_IDS] = normalizedIds.joinToString(",")
            this[WidgetStateKeys.STOP_NAME] = binding.stopName
            if (binding.platformCode.isNullOrBlank()) {
                remove(WidgetStateKeys.PLATFORM_CODE)
            } else {
                this[WidgetStateKeys.PLATFORM_CODE] = binding.platformCode
            }
            this[WidgetStateKeys.LAST_REFRESH_TRIGGER_MS] = refreshTriggerMs
        }
    }
}

/**
 * In-memory snapshot cache keyed by `appWidgetId` so manual 1-tap refreshes and periodic worker
 * updates immediately reflect freshly loaded departures even when a Glance session is warm or cold.
 */
object WidgetSnapshotCache {
    private data class TimestampedSnapshot(
        val state: WidgetUiState,
        val updatedAtMs: Long,
    )

    private val snapshots = ConcurrentHashMap<Int, TimestampedSnapshot>()

    fun get(appWidgetId: Int): WidgetUiState? = snapshots[appWidgetId]?.state

    fun getFresh(
        appWidgetId: Int,
        maxAgeMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): WidgetUiState? {
        val entry = snapshots[appWidgetId] ?: return null
        return if (nowMs - entry.updatedAtMs <= maxAgeMs) entry.state else null
    }

    fun put(
        appWidgetId: Int,
        state: WidgetUiState,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        snapshots[appWidgetId] = TimestampedSnapshot(state = state, updatedAtMs = nowMs)
    }

    fun remove(appWidgetId: Int) {
        snapshots.remove(appWidgetId)
    }

    fun clear() {
        snapshots.clear()
    }
}

object WidgetDeepLinks {
    /**
     * Pure JVM-safe deep link URI builder: `spojka://departures/{regionId}/{stopId}`.
     */
    fun buildDepartureUriString(regionId: String, stopId: String): String {
        val encodedRegion = URLEncoder.encode(regionId, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        val encodedStop = URLEncoder.encode(stopId, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        return "spojka://departures/$encodedRegion/$encodedStop"
    }

    fun createDepartureIntent(
        context: Context,
        regionId: String,
        stopId: String,
    ): Intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse(buildDepartureUriString(regionId, stopId)),
    ).apply {
        `package` = context.packageName
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    fun createConfigIntent(
        context: Context,
        appWidgetId: Int,
    ): Intent = Intent(context, NextDeparturesWidgetConfigActivity::class.java).apply {
        action = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    fun createLaunchAppIntent(context: Context): Intent =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        } ?: Intent(Intent.ACTION_VIEW, Uri.parse("spojka://regions")).apply {
            `package` = context.packageName
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
}
