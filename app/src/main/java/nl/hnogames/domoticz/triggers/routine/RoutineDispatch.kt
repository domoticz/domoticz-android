package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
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
            val ids = (store.list() as? RoutineList.Ok)?.entries.orEmpty()
                .filterIsInstance<RoutineEntry.Ready>()
                .map { it.routine }
                .filter { routine ->
                    routine.enabled && routine.triggers.any { it.kind == kind && it.source == source && it.event == event }
                }
                .map { it.id }
            DispatchDecision(claim == ClaimState.FREE, ids, claim == ClaimState.UNKNOWN)
        } catch (e: Exception) {
            UNREADABLE
        }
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
