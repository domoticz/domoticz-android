package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.work.ForegroundInfo
import androidx.work.Worker
import androidx.work.WorkerParameters
import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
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
                val run = RoutineRuns.execution(applicationContext, main)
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
        val queued = synchronized(RoutineDispatcher.queueLock) { RoutineRunLog.of(applicationContext).queued(routine) }
        val generation = inputData.getLong(GENERATION, -1L)
        val time = QueuePlan.eventTime(inputData.getLong(TIME, 0L), generation, queued)
        // work queued before the source was carried has none
        val own = inputData.getString(SOURCE)?.let { StarterRef(kind, it, event) }
        // work queued before the word was carried has none
        val spoken = SpeechAction.values().firstOrNull { it.name == inputData.getString(SPOKEN) } ?: SpeechAction.TOGGLE
        return RunRequest(
            routine, kind, event, time, id.toString(), spoken = spoken,
            announced = inputData.getBoolean(ANNOUNCED, false),
            starters = if (own == null) emptyList() else QueuePlan.starters(own, generation, queued),
        )
    }

    companion object {
        const val ROUTINE = "routine"
        const val KIND = "kind"
        const val EVENT = "event"
        const val TIME = "time"
        const val GENERATION = "generation"
        const val SPOKEN = "spoken"
        const val ANNOUNCED = "announced"
        const val SOURCE = "source"
        private const val TAG = "RoutineWorker"

        /** Past the runner's own total limit. */
        private const val AWAIT_MS = 75_000L
    }
}
