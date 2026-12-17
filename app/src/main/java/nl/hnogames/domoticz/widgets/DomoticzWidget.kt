package nl.hnogames.domoticz.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import nl.hnogames.domoticz.widgets.data.WidgetStore
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver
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

    /**
     * The tap of the icon (or the stop button), sent to the widget's own server. The state it toggles from is the
     * cached one, which every refresh keeps current.
     */
    private fun runCommand(context: Context, widgetId: Int, stop: Boolean) {
        val app = context.applicationContext
        val pending = goAsync()
        val finish = finisher(pending)
        // goAsync gives about 10 s; refresh() would have finished by then, the command itself is bounded here too
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(finish, COMMAND_TIMEOUT_MS)

        // the PendingIntent may predate the gate (it survives until the widget is redrawn): check again
        WidgetEntitlement.resolve { status ->
            when (WidgetGate.commandOutcome(status)) {
                WidgetCommandOutcome.SEND -> sendCommand(app, widgetId, stop, finish)
                // no command: FREE gets the upsell, UNKNOWN the cache as it was
                else -> WidgetRefresher.redraw(app, intArrayOf(widgetId), finish, status)
            }
        }
    }

    private fun sendCommand(app: Context, widgetId: Int, stop: Boolean, finish: Runnable) {
        WidgetStore.execute {
            val entity = WidgetStore.dao(app).getWidget(widgetId)
            val device = entity?.let { WidgetCache.deviceFrom(it.cacheJson, it.isScene) }
            val server = entity?.let { WidgetDomoticz.snapshot(app).resolve(it.serverId, it.serverName).server }
            if (entity == null || device == null || server == null) {
                Log.w(TAG, "Cannot send a command - no cached device or server for widget $widgetId")
                WidgetStore.postMain(finish)
                return@execute
            }
            val command = if (stop) WidgetActions.stopCommand() else WidgetActions.toggleCommand(device)
            Log.d(TAG, "Command for ${device.name}: idx=${device.idx}, url=${command.jsonUrl}, action=${command.jsonAction}")

            WidgetStore.postMain {
                val receiver = object : setCommandReceiver {
                    override fun onReceiveResult(result: String?) {
                        Log.d(TAG, "Command sent for ${device.name}: $result")
                        WidgetRefresher.refresh(app, intArrayOf(widgetId), finish)
                    }

                    override fun onError(error: Exception?) {
                        Log.e(TAG, "Command failed for ${device.name}", error)
                        // still refresh: the server state may have changed
                        WidgetRefresher.refresh(app, intArrayOf(widgetId), finish)
                    }
                }
                try {
                    WidgetDomoticz.forServer(app, server)
                        .setAction(device.idx, command.jsonUrl, command.jsonAction, 0, null, receiver)
                } catch (e: Exception) {
                    Log.e(TAG, "Command for ${device.name} failed to start", e)
                    finish.run()
                }
            }
        }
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
        private const val COMMAND_TIMEOUT_MS = 9_000L

        /** Cache draw and fetch for one widget (config activity, app reloads); no broadcast to keep alive. */
        @JvmStatic
        fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, widgetId: Int) {
            WidgetRefresher.refresh(context, intArrayOf(widgetId), null)
        }
    }
}
