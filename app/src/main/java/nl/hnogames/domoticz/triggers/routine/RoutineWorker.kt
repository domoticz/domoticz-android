package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.work.ForegroundInfo
import androidx.work.Worker
import androidx.work.WorkerParameters
import nl.hnogames.domoticz.speech.VoiceSetpointBounds
import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerServer
import nl.hnogames.domoticz.triggers.TriggerTarget
import nl.hnogames.domoticz.triggers.run.RunScheduler
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticzapi.Utils.ServerUtil
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Runs one routine for one event. It never asks to be retried: a run the process died in is recorded as interrupted by
 * [RoutineExecution] and not sent again.
 */
class RoutineWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var execution: RoutineExecution? = null

    @Volatile
    private var stopRequested = false

    override fun doWork(): Result {
        val request = request() ?: return Result.success()
        val finished = CountDownLatch(1)
        main.post {
            try {
                val run = execution(applicationContext)
                execution = run
                if (stopRequested) run.stop()
                run.start(request) { finished.countDown() }
            } catch (e: Exception) {
                Log.e(TAG, "Routine run failed: ${e.javaClass.simpleName}")
                finished.countDown()
            }
        }
        try {
            finished.await(AWAIT_MS, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        return Result.success()
    }

    override fun onStopped() {
        stopRequested = true
        main.post { execution?.stop() }
    }

    /** Only used below API 31, where expedited work runs as a foreground service; no service type is needed there. */
    override fun getForegroundInfo(): ForegroundInfo = RoutineNotifications.foreground(applicationContext)

    private fun request(): RunRequest? {
        val kind = TriggerKind.values().firstOrNull { it.name == inputData.getString(KIND) }
        val event = TriggerEvent.values().firstOrNull { it.name == inputData.getString(EVENT) }
        val routine = inputData.getString(ROUTINE)
        if (kind == null || event == null || routine == null) return null
        // a newer event of the same direction may have arrived while this run waited
        val time = synchronized(RoutineDispatcher.queueLock) {
            QueuePlan.eventTime(
                inputData.getLong(TIME, 0L), inputData.getLong(GENERATION, -1L),
                RoutineRunLog.of(applicationContext).queued(routine),
            )
        }
        return RunRequest(routine, kind, event, time, id.toString())
    }

    private fun execution(app: Context): RoutineExecution {
        val prefs = SharedPrefUtil(app)
        return RoutineExecution(
            log = RoutineRunLog.of(app),
            find = { id ->
                (RoutineStore.of(app).list() as? RoutineList.Ok)?.entries.orEmpty()
                    .filterIsInstance<RoutineEntry.Ready>()
                    .firstOrNull { it.routine.id == id }?.routine
            },
            kindEnabled = { kind ->
                when (kind) {
                    TriggerKind.NFC -> prefs.isNFCEnabled
                    TriggerKind.QR -> prefs.isQRCodeEnabled
                    TriggerKind.WIFI -> prefs.isWifiEnabled
                    TriggerKind.BLUETOOTH -> prefs.isBluetoothEnabled
                    TriggerKind.BEACON -> prefs.isBeaconEnabled
                    TriggerKind.GEOFENCE -> prefs.isGeofenceEnabled
                    TriggerKind.SPEECH -> false
                }
            },
            // no sun or sensor reader yet: checks that need one block the run
            facts = { CheckFacts() },
            port = { routine, request, action, timeoutMs, done -> send(app, routine, request, action, timeoutMs, done) },
            notify = { RoutineNotifications.show(app, it) },
            scheduler = RunScheduler { delayMs, task ->
                val runnable = Runnable { task() }
                main.postDelayed(runnable, delayMs)
                return@RunScheduler { main.removeCallbacks(runnable) }
            },
            now = System::currentTimeMillis,
            clock = SystemClock::elapsedRealtime,
            zone = ZoneId.systemDefault(),
            locale = Locale.getDefault(),
            trace = { Log.i(TAG, it) },
        )
    }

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
                    bounds(app, routine), Locale.getDefault(),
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
        val sign = runCatching {
            val util = ServerUtil(app)
            val found = TriggerExecutor.resolveServer(util.serverList, routine.serverId, routine.serverName, util.activeServer)
            (found as? TriggerServer.Found)?.server?.getConfigInfo(app)?.tempSign
        }.getOrNull().orEmpty().ifEmpty { "C" }
        val prefs = SharedPrefUtil(app)
        return VoiceSetpointBounds(prefs.getTemperatureSetMin(sign).toDouble(), prefs.getTemperatureSetMax(sign).toDouble())
    }

    companion object {
        const val ROUTINE = "routine"
        const val KIND = "kind"
        const val EVENT = "event"
        const val TIME = "time"
        const val GENERATION = "generation"
        private const val TAG = "RoutineWorker"

        /** Past the runner's own total limit. */
        private const val AWAIT_MS = 75_000L
    }
}
