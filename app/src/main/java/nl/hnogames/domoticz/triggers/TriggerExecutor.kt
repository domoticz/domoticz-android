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
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.SceneDevicesReceiver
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

    /** The caller refused to operate the device (voice never operates a lock). Nothing was sent. */
    REFUSED,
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

    /** What a caller's planner decided to do with the fetched device. */
    sealed class PlannedStep {
        /** Send one set command; a [doubleValue] picks the double overload of setAction. */
        data class Send(val jsonUrl: Int, val jsonAction: Int, val value: Int, val doubleValue: Double? = null) : PlannedStep()

        /** Nothing is to be sent (the caller's plan found nothing to do). */
        object NoOp : PlannedStep()

        /** The caller refuses to operate this device. */
        object Refuse : PlannedStep()
    }

    /** The outcome a step ends in without a send; null for [PlannedStep.Send] (the server answer decides). */
    @JvmStatic
    internal fun outcomeOf(step: PlannedStep): TriggerOutcome? = when (step) {
        is PlannedStep.Send -> null
        PlannedStep.NoOp -> TriggerOutcome.NOTHING_TO_SEND
        PlannedStep.Refuse -> TriggerOutcome.REFUSED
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
        runPlanned(context, kind, event, target, timeoutMs, { device ->
            val facts = TriggerDevice(
                device.switchTypeVal, device.statusBoolean, device.status, device.levelNames,
                if (target.isSceneOrGroup) device.type else null
            )
            val command = TriggerCommandPlan.plan(kind, event, facts, target.isSceneOrGroup, target.value)
            if (command == null) PlannedStep.NoOp
            else PlannedStep.Send(command.jsonUrl, command.jsonAction, command.jsonValue)
        }) { outcome, _ -> onDone(outcome) }
    }

    /**
     * Like [run], but the caller's [planner] decides what to send from the fetched device. [onDone] gets the outcome and,
     * for a server refusal, the reason the server gave (null otherwise). Called exactly once, on the main thread.
     * [onNoDevice] is called just before [onDone] when the lookup found no such device.
     * With [onBlockedMember] (voice and routines) a scene or group is only switched after [SceneMemberGuard] has read its
     * members; a block is reported to it just before [onDone] gets [TriggerOutcome.REFUSED].
     */
    @JvmStatic
    fun runPlanned(
        context: Context,
        kind: TriggerKind,
        event: TriggerEvent,
        target: TriggerTarget,
        timeoutMs: Long,
        planner: (DevicesInfo) -> PlannedStep,
        onNoDevice: () -> Unit = {},
        onBlockedMember: ((SceneBlock) -> Unit)? = null,
        onDone: (TriggerOutcome, String?) -> Unit,
    ) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val once = AtomicBoolean(false)
        lateinit var timeout: Runnable
        fun done(outcome: TriggerOutcome, reason: String? = null) {
            if (once.compareAndSet(false, true)) {
                main.removeCallbacks(timeout)
                record(app, kind, event, target, outcome)
                onDone(outcome, reason)
            }
        }
        timeout = Runnable { done(TriggerOutcome.FAILED) }
        main.post {
            try {
                start(app, main, kind, target, timeoutMs, planner, onNoDevice, onBlockedMember, ::done, once, timeout)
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
        app: Context, main: Handler, kind: TriggerKind, target: TriggerTarget,
        timeoutMs: Long, planner: (DevicesInfo) -> PlannedStep, onNoDevice: () -> Unit,
        onBlockedMember: ((SceneBlock) -> Unit)?,
        done: (TriggerOutcome, String?) -> Unit,
        once: AtomicBoolean, timeout: Runnable,
    ) {
        val util = ServerUtil(app)
        val resolved = resolveServer(util.serverList, target.serverId, target.serverName, util.activeServer)
        val server = (resolved as? TriggerServer.Found)?.server
        if (server == null) {
            Log.w(TAG, "Skipping $kind trigger for idx ${target.idx}: server \"${target.serverName.orEmpty()}\" is not configured")
            done(TriggerOutcome.SERVER_MISSING, null)
            return
        }
        val domoticz = WidgetDomoticz.forServer(app, server)
        main.postDelayed(timeout, timeoutMs)
        val run = PlannedRun(isDone = once::get, planner = { d ->
            try {
                planner(d)
            } catch (e: Exception) {
                Log.w(TAG, "$kind trigger for idx ${target.idx}: planning failed: ${e.javaClass.simpleName}")
                throw e
            }
        }, send = { step ->
            if (onBlockedMember == null || !target.isSceneOrGroup) sendStep(domoticz, kind, target, step, done)
            else SceneMemberGuard.sendChecked(
                isDone = once::get,
                readMembers = { result -> readMembers(domoticz, target.idx, result) },
                readDevices = { ids, result -> readDevices(domoticz, ids, result) },
                send = { sendStep(domoticz, kind, target, step, done) },
                blocked = { block ->
                    Log.w(TAG, "$kind trigger for idx ${target.idx}: scene not switched: $block")
                    onBlockedMember(block)
                    done(TriggerOutcome.REFUSED, null)
                },
            )
        }, done = done, onNoDevice = onNoDevice)
        domoticz.getDevice(object : DevicesReceiver {
            override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {}

            override fun onReceiveDevice(device: DevicesInfo?) = run.onDevice(device)

            override fun onError(error: Exception?) {
                Log.w(TAG, "$kind trigger for idx ${target.idx}: device lookup failed: ${error?.javaClass?.simpleName}")
                // a reply without a result: the server has no device with this idx
                if (!once.get() && error != null && Domoticz.isMissingResult(error)) onNoDevice()
                done(TriggerOutcome.FAILED, null)
            }
        }, target.idx, target.isSceneOrGroup)
    }

    private fun readMembers(domoticz: Domoticz, sceneIdx: Int, result: (List<Int>?) -> Unit) {
        domoticz.getSceneDevices(object : SceneDevicesReceiver {
            override fun onReceiveSceneDevices(deviceIds: List<Int>?) = result(deviceIds)

            override fun onError(error: Exception?) = result(null)
        }, sceneIdx)
    }

    private fun readDevices(domoticz: Domoticz, ids: List<Int>, result: (List<DevicesInfo>?) -> Unit) {
        domoticz.getDevicesByIds(object : DevicesReceiver {
            override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) = result(mDevicesInfo)

            override fun onReceiveDevice(device: DevicesInfo?) {}

            override fun onError(error: Exception?) = result(null)
        }, ids)
    }

    private fun sendStep(
        domoticz: Domoticz, kind: TriggerKind, target: TriggerTarget, step: PlannedStep.Send,
        done: (TriggerOutcome, String?) -> Unit,
    ) {
        val receiver = object : setCommandReceiver {
            override fun onReceiveResult(result: String?) {
                val outcome = outcomeOf(result)
                Log.d(TAG, "$kind trigger for idx ${target.idx}: $outcome")
                val reason = if (outcome == TriggerOutcome.SENT) null else SwitchResponse.reason(result).takeIf { it.isNotEmpty() }
                done(outcome, reason)
            }

            override fun onError(error: Exception?) {
                Log.w(TAG, "$kind trigger for idx ${target.idx} failed: ${error?.javaClass?.simpleName}")
                done(TriggerOutcome.FAILED, null)
            }
        }
        if (step.doubleValue != null)
            domoticz.setAction(target.idx, step.jsonUrl, step.jsonAction, step.doubleValue, target.password, receiver)
        else
            domoticz.setAction(target.idx, step.jsonUrl, step.jsonAction, step.value, target.password, receiver)
    }
}

/**
 * The device-arrived half of a planned run, without Android: nothing is planned or sent once the run is [isDone] (the
 * deadline passed), and the deadline is checked again after planning, before the send.
 */
internal class PlannedRun(
    private val isDone: () -> Boolean,
    private val planner: (DevicesInfo) -> TriggerExecutor.PlannedStep,
    private val send: (TriggerExecutor.PlannedStep.Send) -> Unit,
    private val done: (TriggerOutcome, String?) -> Unit,
    private val onNoDevice: () -> Unit = {},
) {
    fun onDevice(device: DevicesInfo?) {
        if (isDone()) return
        if (device == null) {
            onNoDevice()
            done(TriggerOutcome.FAILED, null)
            return
        }
        val step = try {
            planner(device)
        } catch (e: Exception) {
            done(TriggerOutcome.FAILED, null)
            return
        }
        if (step !is TriggerExecutor.PlannedStep.Send) {
            done(TriggerExecutor.outcomeOf(step) ?: TriggerOutcome.FAILED, null)
            return
        }
        if (isDone()) return
        send(step)
    }
}
