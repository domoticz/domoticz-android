package nl.hnogames.domoticz.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import nl.hnogames.domoticz.widgets.data.WidgetStore
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Flexible widget provider that adapts to all sizes. Draws from the Room cache first and refreshes from the
 * server the widget is pinned to (see [WidgetRefresher]).
 */
class DomoticzWidget : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent?) {
        super.onReceive(context, intent)

        val action = intent?.action ?: return

        if (action == ACTION_TOGGLE || action == ACTION_BLIND_STOP) {
            val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                runCommand(context, widgetId, stop = action == ACTION_BLIND_STOP)
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        Log.d(TAG, "onUpdate called for ${appWidgetIds.size} widgets")
        // Choice: draw from the cache inline (goAsync, fast), and leave the network fetch to the worker. Fetching
        // inline too would double every refresh and ignore the network constraint. The worker is debounced.
        WidgetScheduler.ensurePeriodic(context)
        val pending = goAsync()
        WidgetRefresher.redraw(context, appWidgetIds, finisher(pending))
        WidgetScheduler.refreshNow(context, false)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetScheduler.ensurePeriodic(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetScheduler.cancelAll(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        // only the layout changes: the cache is enough
        val pending = goAsync()
        WidgetRefresher.redraw(context, intArrayOf(appWidgetId), finisher(pending))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (widgetId in appWidgetIds) WidgetStore.delete(context, widgetId)
    }

    /** The tap of the icon (or the stop button); see [WidgetCommandRunner]. */
    private fun runCommand(context: Context, widgetId: Int, stop: Boolean) {
        WidgetCommandRunner.run(context, widgetId, stop, finisher(goAsync()))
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

    companion object {
        private const val TAG = "DomoticzWidget"
        const val ACTION_TOGGLE = "nl.hnogames.domoticz.widgets.ACTION_TOGGLE"
        const val ACTION_BLIND_STOP = "nl.hnogames.domoticz.widgets.ACTION_BLIND_STOP"
        const val EXTRA_WIDGET_ID = "EXTRA_WIDGET_ID"

        /** Cache draw and fetch for one widget (config activity, app reloads); no broadcast to keep alive. */
        @JvmStatic
        fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, widgetId: Int) {
            WidgetRefresher.refresh(context, intArrayOf(widgetId), null)
        }
    }
}
