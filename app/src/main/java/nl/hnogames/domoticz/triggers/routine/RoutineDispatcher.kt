package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.google.common.util.concurrent.ListenableFuture
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind

/**
 * What the firing points ask before they run a source's own action: it decides ([DispatchDecision]) and queues the
 * matching routines, one unique work per routine.
 */
object RoutineDispatcher {
    private const val TAG = "RoutineDispatcher"
    private const val WORK_PREFIX = "routine_"

    class Dispatched internal constructor(
        private val context: Context,
        /** Whether the source's own action may run. */
        @get:JvmName("ownMayFire") val ownMayFire: Boolean,
        private val pending: List<ListenableFuture<*>>,
    ) {
        /** Runs [end] once, when every matching routine is stored as queued; at once when there is none. */
        fun whenQueued(end: Runnable) {
            val countdown = Countdown(pending.size, end)
            for (future in pending) future.addListener({ countdown.done() }, ContextCompat.getMainExecutor(context))
        }
    }

    /**
     * Same direction as the run queued last: a repeat, the queued or running one stays. The opposite direction (leaving
     * while the arrive run is still going) is appended, so it runs after it and is not lost.
     */
    fun policy(last: RunDirection?, next: RunDirection): ExistingWorkPolicy =
        if (last == null || last == next) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.APPEND_OR_REPLACE

    /** Never throws. */
    @JvmStatic
    @JvmOverloads
    fun dispatch(
        context: Context, kind: TriggerKind, sourceId: String?, event: TriggerEvent,
        time: Long = System.currentTimeMillis(),
    ): Dispatched {
        val app = context.applicationContext
        val decision = try {
            DispatchDecision.of(RoutineStore.of(app), kind, sourceId, event)
        } catch (e: Exception) {
            DispatchDecision.UNREADABLE
        }
        val pending = ArrayList<ListenableFuture<*>>()
        try {
            if (decision.unknown && RoutineRunLog.of(app).takeUnknownNotice(time)) RoutineNotifications.unknown(app)
        } catch (e: Exception) {
            Log.w(TAG, "Could not tell the user: ${e.javaClass.simpleName}")
        }
        for (id in decision.routineIds) {
            try {
                pending.add(enqueue(app, RunRequest(id, kind, event, time, "")))
            } catch (e: Exception) {
                Log.w(TAG, "Could not queue a routine for $kind: ${e.javaClass.simpleName}")
            }
        }
        return Dispatched(app, decision.ownMayFire, pending)
    }

    private fun enqueue(app: Context, request: RunRequest): ListenableFuture<*> {
        val log = RoutineRunLog.of(app)
        val direction = RunDirection.of(request.event)
        val policy = policy(log.queued(request.routineId), direction)
        val work = OneTimeWorkRequestBuilder<RoutineWorker>()
            .setInputData(
                workDataOf(
                    RoutineWorker.ROUTINE to request.routineId,
                    RoutineWorker.KIND to request.kind.name,
                    RoutineWorker.EVENT to request.event.name,
                    RoutineWorker.TIME to request.eventTime,
                )
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        val result = WorkManager.getInstance(app).enqueueUniqueWork(WORK_PREFIX + request.routineId, policy, work).result
        log.queue(request.routineId, direction)
        return result
    }
}
