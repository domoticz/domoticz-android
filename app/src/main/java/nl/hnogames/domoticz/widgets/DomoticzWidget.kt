package nl.hnogames.domoticz.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.Log
import nl.hnogames.domoticz.BuildConfig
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

        // The provider is exported (the system needs that), so it never runs commands. Buttons drawn before the
        // split still send these actions here until they are redrawn: ignore the command (it could come from any
        // app) and redraw that widget from the cache, which replaces the PendingIntents with the ones that target
        // WidgetActionReceiver. The tap that hit the old button is lost.
        if (action == WidgetActionReceiver.ACTION_TOGGLE || action == WidgetActionReceiver.ACTION_BLIND_STOP) {
            val widgetId = intent.getIntExtra(WidgetActionReceiver.EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            Log.w(TAG, "Ignoring $action sent to the provider (widget $widgetId): outdated PendingIntent, redrawing")
            val known = widgetId != AppWidgetManager.INVALID_APPWIDGET_ID &&
                AppWidgetManager.getInstance(context)
                    .getAppWidgetIds(ComponentName(context, DomoticzWidget::class.java)).contains(widgetId)
            // an id that is not ours (removed, or sent by another app): nothing to draw, no entitlement lookup
            if (known) {
                WidgetRefresher.redraw(context, intArrayOf(widgetId), finisher(goAsync()))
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
        val drawFirst = WidgetUpdateMark.firstSinceInstall(context, TAG)
        WidgetRefresher.redraw(context, appWidgetIds, finisher(pending), drawFirst = drawFirst)
        WidgetScheduler.refreshNow(context, false)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetScheduler.ensurePeriodic(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // the work is still needed while a graph widget is placed
        if (WidgetIds.all(context).isEmpty()) WidgetScheduler.cancelAll(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        if (BuildConfig.DEBUG) {
            Log.d(
                "DomoticzWidget",
                "Options of widget $appWidgetId: sizes=" + (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                    newOptions.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java) else null) +
                    " min=${newOptions.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)}x" +
                    "${newOptions.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)}" +
                    " max=${newOptions.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)}x" +
                    "${newOptions.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)}"
            )
        }
        // only the layout changes: the cache is enough
        val pending = goAsync()
        WidgetRefresher.redraw(context, intArrayOf(appWidgetId), finisher(pending))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (widgetId in appWidgetIds) WidgetStore.delete(context, widgetId)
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

        /** Cache draw and fetch for one widget (config activity, app reloads); no broadcast to keep alive. */
        @JvmStatic
        fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, widgetId: Int) {
            WidgetRefresher.refresh(context, intArrayOf(widgetId), null)
        }
    }
}
