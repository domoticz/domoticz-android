package nl.hnogames.domoticz.widgets

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.widgets.data.WidgetEntity
import nl.hnogames.domoticz.widgets.data.WidgetStore
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The tap of the icon or the stop button, on the widget's pinned server. Steps: plan from the cache (a stale cache is
 * fetched first), draw the optimistic next state at once, send, then fetch the device and draw it. A failed send draws
 * the previous state with a hint. [finish] (end of the goAsync window) is always called, at the latest at
 * [TOTAL_TIMEOUT_MS].
 */
object WidgetCommandRunner {
    private const val TAG = "WidgetCommandRunner"

    /** goAsync gives about 10 s. */
    private const val TOTAL_TIMEOUT_MS = 9_000L
    private const val FETCH_FIRST_TIMEOUT_MS = 3_500L
    private const val SEND_TIMEOUT_MS = 7_500L

    private val main = Handler(Looper.getMainLooper())

    /** Any thread. */
    @JvmStatic
    fun run(context: Context, widgetId: Int, stop: Boolean, finish: Runnable) {
        val app = context.applicationContext
        main.postDelayed(finish, TOTAL_TIMEOUT_MS)

        // the PendingIntent may predate the gate (it survives until the widget is redrawn): check again
        WidgetEntitlement.resolve { status ->
            when (WidgetGate.commandOutcome(status)) {
                WidgetCommandOutcome.SEND -> WidgetStore.execute { plan(app, widgetId, stop, finish) }
                // no command: FREE gets the upsell, UNKNOWN the cache as it was
                else -> WidgetRefresher.redraw(app, intArrayOf(widgetId), finish, status)
            }
        }
    }

    /** Store thread. */
    private fun plan(app: Context, widgetId: Int, stop: Boolean, finish: Runnable) {
        val entity = WidgetStore.dao(app).getWidget(widgetId)
        val json = entity?.cacheJson
        val device = entity?.let { WidgetCache.deviceFrom(json, it.isScene) }
        val server = entity?.let { WidgetDomoticz.snapshot(app).resolve(it.serverId, it.serverName).server }
        if (entity == null || json == null || device == null || server == null) {
            Log.w(TAG, "Cannot send a command - no cached device or server for widget $widgetId")
            WidgetStore.postMain(finish)
            return
        }
        when (WidgetActions.tapPlan(device, entity.password, entity.cachedAt, System.currentTimeMillis())) {
            WidgetTapPlan.OPEN_APP -> openAppInstead(app, widgetId, finish)
            // a stop does not depend on the direction, so it never waits for a fetch
            WidgetTapPlan.FETCH_FIRST ->
                if (stop) send(app, entity, json, device, server, true, finish)
                else WidgetStore.postMain { fetchFirst(app, entity, json, device, server, finish) }
            WidgetTapPlan.SEND_FROM_CACHE -> send(app, entity, json, device, server, stop, finish)
        }
    }

    /**
     * The icon of such a widget already opens the app (decided at render time); this is only a PendingIntent that
     * predates it. An activity cannot be started from here (background start restrictions), so redraw the buttons.
     */
    private fun openAppInstead(app: Context, widgetId: Int, finish: Runnable) {
        WidgetRefresher.drawStored(app, widgetId, WidgetGateAction.NORMAL)
        WidgetStore.postMain(finish)
    }

    /** Main thread: the cache is old, so the direction comes from the server; on any failure from the cache. */
    private fun fetchFirst(
        app: Context, entity: WidgetEntity, cachedJson: String, cachedDevice: DevicesInfo, server: ServerInfo, finish: Runnable
    ) {
        val once = AtomicBoolean(false)
        fun proceed(freshJson: String?) {
            if (!once.compareAndSet(false, true)) return
            WidgetStore.execute {
                var json = cachedJson
                var device = cachedDevice
                if (freshJson != null) {
                    WidgetCache.deviceFrom(freshJson, entity.isScene)?.let {
                        val dao = WidgetStore.dao(app)
                        val now = System.currentTimeMillis()
                        dao.updateCache(entity.widgetId, freshJson, now)
                        dao.markAttempt(entity.widgetId, now, WidgetErrors.NONE)
                        json = freshJson
                        device = it
                    }
                }
                // the fresh device may be protected where the old one was not
                if (WidgetActions.needsApp(device, entity.password)) openAppInstead(app, entity.widgetId, finish)
                else send(app, entity, json, device, server, false, finish)
            }
        }
        WidgetRefresher.fetchJson(app, entity.isScene, entity.entityIdx, server, { proceed(it) }, { proceed(null) })
        main.postDelayed({ proceed(null) }, FETCH_FIRST_TIMEOUT_MS)
    }

    /** Store thread. [baseJson] is [device] as cached: the state to go back to when the command fails. */
    private fun send(
        app: Context, entity: WidgetEntity, baseJson: String, device: DevicesInfo, server: ServerInfo,
        stop: Boolean, finish: Runnable
    ) {
        val widgetId = entity.widgetId
        val command = if (stop) WidgetActions.stopCommand() else WidgetActions.toggleCommand(device)
        Log.d(TAG, "Command for ${device.name}: idx=${device.idx}, url=${command.jsonUrl}, action=${command.jsonAction}")

        // the next state at once; a copy, the cache is only changed by what the server confirms
        val next = WidgetCache.deviceFrom(baseJson, entity.isScene)
        if (next != null && WidgetActions.optimistic(next, command) != null) {
            WidgetActions.applyOptimistic(next, command)
            WidgetRefresher.drawDevice(app, widgetId, next, null)
        }

        WidgetStore.postMain {
            val once = AtomicBoolean(false)
            fun failed() {
                if (!once.compareAndSet(false, true)) return
                WidgetStore.execute {
                    WidgetCache.deviceFrom(baseJson, entity.isScene)?.let {
                        WidgetRefresher.drawDevice(app, widgetId, it, app.getString(R.string.widget_command_failed))
                    }
                    WidgetStore.postMain(finish)
                }
            }
            fun sent() {
                if (!once.compareAndSet(false, true)) return
                confirm(app, entity, server, baseJson, next, finish)
            }
            val receiver = object : setCommandReceiver {
                override fun onReceiveResult(result: String?) {
                    Log.d(TAG, "Command sent for ${device.name}: $result")
                    sent()
                }

                override fun onError(error: Exception?) {
                    Log.e(TAG, "Command failed for ${device.name}", error)
                    failed()
                }
            }
            try {
                WidgetDomoticz.forServer(app, server)
                    .setAction(device.idx, command.jsonUrl, command.jsonAction, 0, entity.password?.takeIf { it.isNotEmpty() }, receiver)
                main.postDelayed({ failed() }, SEND_TIMEOUT_MS)
            } catch (e: Exception) {
                Log.e(TAG, "Command for ${device.name} failed to start", e)
                failed()
            }
        }
    }

    /** The command went through: fetch the device and draw it; without an answer keep the position it set. */
    private fun confirm(app: Context, entity: WidgetEntity, server: ServerInfo, baseJson: String, next: DevicesInfo?, finish: Runnable) {
        val widgetId = entity.widgetId
        val once = AtomicBoolean(false)
        WidgetRefresher.fetchJson(app, entity.isScene, entity.entityIdx, server, { json ->
            if (once.compareAndSet(false, true)) WidgetStore.execute {
                val dao = WidgetStore.dao(app)
                val now = System.currentTimeMillis()
                dao.updateCache(widgetId, json, now)
                dao.markAttempt(widgetId, now, WidgetErrors.NONE)
                WidgetRefresher.drawStored(app, widgetId, WidgetGateAction.NORMAL)
                WidgetStore.postMain(finish)
            }
        }, { code ->
            if (once.compareAndSet(false, true)) WidgetStore.execute {
                val dao = WidgetStore.dao(app)
                if (next != null) {
                    val cachedAt = dao.getWidget(widgetId)?.cachedAt ?: System.currentTimeMillis()
                    dao.updateCache(widgetId, WidgetCache.withPosition(baseJson, next.status, next.data), cachedAt)
                }
                dao.markAttempt(widgetId, System.currentTimeMillis(), code)
                WidgetRefresher.drawStored(app, widgetId, WidgetGateAction.NORMAL)
                WidgetStore.postMain(finish)
            }
        })
    }
}
