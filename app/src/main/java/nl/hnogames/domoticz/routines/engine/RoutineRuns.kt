package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.billing.EntitlementRepository
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import nl.hnogames.domoticz.speech.VoiceSetpointBounds
import nl.hnogames.domoticz.routines.SceneBlock
import nl.hnogames.domoticz.routines.SwitchExecutor
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.TargetServer
import nl.hnogames.domoticz.routines.SwitchTarget
import nl.hnogames.domoticz.routines.run.RunScheduler
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.widgets.WidgetUpdateHelper
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil
import java.time.ZoneId
import java.util.Locale

/** Wires [RoutineExecution] to the app: the stored settings, the facts for the checks and the sending of actions. */
object RoutineRuns {
    private const val TAG = "RoutineWorker"

    /**
     * The run of one routine, used on [thread]'s thread only. [find] gives the routine to run, by default the stored one;
     * [progress] hears about a test.
     */
    fun execution(
        app: Context, thread: Handler, find: (String) -> Routine? = { stored(app, it) }, progress: (RunUpdate) -> Unit = {},
    ): RoutineExecution {
        val prefs = SharedPrefUtil(app)
        // a routine of the active server keeps the one of its first request, for its checks and every action
        val pinned = Pinned<ServerInfo>()
        val serverOf = { routine: Routine ->
            if (!routine.activeServer) server(app, routine) else pinned.get { server(app, routine) }
        }
        return RoutineExecution(
            log = RoutineRunLog.of(app),
            find = find,
            // work that was queued before a pause is refused too
            kindEnabled = { kind ->
                !EntitlementRepository.isPaused() && when (kind) {
                    StarterKind.NFC -> prefs.isNFCEnabled
                    StarterKind.QR -> prefs.isQRCodeEnabled
                    StarterKind.WIFI -> prefs.isWifiEnabled
                    StarterKind.BLUETOOTH -> prefs.isBluetoothEnabled
                    StarterKind.BEACON -> prefs.isBeaconEnabled
                    StarterKind.GEOFENCE -> prefs.isGeofenceEnabled
                    StarterKind.SPEECH -> prefs.isSpeechEnabled
                }
            },
            facts = { routine, needed, done -> readFacts(app, thread, routine, needed, serverOf, done) },
            port = { routine, request, action, timeoutMs, done ->
                // the answer comes on the main thread
                send(app, routine, serverOf, request, action, timeoutMs) { answer ->
                    if (thread.looper == Looper.myLooper()) done(answer) else thread.post { done(answer) }
                }
            },
            notify = { RoutineNotifications.show(app, it) },
            scheduler = RunScheduler { delayMs, task ->
                val runnable = Runnable { task() }
                thread.postDelayed(runnable, delayMs)
                return@RunScheduler { thread.removeCallbacks(runnable) }
            },
            now = System::currentTimeMillis,
            clock = SystemClock::elapsedRealtime,
            zone = ZoneId.systemDefault(),
            locale = Locale.getDefault(),
            trace = { Log.i(TAG, it) },
            progress = progress,
            paused = { EntitlementRepository.isPaused() },
            reloadWidgets = {
                try {
                    WidgetUpdateHelper.requestImmediateReload(app)
                } catch (e: Exception) {
                    Log.w(TAG, "Could not reload the widgets: ${e.javaClass.simpleName}")
                }
            },
        )
    }

    /**
     * Reads what the checks need from the routine's own server, through its pinned instance. Nothing is kept for another
     * run. [done] is called on [thread]; a caller sets its own time limit.
     */
    fun readFacts(
        app: Context, thread: Handler, routine: Routine, needed: FactsNeeded, done: (CheckFacts) -> Unit,
    ) = readFacts(app, thread, routine, needed, { server(app, it) }, done)

    private fun readFacts(
        app: Context, thread: Handler, routine: Routine, needed: FactsNeeded, serverOf: (Routine) -> ServerInfo?,
        done: (CheckFacts) -> Unit,
    ) {
        val answer: (CheckFacts) -> Unit = { facts -> thread.post { done(facts) } }
        // Domoticz instances are made on the main thread
        Handler(Looper.getMainLooper()).post {
            try {
                val server = serverOf(routine)
                if (server == null) answer(CheckFacts())
                else RoutineFactsRead.read(needed, DomoticzFactsSource(app, server), System::currentTimeMillis, answer)
            } catch (e: Exception) {
                Log.w(TAG, "Could not read for the checks: ${e.javaClass.simpleName}")
                answer(CheckFacts())
            }
        }
    }

    private fun server(app: Context, routine: Routine): ServerInfo? {
        val util = ServerUtil(app)
        val found = SwitchExecutor.resolveServer(util.serverList, routine.serverId, routine.serverName, util.activeServer)
        return (found as? TargetServer.Found)?.server
    }

    private fun stored(app: Context, id: String): Routine? =
        (RoutineStore.of(app).list() as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>()
            .firstOrNull { it.routine.id == id }?.routine

    /** On the routine's own server, through its pinned instance, with the passcode stored for this action, if any. */
    private fun send(
        app: Context, routine: Routine, serverOf: (Routine) -> ServerInfo?, request: RunRequest, action: RoutineAction,
        timeoutMs: Long, done: (ActionAnswer) -> Unit,
    ) {
        val pinned = if (routine.activeServer) serverOf(routine) else null
        val gate = SendGate.of(routine, pinned?.let { it.serverUniqueId to it.serverName }) { serverId, serverName ->
            runCatching { RoutineStore.of(app).code(routine, action, serverId, serverName, OldPin.of(pinned)) }.getOrDefault(CodeLookup.None)
        }
        if (gate is SendGate.Stop) {
            // posted: the answer of a send never comes inside the call
            Handler(Looper.getMainLooper()).post { done(gate.answer) }
            return
        }
        val (serverId, serverName, code) = gate as SendGate.Go
        var refusal: RoutineRefusal? = null
        var missing = false
        var planned = false
        SwitchExecutor.runPlanned(
            app, request.kind, request.event,
            SwitchTarget(action.idx, code, null, action.isSceneOrGroup, serverId, serverName),
            timeoutMs,
            planner = { device ->
                planned = true
                val plan = RoutineActionPlanner.plan(
                    action, request.kind, request.event, device, DeviceUiMapper(MapperConfig()),
                    bounds(app, serverOf(routine)), Locale.getDefault(), serverId = serverId.orEmpty(), spoken = request.spoken,
                )
                when (plan) {
                    is RoutinePlan.Step -> plan.step
                    is RoutinePlan.Refused -> {
                        refusal = plan.reason
                        SwitchExecutor.PlannedStep.Refuse
                    }
                }
            },
            onNoDevice = { missing = true },
            onBlockedMember = if (!RoutineActionPlanner.checksMembers(action, request.kind)) null else { block ->
                refusal = when (block) {
                    SceneBlock.GUARDED -> RoutineRefusal.MEMBER_GUARDED
                    SceneBlock.UNREADABLE -> RoutineRefusal.MEMBERS_UNREADABLE
                }
            },
        ) { outcome, reason -> done(ActionAnswer(outcome, reason, refusal, missing, planned)) }
    }

    /** The temperature set preferences of the unit of the routine's server. */
    private fun bounds(app: Context, server: ServerInfo?): VoiceSetpointBounds {
        val sign = runCatching { server?.getConfigInfo(app)?.tempSign }.getOrNull()
            .orEmpty().ifEmpty { "C" }
        val prefs = SharedPrefUtil(app)
        return VoiceSetpointBounds(prefs.getTemperatureSetMin(sign).toDouble(), prefs.getTemperatureSetMax(sign).toDouble())
    }
}
