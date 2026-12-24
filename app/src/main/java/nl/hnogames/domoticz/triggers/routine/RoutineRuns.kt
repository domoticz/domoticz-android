package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import nl.hnogames.domoticz.speech.VoiceSetpointBounds
import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerServer
import nl.hnogames.domoticz.triggers.TriggerTarget
import nl.hnogames.domoticz.triggers.run.RunScheduler
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.utils.SharedPrefUtil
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
        return RoutineExecution(
            log = RoutineRunLog.of(app),
            find = find,
            kindEnabled = { kind ->
                when (kind) {
                    TriggerKind.NFC -> prefs.isNFCEnabled
                    TriggerKind.QR -> prefs.isQRCodeEnabled
                    TriggerKind.WIFI -> prefs.isWifiEnabled
                    TriggerKind.BLUETOOTH -> prefs.isBluetoothEnabled
                    TriggerKind.BEACON -> prefs.isBeaconEnabled
                    TriggerKind.GEOFENCE -> prefs.isGeofenceEnabled
                    TriggerKind.SPEECH -> prefs.isSpeechEnabled
                }
            },
            facts = { routine, needed, done -> readFacts(app, thread, routine, needed, done) },
            port = { routine, request, action, timeoutMs, done ->
                // the answer comes on the main thread
                send(app, routine, request, action, timeoutMs) { answer ->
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
        )
    }

    /**
     * Reads what the checks need from the routine's own server, through its pinned instance. Nothing is kept for another
     * run. [done] is called on [thread]; a caller sets its own time limit.
     */
    fun readFacts(app: Context, thread: Handler, routine: Routine, needed: FactsNeeded, done: (CheckFacts) -> Unit) {
        val answer: (CheckFacts) -> Unit = { facts -> thread.post { done(facts) } }
        // Domoticz instances are made on the main thread
        Handler(Looper.getMainLooper()).post {
            try {
                val server = server(app, routine)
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
        val found = TriggerExecutor.resolveServer(util.serverList, routine.serverId, routine.serverName, util.activeServer)
        return (found as? TriggerServer.Found)?.server
    }

    private fun stored(app: Context, id: String): Routine? =
        (RoutineStore.of(app).list() as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>()
            .firstOrNull { it.routine.id == id }?.routine

    /** On the routine's own server, through its pinned instance; no passcode, so protected devices stay refused. */
    private fun send(
        app: Context, routine: Routine, request: RunRequest, action: RoutineAction, timeoutMs: Long,
        done: (ActionAnswer) -> Unit,
    ) {
        var refusal: RoutineRefusal? = null
        var missing = false
        var planned = false
        TriggerExecutor.runPlanned(
            app, request.kind, request.event,
            TriggerTarget(action.idx, null, null, action.isSceneOrGroup, routine.serverId, routine.serverName),
            timeoutMs,
            planner = { device ->
                planned = true
                val plan = RoutineActionPlanner.plan(
                    action, request.kind, request.event, device, DeviceUiMapper(MapperConfig()),
                    bounds(app, routine), Locale.getDefault(), serverId = routine.serverId.orEmpty(), spoken = request.spoken,
                )
                when (plan) {
                    is RoutinePlan.Step -> plan.step
                    is RoutinePlan.Refused -> {
                        refusal = plan.reason
                        TriggerExecutor.PlannedStep.Refuse
                    }
                }
            },
            onNoDevice = { missing = true },
            onBlockedMember = { block ->
                refusal = when (block) {
                    SceneBlock.GUARDED -> RoutineRefusal.MEMBER_GUARDED
                    SceneBlock.UNREADABLE -> RoutineRefusal.MEMBERS_UNREADABLE
                }
            },
        ) { outcome, reason -> done(ActionAnswer(outcome, reason, refusal, missing, planned)) }
    }

    /** The temperature set preferences of the unit of the routine's server. */
    private fun bounds(app: Context, routine: Routine): VoiceSetpointBounds {
        val sign = runCatching { server(app, routine)?.getConfigInfo(app)?.tempSign }.getOrNull()
            .orEmpty().ifEmpty { "C" }
        val prefs = SharedPrefUtil(app)
        return VoiceSetpointBounds(prefs.getTemperatureSetMin(sign).toDouble(), prefs.getTemperatureSetMax(sign).toDouble())
    }
}
