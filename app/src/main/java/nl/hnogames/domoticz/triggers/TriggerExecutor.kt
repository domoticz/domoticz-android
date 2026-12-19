package nl.hnogames.domoticz.triggers

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import nl.hnogames.domoticz.speech.SwitchResponse
import nl.hnogames.domoticz.widgets.WidgetCommandResult
import nl.hnogames.domoticz.widgets.WidgetDeadline
import nl.hnogames.domoticz.widgets.WidgetDomoticz
import nl.hnogames.domoticz.widgets.WidgetServers
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver
import nl.hnogames.domoticzapi.Utils.ServerUtil
import java.util.ArrayList
import java.util.concurrent.atomic.AtomicBoolean

/** One stored trigger entry, reduced to what running it needs. */
data class TriggerTarget(
    val idx: Int,
    val password: String?,
    val value: String?,
    val isSceneOrGroup: Boolean,
    /** The server the entry is scoped to; both null for an entry saved before scoping (it follows the active server). */
    val serverId: String?,
    val serverName: String?,
    /** The id of the stored entry (its [TriggerKind.idField] value), used to record the last run; null records nothing. */
    val entryId: String? = null,
)

/** What came of running a trigger. Reported once. */
enum class TriggerOutcome {
    /** The server answered OK. */
    SENT,

    /** The stored passcode was refused ("WRONG CODE"). */
    WRONG_CODE,

    /** The server answered with an error. */
    REJECTED,

    /** No answer, no device, a network error or a timeout. */
    FAILED,

    /** The entry's server is no longer configured: kept, not fired. */
    SERVER_MISSING,

    /** The plan decided nothing is to be sent (for example the selector no longer shows the stored level). */
    NOTHING_TO_SEND,
}

/** Pure server decision for a trigger: the widget rules ([WidgetServers.resolve]), without a session side. */
sealed class TriggerServer {
    data class Found(val server: ServerInfo, val followsActive: Boolean) : TriggerServer()
    object Missing : TriggerServer()
}

/**
 * Runs a trigger on the server it belongs to, through the pinned per-server [WidgetDomoticz] instance (its session
 * cookie is scoped by [WidgetServers.sessionScope]), so it never switches the app's active server or its session.
 * Callback based, so a receiver can goAsync() and finish in the callback. Nothing sensitive is logged.
 */
object TriggerExecutor {
    private const val TAG = "TriggerExecutor"

    /** Match by unique id, then name; an unscoped entry uses [active]; a scoped entry whose server is gone is [TriggerServer.Missing]. */
    @JvmStatic
    fun resolveServer(servers: List<ServerInfo>?, serverId: String?, serverName: String?, active: ServerInfo?): TriggerServer {
        val resolution = WidgetServers.resolve(servers, serverId, serverName, active)
        val server = resolution.server ?: return TriggerServer.Missing
        return TriggerServer.Found(server, resolution.legacy)
    }

    /** The server answer to an outcome. [body] is what the set command returned. */
    @JvmStatic
    fun outcomeOf(body: String?): TriggerOutcome = when (WidgetCommandResult.parse(body)) {
        WidgetCommandResult.OK -> TriggerOutcome.SENT
        WidgetCommandResult.REJECTED ->
            if (SwitchResponse.reason(body).contains("WRONG CODE", ignoreCase = true)) TriggerOutcome.WRONG_CODE
            else TriggerOutcome.REJECTED
        WidgetCommandResult.UNKNOWN -> TriggerOutcome.FAILED
    }

    /**
     * Run [target] for [event]. [onDone] is called exactly once, on the main thread, within [timeoutMs].
     * Safe to call from any thread.
     */
    @JvmStatic
    @JvmOverloads
    fun run(
        context: Context,
        kind: TriggerKind,
        event: TriggerEvent,
        target: TriggerTarget,
        timeoutMs: Long = WidgetDeadline.TOTAL_MS,
        onDone: (TriggerOutcome) -> Unit,
    ) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val once = AtomicBoolean(false)
        fun done(outcome: TriggerOutcome) {
            if (once.compareAndSet(false, true)) {
                record(app, kind, event, target, outcome)
                onDone(outcome)
            }
        }
        main.post {
            try {
                start(app, main, kind, event, target, timeoutMs, ::done)
            } catch (e: Exception) {
                Log.e(TAG, "$kind trigger for idx ${target.idx} failed to start", e)
                done(TriggerOutcome.FAILED)
            }
        }
    }

    /** Every firing path ends in [run]'s done step, so the last run is recorded here once. Never throws into the caller. */
    private fun record(app: Context, kind: TriggerKind, event: TriggerEvent, target: TriggerTarget, outcome: TriggerOutcome) {
        try {
            if (target.entryId != null)
                TriggerRunLog.of(app).record(kind, target.entryId, TriggerLastRun(System.currentTimeMillis(), event, outcome))
        } catch (e: Exception) {
            Log.w(TAG, "Could not record the $kind run: ${e.javaClass.simpleName}")
        }
    }

    private fun start(
        app: Context, main: Handler, kind: TriggerKind, event: TriggerEvent, target: TriggerTarget,
        timeoutMs: Long, done: (TriggerOutcome) -> Unit,
    ) {
        val util = ServerUtil(app)
        val resolved = resolveServer(util.serverList, target.serverId, target.serverName, util.activeServer)
        val server = (resolved as? TriggerServer.Found)?.server
        if (server == null) {
            Log.w(TAG, "Skipping $kind trigger for idx ${target.idx}: server \"${target.serverName.orEmpty()}\" is not configured")
            done(TriggerOutcome.SERVER_MISSING)
            return
        }
        val domoticz = WidgetDomoticz.forServer(app, server)
        main.postDelayed({ done(TriggerOutcome.FAILED) }, timeoutMs)
        domoticz.getDevice(object : DevicesReceiver {
            override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {}

            override fun onReceiveDevice(device: DevicesInfo?) {
                if (device == null) {
                    done(TriggerOutcome.FAILED)
                    return
                }
                val facts = TriggerDevice(
                    device.switchTypeVal, device.statusBoolean, device.status, device.levelNames,
                    if (target.isSceneOrGroup) device.type else null
                )
                val command = TriggerCommandPlan.plan(kind, event, facts, target.isSceneOrGroup, target.value)
                if (command == null) {
                    done(TriggerOutcome.NOTHING_TO_SEND)
                    return
                }
                domoticz.setAction(
                    target.idx, command.jsonUrl, command.jsonAction, command.jsonValue, target.password,
                    object : setCommandReceiver {
                        override fun onReceiveResult(result: String?) {
                            val outcome = outcomeOf(result)
                            Log.d(TAG, "$kind trigger for idx ${target.idx}: $outcome")
                            done(outcome)
                        }

                        override fun onError(error: Exception?) {
                            Log.w(TAG, "$kind trigger for idx ${target.idx} failed: ${error?.javaClass?.simpleName}")
                            done(TriggerOutcome.FAILED)
                        }
                    })
            }

            override fun onError(error: Exception?) {
                Log.w(TAG, "$kind trigger for idx ${target.idx}: device lookup failed: ${error?.javaClass?.simpleName}")
                done(TriggerOutcome.FAILED)
            }
        }, target.idx, target.isSceneOrGroup)
    }
}
