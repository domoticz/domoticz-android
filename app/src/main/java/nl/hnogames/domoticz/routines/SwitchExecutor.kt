package nl.hnogames.domoticz.routines

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import nl.hnogames.domoticz.speech.SwitchResponse
import nl.hnogames.domoticz.ui.device.color.ColorJsonSupport
import nl.hnogames.domoticz.ui.device.color.ColorSendPlan
import nl.hnogames.domoticz.ui.device.color.sendColourPlan
import nl.hnogames.domoticz.widgets.WidgetCommandResult
import nl.hnogames.domoticz.widgets.WidgetDeadline
import nl.hnogames.domoticz.widgets.WidgetDomoticz
import nl.hnogames.domoticz.widgets.WidgetServers
import nl.hnogames.domoticzapi.Utils.SignInNeededException
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.DomoticzValues
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.SceneDevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver
import nl.hnogames.domoticzapi.Utils.ServerUtil
import java.util.ArrayList
import java.util.concurrent.atomic.AtomicBoolean

/** One switch target, reduced to what running it needs. */
data class SwitchTarget(
    val idx: Int,
    val password: String?,
    val value: String?,
    val isSceneOrGroup: Boolean,
    /** The server the entry is scoped to; both null for an entry saved before scoping (it follows the active server). */
    val serverId: String?,
    val serverName: String?,
) {
    /** Without the passcode, and without ids and names. */
    override fun toString() = "SwitchTarget(idx=$idx, scene=$isSceneOrGroup)"
}

/** What came of a switch run. Reported once. */
enum class RunOutcome {
    /** The server answered OK. */
    SENT,

    /** The stored passcode was refused ("WRONG CODE"). */
    WRONG_CODE,

    /** The server answered with an error. */
    REJECTED,

    /** No answer, no device, a network error or a timeout. */
    FAILED,

    /** The server asks for a two-factor code: nothing was sent. */
    SIGN_IN_NEEDED,

    /** The entry's server is no longer configured: kept, not fired. */
    SERVER_MISSING,

    /** The plan decided nothing is to be sent (for example the selector no longer shows the stored level). */
    NOTHING_TO_SEND,

    /** The caller refused to operate the device (voice never operates a lock). Nothing was sent. */
    REFUSED,
}

/** Pure server decision for a switch run: the widget rules ([WidgetServers.resolve]), without a session side. */
sealed class TargetServer {
    data class Found(val server: ServerInfo, val followsActive: Boolean) : TargetServer()
    object Missing : TargetServer()
}

/**
 * Runs a switch command on the server it belongs to, through the pinned per-server [WidgetDomoticz] instance (its session
 * cookie is scoped by [WidgetServers.sessionScope]), so it never switches the app's active server or its session.
 * Callback based, so a receiver can goAsync() and finish in the callback. Nothing sensitive is logged.
 */
object SwitchExecutor {
    private const val TAG = "SwitchExecutor"

    /** Match by unique id, then name; an unscoped entry uses [active]; a scoped entry whose server is gone is [TargetServer.Missing]. */
    @JvmStatic
    fun resolveServer(servers: List<ServerInfo>?, serverId: String?, serverName: String?, active: ServerInfo?): TargetServer {
        val resolution = WidgetServers.resolve(servers, serverId, serverName, active)
        val server = resolution.server ?: return TargetServer.Missing
        return TargetServer.Found(server, resolution.legacy)
    }

    /** The outcome of a request which failed with [error]. */
    @JvmStatic
    fun failureOf(error: Exception?): RunOutcome =
        if (error is SignInNeededException) RunOutcome.SIGN_IN_NEEDED else RunOutcome.FAILED

    /** The server answer to an outcome. [body] is what the set command returned. */
    @JvmStatic
    fun outcomeOf(body: String?): RunOutcome = when (WidgetCommandResult.parse(body)) {
        WidgetCommandResult.OK -> RunOutcome.SENT
        WidgetCommandResult.REJECTED ->
            if (SwitchResponse.reason(body).contains("WRONG CODE", ignoreCase = true)) RunOutcome.WRONG_CODE
            else RunOutcome.REJECTED
        WidgetCommandResult.UNKNOWN -> RunOutcome.FAILED
    }

    /** What a caller's planner decided to do with the fetched device. */
    sealed class PlannedStep {
        /** Send one set command; a [doubleValue] picks the double overload of setAction. */
        data class Send(val jsonUrl: Int, val jsonAction: Int, val value: Int, val doubleValue: Double? = null) : PlannedStep()

        /** Set a colour ([ColorSendPlan]); [level] is the raw dim level sent after it, null when the colour carries it. */
        data class Colour(val plan: ColorSendPlan, val level: Int?) : PlannedStep()

        /** Nothing is to be sent (the caller's plan found nothing to do). */
        object NoOp : PlannedStep()

        /** The caller refuses to operate this device. */
        object Refuse : PlannedStep()
    }

    /** The outcome a step ends in without a send; null when something is sent (the server answer decides). */
    @JvmStatic
    internal fun outcomeOf(step: PlannedStep): RunOutcome? = when (step) {
        is PlannedStep.Send, is PlannedStep.Colour -> null
        PlannedStep.NoOp -> RunOutcome.NOTHING_TO_SEND
        PlannedStep.Refuse -> RunOutcome.REFUSED
    }

    /**
     * Run [target] for [event]. [onDone] is called exactly once, on the main thread, within [timeoutMs].
     * Safe to call from any thread.
     */
    @JvmStatic
    @JvmOverloads
    fun run(
        context: Context,
        kind: StarterKind,
        event: StarterEvent,
        target: SwitchTarget,
        timeoutMs: Long = WidgetDeadline.TOTAL_MS,
        onDone: (RunOutcome) -> Unit,
    ) {
        runPlanned(context, kind, event, target, timeoutMs, { device ->
            val facts = SwitchDevice(
                device.switchTypeVal, device.statusBoolean, device.status, device.levelNames,
                if (target.isSceneOrGroup) device.type else null
            )
            val command = StarterCommandPlan.plan(kind, event, facts, target.isSceneOrGroup, target.value)
            if (command == null) PlannedStep.NoOp
            else PlannedStep.Send(command.jsonUrl, command.jsonAction, command.jsonValue)
        }) { outcome, _ -> onDone(outcome) }
    }

    /**
     * Like [run], but the caller's [planner] decides what to send from the fetched device. [onDone] gets the outcome and,
     * for a server refusal, the reason the server gave (null otherwise). Called exactly once, on the main thread.
     * [onNoDevice] is called just before [onDone] when the lookup found no such device.
     * With [onBlockedMember] (voice and routines) a scene or group is only switched after [SceneMemberGuard] has read its
     * members; a block is reported to it just before [onDone] gets [RunOutcome.REFUSED].
     */
    @JvmStatic
    fun runPlanned(
        context: Context,
        kind: StarterKind,
        event: StarterEvent,
        target: SwitchTarget,
        timeoutMs: Long,
        planner: (DevicesInfo) -> PlannedStep,
        onNoDevice: () -> Unit = {},
        onBlockedMember: ((SceneBlock) -> Unit)? = null,
        onDone: (RunOutcome, String?) -> Unit,
    ) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val once = AtomicBoolean(false)
        lateinit var timeout: Runnable
        fun done(outcome: RunOutcome, reason: String? = null) {
            if (once.compareAndSet(false, true)) {
                main.removeCallbacks(timeout)
                onDone(outcome, reason)
            }
        }
        timeout = Runnable { done(RunOutcome.FAILED) }
        main.post {
            try {
                start(app, main, kind, target, timeoutMs, planner, onNoDevice, onBlockedMember, ::done, once, timeout)
            } catch (e: Exception) {
                Log.e(TAG, "$kind starter for idx ${target.idx} failed to start", e)
                done(RunOutcome.FAILED)
            }
        }
    }

    private fun start(
        app: Context, main: Handler, kind: StarterKind, target: SwitchTarget,
        timeoutMs: Long, planner: (DevicesInfo) -> PlannedStep, onNoDevice: () -> Unit,
        onBlockedMember: ((SceneBlock) -> Unit)?,
        done: (RunOutcome, String?) -> Unit,
        once: AtomicBoolean, timeout: Runnable,
    ) {
        val util = ServerUtil(app)
        val resolved = resolveServer(util.serverList, target.serverId, target.serverName, util.activeServer)
        val server = (resolved as? TargetServer.Found)?.server
        if (server == null) {
            Log.w(TAG, "Skipping $kind starter for idx ${target.idx}: server \"${target.serverName.orEmpty()}\" is not configured")
            done(RunOutcome.SERVER_MISSING, null)
            return
        }
        val domoticz = WidgetDomoticz.forServer(app, server)
        main.postDelayed(timeout, timeoutMs)
        val run = PlannedRun(isDone = once::get, planner = { d ->
            try {
                planner(d)
            } catch (e: Exception) {
                Log.w(TAG, "$kind starter for idx ${target.idx}: planning failed: ${e.javaClass.simpleName}")
                throw e
            }
        }, send = { step ->
            if (onBlockedMember == null || !target.isSceneOrGroup) sendStep(domoticz, kind, target, step, once::get, done)
            else SceneMemberGuard.sendChecked(
                isDone = once::get,
                readMembers = { result -> readMembers(domoticz, target.idx, result, done) },
                readDevices = { ids, result -> readDevices(domoticz, ids, result, done) },
                send = { sendStep(domoticz, kind, target, step, once::get, done) },
                blocked = { block ->
                    Log.w(TAG, "$kind starter for idx ${target.idx}: scene not switched: $block")
                    onBlockedMember(block)
                    done(RunOutcome.REFUSED, null)
                },
            )
        }, done = done, onNoDevice = onNoDevice)
        domoticz.getDevice(object : DevicesReceiver {
            override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {}

            override fun onReceiveDevice(device: DevicesInfo?) = run.onDevice(device)

            override fun onError(error: Exception?) {
                Log.w(TAG, "$kind starter for idx ${target.idx}: device lookup failed: ${error?.javaClass?.simpleName}")
                // a reply without a result: the server has no device with this idx
                if (!once.get() && error != null && Domoticz.isMissingResult(error)) onNoDevice()
                done(failureOf(error), null)
            }
        }, target.idx, target.isSceneOrGroup)
    }

    /** A read of a scene which wants a code ends the run as that, not as a scene which cannot be read. */
    private fun unread(error: Exception?, done: (RunOutcome, String?) -> Unit, unreadable: () -> Unit) {
        if (failureOf(error) == RunOutcome.SIGN_IN_NEEDED) done(RunOutcome.SIGN_IN_NEEDED, null) else unreadable()
    }

    private fun readMembers(
        domoticz: Domoticz, sceneIdx: Int, result: (List<Int>?) -> Unit, done: (RunOutcome, String?) -> Unit,
    ) {
        domoticz.getSceneDevices(object : SceneDevicesReceiver {
            override fun onReceiveSceneDevices(deviceIds: List<Int>?) = result(deviceIds)

            override fun onError(error: Exception?) = unread(error, done) { result(null) }
        }, sceneIdx)
    }

    private fun readDevices(
        domoticz: Domoticz, ids: List<Int>, result: (List<DevicesInfo>?) -> Unit,
        done: (RunOutcome, String?) -> Unit,
    ) {
        domoticz.getDevicesByIds(object : DevicesReceiver {
            override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) = result(mDevicesInfo)

            override fun onReceiveDevice(device: DevicesInfo?) {}

            override fun onError(error: Exception?) = unread(error, done) { result(null) }
        }, ids)
    }

    /**
     * One command of a [PlannedStep.Colour]: [error] is a transport error, with [outcome] as what it comes to, else
     * [body] is what the server said.
     */
    internal data class Reply(val error: Boolean, val body: String?, val outcome: RunOutcome = RunOutcome.FAILED)

    /**
     * Send [step] as the colour sheet does: a refused JSON colour is tried once more as a hue and remembered by
     * [jsonFailed], and a level follows a colour that was taken. Nothing more is sent once the run [isDone].
     */
    internal fun sendColour(
        step: PlannedStep.Colour,
        isDone: () -> Boolean,
        colour: (ColorSendPlan, (Reply) -> Unit) -> Unit,
        level: (Int, (Reply) -> Unit) -> Unit,
        jsonFailed: () -> Unit,
        done: (RunOutcome, String?) -> Unit,
    ) {
        fun finish(reply: Reply) {
            val outcome = if (reply.error) reply.outcome else outcomeOf(reply.body)
            val reason = if (outcome == RunOutcome.SENT || reply.error) null
            else SwitchResponse.reason(reply.body).takeIf { it.isNotEmpty() }
            done(outcome, reason)
        }

        fun send(plan: ColorSendPlan) {
            colour(plan) { reply ->
                val fallback = ColorSendPlan.fallback(plan)
                    ?.takeIf { ColorSendPlan.shouldFallBack(reply.error, reply.body) }
                if (fallback != null) {
                    jsonFailed()
                    if (isDone()) finish(reply) else send(fallback)
                } else if (step.level != null && !reply.error && outcomeOf(reply.body) == RunOutcome.SENT && !isDone()) {
                    level(step.level) { finish(it) }
                } else {
                    finish(reply)
                }
            }
        }
        send(step.plan)
    }

    private fun sendColourStep(
        domoticz: Domoticz, kind: StarterKind, target: SwitchTarget, step: PlannedStep.Colour,
        isDone: () -> Boolean, done: (RunOutcome, String?) -> Unit,
    ) {
        fun receiver(reply: (Reply) -> Unit) = object : setCommandReceiver {
            override fun onReceiveResult(result: String?) = reply(Reply(false, result))

            override fun onError(error: Exception?) {
                Log.w(TAG, "$kind starter for idx ${target.idx} failed: ${error?.javaClass?.simpleName}")
                reply(Reply(true, null, failureOf(error)))
            }
        }
        sendColour(
            step, isDone,
            colour = { plan, reply -> domoticz.sendColourPlan(target.idx, plan, target.password, receiver(reply)) },
            level = { raw, reply ->
                domoticz.setAction(
                    target.idx, DomoticzValues.Json.Url.Set.SWITCHES, DomoticzValues.Device.Dimmer.Action.DIM_LEVEL,
                    raw, target.password, receiver(reply)
                )
            },
            jsonFailed = { ColorJsonSupport.markFailed(target.serverId.orEmpty(), target.idx) },
            done = { outcome, reason ->
                Log.d(TAG, "$kind starter for idx ${target.idx}: $outcome")
                done(outcome, reason)
            },
        )
    }

    private fun sendStep(
        domoticz: Domoticz, kind: StarterKind, target: SwitchTarget, step: PlannedStep,
        isDone: () -> Boolean, done: (RunOutcome, String?) -> Unit,
    ) {
        if (step is PlannedStep.Colour) return sendColourStep(domoticz, kind, target, step, isDone, done)
        if (step !is PlannedStep.Send) return
        val receiver = object : setCommandReceiver {
            override fun onReceiveResult(result: String?) {
                val outcome = outcomeOf(result)
                Log.d(TAG, "$kind starter for idx ${target.idx}: $outcome")
                val reason = if (outcome == RunOutcome.SENT) null else SwitchResponse.reason(result).takeIf { it.isNotEmpty() }
                done(outcome, reason)
            }

            override fun onError(error: Exception?) {
                Log.w(TAG, "$kind starter for idx ${target.idx} failed: ${error?.javaClass?.simpleName}")
                done(failureOf(error), null)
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
    private val planner: (DevicesInfo) -> SwitchExecutor.PlannedStep,
    private val send: (SwitchExecutor.PlannedStep) -> Unit,
    private val done: (RunOutcome, String?) -> Unit,
    private val onNoDevice: () -> Unit = {},
) {
    fun onDevice(device: DevicesInfo?) {
        if (isDone()) return
        if (device == null) {
            onNoDevice()
            done(RunOutcome.FAILED, null)
            return
        }
        val step = try {
            planner(device)
        } catch (e: Exception) {
            done(RunOutcome.FAILED, null)
            return
        }
        val unsent = SwitchExecutor.outcomeOf(step)
        if (unsent != null) {
            done(unsent, null)
            return
        }
        if (isDone()) return
        send(step)
    }
}
