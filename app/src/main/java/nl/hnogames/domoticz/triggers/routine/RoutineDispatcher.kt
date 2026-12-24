package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.google.common.util.concurrent.ListenableFuture
import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.utils.UsefulBits

/**
 * What the firing points ask before they run a source's own action: it decides ([DispatchDecision]) and queues the
 * matching routines, one unique work per routine.
 */
object RoutineDispatcher {
    private const val TAG = "RoutineDispatcher"
    private const val WORK_PREFIX = "routine_"

    /** Held while the queued run of a routine is read and written: callers and workers are on different threads. */
    internal val queueLock = Any()

    class Dispatched internal constructor(
        private val context: Context,
        /** Whether the source's own action may run. */
        @get:JvmName("ownMayFire") val ownMayFire: Boolean,
        /** The routines that were asked to run. */
        val routineIds: List<String>,
        /** Whether a routine holds the source could not be told. */
        val unknown: Boolean,
        private val pending: List<ListenableFuture<*>>,
        /** The names of the starters that matched; only [start] gives them. */
        val names: List<String> = emptyList(),
    ) {
        /** Runs [end] once, when every matching routine is stored as queued; at once when there is none. */
        fun whenQueued(end: Runnable) {
            val countdown = Countdown(pending.size, end)
            for (future in pending) future.addListener({ countdown.done() }, ContextCompat.getMainExecutor(context))
        }
    }


    /** Never throws. [spoken] is the "on" or "off" said after a voice phrase, [SpeechAction.TOGGLE] for neither. */
    @JvmStatic
    @JvmOverloads
    fun dispatch(
        context: Context, kind: TriggerKind, sourceId: String?, event: TriggerEvent,
        time: Long = System.currentTimeMillis(),
        spoken: SpeechAction = SpeechAction.TOGGLE,
    ): Dispatched = dispatch(context, kind, sourceId, event, time, spoken, false)

    /** As [dispatch]; [announced] when the firing point has notified of this event itself. */
    @JvmStatic
    fun dispatchAnnounced(
        context: Context, kind: TriggerKind, sourceId: String?, event: TriggerEvent, announced: Boolean,
    ): Dispatched = dispatch(context, kind, sourceId, event, System.currentTimeMillis(), SpeechAction.TOGGLE, announced)

    private fun dispatch(
        context: Context, kind: TriggerKind, sourceId: String?, event: TriggerEvent, time: Long, spoken: SpeechAction,
        announced: Boolean,
    ): Dispatched {
        val app = context.applicationContext
        val decision = try {
            DispatchDecision.of(RoutineStore.of(app), kind, sourceId, event)
        } catch (e: Exception) {
            DispatchDecision.UNREADABLE
        }
        val starts = decision.routineIds.map { it to sourceId.orEmpty() }
        return queue(app, kind, event, time, spoken, announced, starts, decision.ownMayFire, decision.unknown)
    }

    /**
     * For routines that own their starters: matches [observed] itself and reads no claims, so there never is an own
     * action to run. Never throws.
     */
    internal fun start(
        context: Context, observed: Observed, event: TriggerEvent, time: Long = System.currentTimeMillis(),
        spoken: SpeechAction = SpeechAction.TOGGLE, announced: Boolean = false,
    ): Dispatched {
        val app = context.applicationContext
        val decision = try {
            val normalize = SpeechMatcher("", "", UsefulBits.getDisplayLocale(app))::normalize
            StartDecision.of(RoutineStore.of(app), observed, event, normalize)
        } catch (e: Exception) {
            StartDecision(emptyList(), true)
        }
        val starts = decision.hits.map { it.routineId to it.source }
        val names = decision.hits.map { it.name }
        return queue(app, observed.triggerKind, event, time, spoken, announced, starts, false, decision.unreadable, names)
    }

    /** [starts]: each routine with the source of the starter that matched. */
    private fun queue(
        app: Context, kind: TriggerKind, event: TriggerEvent, time: Long, spoken: SpeechAction, announced: Boolean,
        starts: List<Pair<String, String>>, ownMayFire: Boolean, unknown: Boolean, names: List<String> = emptyList(),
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
        return Dispatched(app, ownMayFire, ids, unknown, pending, names)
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
