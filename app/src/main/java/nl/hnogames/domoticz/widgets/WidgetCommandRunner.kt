package nl.hnogames.domoticz.widgets

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.widgets.data.WidgetEntity
import nl.hnogames.domoticz.widgets.data.WidgetStore
import nl.hnogames.domoticzapi.Utils.SignInNeededException
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The tap of the icon or of a button (toggle, stop, open, close), on the widget's pinned server. Steps: plan from the cache (a stale cache is
 * fetched first when there is time), draw the optimistic next state at once, send, then fetch the device and draw it.
 * A failed, rejected or timed out send draws the previous state with a hint, after a best-effort fetch (the command
 * may have run). Every step's timeout comes from one [WidgetDeadline] that starts at [run]; [finish] (end of the
 * goAsync window) is always called, at the latest at [WidgetDeadline.TOTAL_MS].
 */
object WidgetCommandRunner {
    private const val TAG = "WidgetCommandRunner"

    private val main = Handler(Looper.getMainLooper())

    private fun now() = SystemClock.elapsedRealtime()

    /** Any thread. */
    @JvmStatic
    fun run(context: Context, widgetId: Int, kind: WidgetCommandKind, finish: Runnable) {
        val app = context.applicationContext
        val deadline = WidgetDeadline.startingAt(now())
        main.postDelayed(finish, WidgetDeadline.TOTAL_MS)

        // the PendingIntent may predate the gate (it survives until the widget is redrawn): check again
        WidgetEntitlement.resolve { status ->
            when (WidgetGate.commandOutcome(status)) {
                WidgetCommandOutcome.SEND -> WidgetStore.execute { plan(app, widgetId, kind, deadline, finish) }
                // no command: FREE gets the upsell, UNKNOWN the cache as it was
                else -> WidgetRefresher.redraw(app, intArrayOf(widgetId), finish, status)
            }
        }
    }

    /** Store thread. */
    private fun plan(app: Context, widgetId: Int, kind: WidgetCommandKind, deadline: WidgetDeadline, finish: Runnable) {
        val entity = WidgetStore.dao(app).getWidget(widgetId)
        if (entity != null && WidgetKind.isGraph(entity.kind)) {
            Log.w(TAG, "Refusing a command for graph widget $widgetId")
            WidgetStore.postMain(finish)
            return
        }
        val json = entity?.cacheJson
        val device = entity?.let { WidgetCache.deviceFrom(json, it.isScene) }
        val server = entity?.let { WidgetDomoticz.snapshot(app).resolve(it.serverId, it.serverName).server }
        if (entity == null || json == null || device == null || server == null) {
            Log.w(TAG, "Cannot send a command - no cached device or server for widget $widgetId")
            WidgetStore.postMain(finish)
            return
        }
        when (WidgetActions.tapPlan(device, WidgetCodes.open(entity.password), entity.cachedAt, System.currentTimeMillis())) {
            WidgetTapPlan.OPEN_APP -> openAppInstead(app, widgetId, finish)
            // a stop, open or close does not depend on the direction, so it never waits for a fetch; neither does a tap with no
            // time left for one (the direction then comes from the cache)
            WidgetTapPlan.FETCH_FIRST -> {
                val timeout = deadline.fetchFirstTimeout(now())
                if (!kind.dependsOnState || timeout == null) send(app, entity, json, device, server, kind, deadline, finish)
                else WidgetStore.postMain { fetchFirst(app, entity, json, device, server, timeout, deadline, finish) }
            }
            WidgetTapPlan.SEND_FROM_CACHE -> send(app, entity, json, device, server, kind, deadline, finish)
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
        app: Context, entity: WidgetEntity, cachedJson: String, cachedDevice: DevicesInfo, server: ServerInfo,
        timeout: Long, deadline: WidgetDeadline, finish: Runnable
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
                if (WidgetActions.needsApp(device, WidgetCodes.open(entity.password))) openAppInstead(app, entity.widgetId, finish)
                else send(app, entity, json, device, server, WidgetCommandKind.TOGGLE, deadline, finish)
            }
        }
        WidgetRefresher.fetchJson(app, entity.isScene, entity.entityIdx, server, { proceed(it) }, { proceed(null) })
        main.postDelayed({ proceed(null) }, timeout)
    }

    /** Store thread: the previous state with the notice, and the end of the broadcast. */
    private fun drawPrevious(app: Context, entity: WidgetEntity, baseJson: String, noticeRes: Int, finish: Runnable) {
        WidgetCache.deviceFrom(baseJson, entity.isScene)?.let {
            WidgetRefresher.drawDevice(app, entity.widgetId, it, app.getString(noticeRes))
        }
        WidgetStore.postMain(finish)
    }

    /** Store thread. [baseJson] is [device] as cached: the state to go back to when the command fails. */
    private fun send(
        app: Context, entity: WidgetEntity, baseJson: String, device: DevicesInfo, server: ServerInfo,
        kind: WidgetCommandKind, deadline: WidgetDeadline, finish: Runnable
    ) {
        val widgetId = entity.widgetId
        // too little time left: do not send what cannot be waited for
        if (deadline.sendTimeout(now()) == null) {
            Log.w(TAG, "No time left to send the command for ${device.name}")
            drawPrevious(app, entity, baseJson, R.string.widget_command_failed, finish)
            return
        }
        // a stale PendingIntent can outlive a reconfigure: the blind kinds mean nothing for another device
        if (kind != WidgetCommandKind.TOGGLE && !WidgetActions.isBlind(device.switchTypeVal)) {
            Log.w(TAG, "Ignoring $kind for ${device.name}: not a blind")
            WidgetStore.postMain(finish)
            return
        }
        val command = when (kind) {
            WidgetCommandKind.STOP -> WidgetActions.stopCommand()
            WidgetCommandKind.OPEN -> WidgetActions.blindCommand(device, open = true)
            WidgetCommandKind.CLOSE -> WidgetActions.blindCommand(device, open = false)
            WidgetCommandKind.TOGGLE -> WidgetActions.toggleCommand(device)
        }
        Log.d(TAG, "Command for ${device.name}: idx=${device.idx}, url=${command.jsonUrl}, action=${command.jsonAction}")

        // the next state at once; a copy, the cache is only changed by what the server confirms
        val next = WidgetCache.deviceFrom(baseJson, entity.isScene)
        if (next != null && WidgetActions.optimistic(next, command) != null) {
            WidgetActions.applyOptimistic(next, command)
            WidgetRefresher.drawDevice(app, widgetId, next, null)
        }

        // read here, on the store thread
        val code = WidgetCodes.open(entity.password)?.takeIf { it.isNotEmpty() }
        WidgetStore.postMain {
            val once = AtomicBoolean(false)
            fun failed(noticeRes: Int) {
                if (!once.compareAndSet(false, true)) return
                // the command may have run (a timeout, a lost answer): look at the device before giving up
                WidgetStore.postMain { recover(app, entity, server, baseJson, noticeRes, deadline, finish) }
            }
            fun sent() {
                if (!once.compareAndSet(false, true)) return
                confirm(app, entity, server, baseJson, next, deadline, finish)
            }
            val sendTimeout = deadline.sendTimeout(now())
            if (sendTimeout == null) {
                if (once.compareAndSet(false, true)) {
                    WidgetStore.execute { drawPrevious(app, entity, baseJson, R.string.widget_command_failed, finish) }
                }
                return@postMain
            }
            val receiver = object : setCommandReceiver {
                override fun onReceiveResult(result: String?) {
                    Log.d(TAG, "Command sent for ${device.name}: $result")
                    when (WidgetCommandResult.parse(result)) {
                        WidgetCommandResult.OK -> sent()
                        WidgetCommandResult.REJECTED -> failed(R.string.widget_command_rejected)
                        WidgetCommandResult.UNKNOWN -> failed(R.string.widget_command_failed)
                    }
                }

                override fun onError(error: Exception?) {
                    Log.e(TAG, "Command failed for ${device.name}", error)
                    failed(
                        if (error is SignInNeededException) nl.hnogames.domoticzapi.R.string.sign_in_needed
                        else R.string.widget_command_failed
                    )
                }
            }
            try {
                WidgetDomoticz.forServer(app, server)
                    .setAction(device.idx, command.jsonUrl, command.jsonAction, 0, code, receiver)
                main.postDelayed({ failed(R.string.widget_command_failed) }, sendTimeout)
            } catch (e: Exception) {
                Log.e(TAG, "Command for ${device.name} failed to start", e)
                failed(R.string.widget_command_failed)
            }
        }
    }

    /**
     * Main thread. The send failed, was rejected or timed out: fetch the device if the budget allows (it may have
     * changed anyway). A changed state is drawn as it is; an unchanged one, or no answer, shows the previous state
     * with the notice.
     */
    private fun recover(
        app: Context, entity: WidgetEntity, server: ServerInfo, baseJson: String, noticeRes: Int,
        deadline: WidgetDeadline, finish: Runnable
    ) {
        val timeout = deadline.recoveryTimeout(now())
        if (timeout == null) {
            WidgetStore.execute { drawPrevious(app, entity, baseJson, noticeRes, finish) }
            return
        }
        val once = AtomicBoolean(false)
        WidgetRefresher.fetchJson(app, entity.isScene, entity.entityIdx, server, { json ->
            if (once.compareAndSet(false, true)) WidgetStore.execute {
                val dao = WidgetStore.dao(app)
                val now = System.currentTimeMillis()
                dao.updateCache(entity.widgetId, json, now)
                dao.markAttempt(entity.widgetId, now, WidgetErrors.NONE)
                val before = WidgetCache.deviceFrom(baseJson, entity.isScene)
                val fresh = WidgetCache.deviceFrom(json, entity.isScene)
                val rejected = noticeRes == R.string.widget_command_rejected
                when (WidgetRecovery.decide(rejected, before?.statusBoolean, fresh?.statusBoolean)) {
                    RecoveryDraw.FRESH_WITH_NOTICE ->
                        WidgetRefresher.drawDevice(app, entity.widgetId, fresh!!, app.getString(noticeRes))
                    RecoveryDraw.PREVIOUS_WITH_NOTICE ->
                        WidgetCache.deviceFrom(baseJson, entity.isScene)?.let {
                            WidgetRefresher.drawDevice(app, entity.widgetId, it, app.getString(noticeRes))
                        } ?: WidgetRefresher.drawStored(app, entity.widgetId, WidgetGateAction.NORMAL)
                    // the command did run (or the device changed otherwise): show what the server has
                    RecoveryDraw.STORED -> WidgetRefresher.drawStored(app, entity.widgetId, WidgetGateAction.NORMAL)
                }
                WidgetStore.postMain(finish)
            }
        }, {
            if (once.compareAndSet(false, true)) WidgetStore.execute { drawPrevious(app, entity, baseJson, noticeRes, finish) }
        })
        main.postDelayed({
            if (once.compareAndSet(false, true)) WidgetStore.execute { drawPrevious(app, entity, baseJson, noticeRes, finish) }
        }, timeout)
    }

    /** The command went through: fetch the device and draw it; without an answer keep the position it set. */
    private fun confirm(
        app: Context, entity: WidgetEntity, server: ServerInfo, baseJson: String, next: DevicesInfo?,
        deadline: WidgetDeadline, finish: Runnable
    ) {
        val widgetId = entity.widgetId
        val once = AtomicBoolean(false)

        /** No confirmation (error, or the window ended): the cache takes the optimistic position, so a redraw keeps it. */
        fun keepOptimistic(code: Int) {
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
        }

        val timeout = deadline.confirmTimeout(now())
        if (timeout == null) {
            keepOptimistic(WidgetErrors.NETWORK)
            return
        }
        WidgetRefresher.fetchJson(app, entity.isScene, entity.entityIdx, server, { json ->
            if (once.compareAndSet(false, true)) WidgetStore.execute {
                val dao = WidgetStore.dao(app)
                val now = System.currentTimeMillis()
                dao.updateCache(widgetId, json, now)
                dao.markAttempt(widgetId, now, WidgetErrors.NONE)
                WidgetRefresher.drawStored(app, widgetId, WidgetGateAction.NORMAL)
                WidgetStore.postMain(finish)
            }
        }, { code -> keepOptimistic(code) })
        main.postDelayed({ keepOptimistic(WidgetErrors.NETWORK) }, timeout)
    }
}
