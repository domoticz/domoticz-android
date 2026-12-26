package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.billing.EntitlementRepository
import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.google.common.util.concurrent.ListenableFuture
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.utils.UsefulBits

/**
 * What the firing points ask: it matches what the phone saw ([StartDecision]) and queues the matching routines, one
 * unique work per routine.
 */
object RoutineDispatcher {
    private const val TAG = "RoutineDispatcher"
    private const val WORK_PREFIX = "routine_"

    /** Held while the queued run of a routine is read and written: callers and workers are on different threads. */
    internal val queueLock = Any()

    class Dispatched internal constructor(
        private val context: Context,
        /** The routines that were asked to run. */
        val routineIds: List<String>,
        /** Whether not all routines could be read. */
        val unknown: Boolean,
        private val pending: List<ListenableFuture<*>>,
        /** The names of the starters that matched. */
        val names: List<String> = emptyList(),
    ) {
        /** Runs [end] once, when every matching routine is stored as queued; at once when there is none. */
        fun whenQueued(end: Runnable) {
            val countdown = Countdown(pending.size, end)
            for (future in pending) future.addListener({ countdown.done() }, ContextCompat.getMainExecutor(context))
        }
    }

    /**
     * Matches [observed] and queues the routines it starts. Never throws. [spoken] is the "on" or "off" said after a
     * voice phrase, [SpeechAction.TOGGLE] for neither; [announced] when the firing point has notified of this event.
     */
    internal fun start(
        context: Context, observed: Observed, event: StarterEvent, time: Long = System.currentTimeMillis(),
        spoken: SpeechAction = SpeechAction.TOGGLE, announced: Boolean = false, skip: Set<String> = emptySet(),
    ): Dispatched {
        val app = context.applicationContext
        AppController.refreshEntitlementIfOld()
        if (EntitlementRepository.isPaused()) return Dispatched(app, emptyList(), false, emptyList())
        val decision = try {
            val normalize = SpeechMatcher("", "", UsefulBits.getDisplayLocale(app))::normalize
            StartDecision.of(RoutineStore.of(app), observed, event, normalize).without(skip)
        } catch (e: Exception) {
            StartDecision(emptyList(), true)
        }
        val starts = decision.hits.map { it.routineId to it.source }
        val names = decision.hits.map { it.name }
        return queue(app, observed.starterKind, event, time, spoken, announced, starts, decision.unreadable, names)
    }

    /** [starts]: each routine with the source of the starter that matched. */
    private fun queue(
        app: Context, kind: StarterKind, event: StarterEvent, time: Long, spoken: SpeechAction, announced: Boolean,
        starts: List<Pair<String, String>>, unknown: Boolean, names: List<String> = emptyList(),
    ): Dispatched {
        try {
            if (unknown) RoutineRunLog.of(app).takeUnknownNotice(time) { RoutineNotifications.unknown(app) }
        } catch (e: Exception) {
            Log.w(TAG, "Could not tell the user: ${e.javaClass.simpleName}")
        }
        val failed = { id: String, e: Exception ->
            Log.w(TAG, "Could not queue a routine for $kind: ${e.javaClass.simpleName}")
            notStarted(app, id)
        }
        val sources = starts.toMap()
        val ids = starts.map { it.first }
        val pending = queueAll(ids, { id ->
            val result = enqueue(app, RunRequest(
                id, kind, event, time, "", spoken = spoken, announced = announced,
                starters = listOf(StarterRef(kind, sources.getValue(id), event)),
            ))
            result.addListener({
                try {
                    result.get()
                } catch (e: Exception) {
                    failed(id, e)
                }
            }, ContextCompat.getMainExecutor(app))
            result
        }, failed)
        return Dispatched(app, ids, unknown, pending, names)
    }

    private fun notStarted(app: Context, routineId: String) {
        try {
            val routine = (RoutineStore.of(app).list() as? RoutineList.Ok)?.entries.orEmpty()
                .filterIsInstance<RoutineEntry.Ready>()
                .firstOrNull { it.routine.id == routineId }?.routine ?: return
            RoutineNotifications.show(app, RoutineNotice.NotStarted(routine))
        } catch (e: Exception) {
            Log.w(TAG, "Could not tell the user: ${e.javaClass.simpleName}")
        }
    }

    private fun enqueue(app: Context, request: RunRequest): ListenableFuture<*> = synchronized(queueLock) {
        val log = RoutineRunLog.of(app)
        val starter = request.starters.firstOrNull()
        val plan = QueuePlan.next(
            log.queued(request.routineId), RunDirection.of(request.event), request.eventTime, request.spoken, starter,
        )
        val work = OneTimeWorkRequestBuilder<RoutineWorker>()
            .setInputData(
                workDataOf(
                    RoutineWorker.ROUTINE to request.routineId,
                    RoutineWorker.KIND to request.kind.name,
                    RoutineWorker.EVENT to request.event.name,
                    RoutineWorker.TIME to request.eventTime,
                    RoutineWorker.GENERATION to plan.queued.generation,
                    RoutineWorker.SPOKEN to request.spoken.name,
                    RoutineWorker.ANNOUNCED to request.announced,
                    RoutineWorker.SOURCE to starter?.source,
                )
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        queueThen(log, request.routineId, plan.queued) {
            WorkManager.getInstance(app).enqueueUniqueWork(WORK_PREFIX + request.routineId, plan.policy, work).result
        }
    }
}
