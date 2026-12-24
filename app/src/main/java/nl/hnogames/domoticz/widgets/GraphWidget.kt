package nl.hnogames.domoticz.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.Log
import nl.hnogames.domoticz.widgets.data.WidgetStore
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The graph widget: a chart of one sensor, drawn from the Room cache and refreshed by [WidgetRefreshWorker] (see [WidgetRefresher]).
 * The provider is exported (the system needs that) and has no commands: [AppWidgetProvider.onReceive] ignores every action but
 * the standard widget ones, and this class does not add any. A tap opens the app or the graph screen (see [GraphWidgetTap]).
 */
class GraphWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val ids = own(context, appWidgetIds)
        Log.d(TAG, "onUpdate called for ${ids.size} widgets")
        // as DomoticzWidget: draw from the cache inline, leave the fetch to the debounced worker
        WidgetScheduler.ensurePeriodic(context)
        val pending = goAsync()
        if (ids.isEmpty()) {
            finisher(pending).run()
        } else {
            val drawFirst = WidgetUpdateMark.firstSinceInstall(context, TAG)
            WidgetRefresher.redraw(context, ids, finisher(pending), drawFirst = drawFirst)
        }
        WidgetScheduler.refreshNow(context, false)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetScheduler.ensurePeriodic(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // the last graph widget is gone; the work is still needed while a device widget is placed
        if (WidgetIds.all(context).isEmpty()) WidgetScheduler.cancelAll(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        // only the size changes: the cache is enough, drawn at the new size
        val ids = own(context, intArrayOf(appWidgetId))
        val pending = goAsync()
        if (ids.isEmpty()) finisher(pending).run() else WidgetRefresher.redraw(context, ids, finisher(pending))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (widgetId in appWidgetIds) WidgetStore.delete(context, widgetId)
    }

    /** [ids] that are placed graph widgets: a broadcast with other ids (it can come from any app) draws nothing. */
    private fun own(context: Context, ids: IntArray): IntArray {
        val placed = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, GraphWidget::class.java))
        return ids.filter { it in placed }.toIntArray()
    }

    /** finish() of the pending broadcast, at most once. */
    private fun finisher(pending: PendingResult?): Runnable {
        val called = AtomicBoolean(false)
        return Runnable {
            if (called.compareAndSet(false, true)) {
                try {
                    pending?.finish()
                } catch (e: Exception) {
                    Log.w(TAG, "finish() failed", e)
                }
            }
        }
    }

    private companion object {
        const val TAG = "GraphWidget"
    }
}
