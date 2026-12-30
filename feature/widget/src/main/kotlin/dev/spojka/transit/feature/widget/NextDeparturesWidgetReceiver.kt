package dev.spojka.transit.feature.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * BroadcastReceiver entry point for the Spoj Next Departures Glance widget.
 * Manages the 15-minute [WidgetRefreshWorker] lifecycle automatically as widgets are added/removed.
 */
class NextDeparturesWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = NextDeparturesWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefreshWorker.schedulePeriodic(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        if (appWidgetIds.isNotEmpty()) {
            WidgetRefreshWorker.schedulePeriodic(context)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (id in appWidgetIds) {
            WidgetSnapshotCache.remove(id)
        }
        val remaining = AppWidgetManager.getInstance(context).getAppWidgetIds(
            ComponentName(context, NextDeparturesWidgetReceiver::class.java)
        )
        if (remaining.isEmpty()) {
            WidgetRefreshWorker.cancelPeriodic(context)
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetSnapshotCache.clear()
        WidgetRefreshWorker.cancelPeriodic(context)
    }
}
