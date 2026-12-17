package nl.hnogames.domoticz.widgets

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/** A parsed toggle or stop request; null for anything else. Pure, so the intent contract is unit tested. */
data class WidgetCommandRequest(val widgetId: Int, val stop: Boolean) {
    companion object {
        @JvmStatic
        fun parse(action: String?, widgetId: Int): WidgetCommandRequest? {
            if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return null
            return when (action) {
                WidgetActionReceiver.ACTION_TOGGLE -> WidgetCommandRequest(widgetId, false)
                WidgetActionReceiver.ACTION_BLIND_STOP -> WidgetCommandRequest(widgetId, true)
                else -> null
            }
        }
    }
}

/**
 * The widget's toggle and stop buttons. Not exported and without an intent filter: only the explicit, immutable
 * PendingIntents the widget itself builds (see [WidgetRenderer]) can reach it, so another app cannot operate the
 * user's devices through a widget id. The provider ([DomoticzWidget]) has to stay exported for the system.
 */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val request = WidgetCommandRequest.parse(
            intent?.action, intent?.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                ?: AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: return
        val pending = goAsync()
        val called = AtomicBoolean(false)
        val finish = Runnable {
            if (called.compareAndSet(false, true)) {
                try {
                    pending.finish()
                } catch (e: Exception) {
                    Log.w(TAG, "finish() failed", e)
                }
            }
        }
        WidgetCommandRunner.run(context, request.widgetId, request.stop, finish)
    }

    companion object {
        private const val TAG = "WidgetActionReceiver"

        // same strings as before the split: PendingIntents on placed widgets still carry them until redrawn
        const val ACTION_TOGGLE = "nl.hnogames.domoticz.widgets.ACTION_TOGGLE"
        const val ACTION_BLIND_STOP = "nl.hnogames.domoticz.widgets.ACTION_BLIND_STOP"
        const val EXTRA_WIDGET_ID = "EXTRA_WIDGET_ID"
    }
}
