package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import androidx.work.ExistingWorkPolicy
import java.util.concurrent.atomic.AtomicInteger

/** What a fired source may do. */
data class DispatchDecision(
    /** The source's own stored action may run; false when a routine took it over or that cannot be told. */
    val ownMayFire: Boolean,
    /** The enabled routines that start on this source and event. */
    val routineIds: List<String>,
    /** The claims cannot be told: the user has to know, as nothing of the source's own runs. */
    val unknown: Boolean,
) {
    companion object {
        /** Fails closed: nothing runs and the user is told. */
        val UNREADABLE = DispatchDecision(ownMayFire = false, routineIds = emptyList(), unknown = true)

        /** Never throws: a store that cannot be read gives [UNREADABLE]. A source without an id is asked as "". */
        fun of(store: RoutineStore, kind: TriggerKind, sourceId: String?, event: TriggerEvent): DispatchDecision = try {
            val source = sourceId.orEmpty()
            val claim = store.isClaimed(kind, source)
            val routines = (store.list() as? RoutineList.Ok)?.entries.orEmpty()
                .filterIsInstance<RoutineEntry.Ready>()
                .map { it.routine }
            val ids = StartIndex.routinesFor(routines, kind, source, event)
            DispatchDecision(claim == ClaimState.FREE, ids, claim == ClaimState.UNKNOWN)
        } catch (e: Exception) {
            UNREADABLE
        }
    }
}

/** The routines an event starts when routines are all there is: claims say nothing and no old action runs. */
internal data class StartDecision(
    val hits: List<StarterHit>,
    /** Something stored cannot be read, so a routine may be missing from [hits]. */
    val unreadable: Boolean,
) {
    companion object {
        /** Never throws. */
        fun of(
            store: RoutineStore, observed: Observed, event: TriggerEvent, normalize: (String?) -> String,
        ): StartDecision = try {
            val list = store.list()
            val entries = (list as? RoutineList.Ok)?.entries.orEmpty()
            val routines = entries.filterIsInstance<RoutineEntry.Ready>().map { it.routine }
            val readable = list == RoutineList.Missing ||
                (list is RoutineList.Ok && !list.newer && routines.size == entries.size)
            StartDecision(StarterMatch.hits(routines, observed, event, normalize), !readable)
        } catch (e: Exception) {
            StartDecision(emptyList(), true)
        }
    }
}

/** What one event came from. */
data class StarterRef(val kind: TriggerKind, val source: String, val event: TriggerEvent) {
    override fun toString() = "StarterRef($kind, $event)"
}

/** The run of one routine queued last; [generation] goes up each time the direction turns. */
data class QueuedRun(
    val direction: RunDirection,
    val generation: Long,
    val eventTime: Long,
    /** The "on" or "off" said with a voice phrase. */
    val spoken: SpeechAction = SpeechAction.TOGGLE,
    /** Where the newest event came from. */
    val latest: StarterRef? = null,
)

/**
 * How a run is queued behind the one queued before it. Same direction: KEEP, so a run that has started is never
 * cancelled, and the event time of the newest event is handed to the run still waiting, which would otherwise be skipped
 * as too old. Opposite direction (leaving while the arrive run is still there), or another spoken word ("off" while the
 * "on" run is still there): appended, so it is not lost.
 */
data class QueuePlan(val policy: ExistingWorkPolicy, val queued: QueuedRun) {
    companion object {
        fun next(
            last: QueuedRun?, direction: RunDirection, eventTime: Long, spoken: SpeechAction = SpeechAction.TOGGLE,
            latest: StarterRef? = null,
        ): QueuePlan = when {
            last == null -> QueuePlan(ExistingWorkPolicy.KEEP, QueuedRun(direction, 0, eventTime, spoken, latest))
            last.direction == direction && last.spoken == spoken ->
                QueuePlan(ExistingWorkPolicy.KEEP, last.copy(eventTime = eventTime, latest = latest))
            else -> QueuePlan(
                ExistingWorkPolicy.APPEND_OR_REPLACE, QueuedRun(direction, last.generation + 1, eventTime, spoken, latest),
            )
        }

        /**
         * The starters a run that starts now stands for: that of its [own] event, and that of the latest event of its own
         * [generation], which was handed to it.
         */
        fun starters(own: StarterRef?, generation: Long, queued: QueuedRun?): List<StarterRef> =
            listOfNotNull(own, queued?.takeIf { it.generation == generation }?.latest).distinct()

        /** The event time a run that starts now goes by: that of the latest event of its own [generation]. */
        fun eventTime(own: Long, generation: Long, queued: QueuedRun?): Long =
            if (queued != null && queued.generation == generation) queued.eventTime else own
    }
}

/**
 * Stores [queued] before [enqueue], so a process killed between the two cannot lose the event. Taken back when [enqueue]
 * throws, as nothing was queued then.
 */
fun <T> queueThen(log: RoutineRunLog, routineId: String, queued: QueuedRun, enqueue: () -> T): T {
    val before = log.queued(routineId)
    log.queue(routineId, queued)
    try {
        return enqueue()
    } catch (e: Exception) {
        if (before != null) log.queue(routineId, before) else log.unqueue(routineId)
        throw e
    }
}

/** [enqueue]s every routine; one that fails is reported to [failed], as the claimed action of its source does not run. */
fun <T> queueAll(routineIds: List<String>, enqueue: (String) -> T, failed: (String, Exception) -> Unit): List<T> =
    routineIds.mapNotNull { id ->
        try {
            enqueue(id)
        } catch (e: Exception) {
            failed(id, e)
            null
        }
    }

/** Runs [end] once, after [done] was called [parts] times; at once for no parts. */
class Countdown(parts: Int, private val end: Runnable) {
    private val left = AtomicInteger(parts)

    init {
        if (parts <= 0) end.run()
    }

    fun done() {
        if (left.decrementAndGet() == 0) end.run()
    }
}
