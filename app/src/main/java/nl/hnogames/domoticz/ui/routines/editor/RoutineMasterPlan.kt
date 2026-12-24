package nl.hnogames.domoticz.ui.routines.editor

import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.Routine

/**
 * Pure: what a save does with master switches that are off. [turnOn] starts no other routine; [ask] would make [others]
 * routines that are on start again, so the user decides.
 */
internal data class RoutineMasterPlan(val turnOn: List<StarterKind>, val ask: List<StarterKind>, val others: Int) {
    /** Every kind that is off, to be asked about together. */
    val off: List<StarterKind> get() = turnOn + ask

    companion object {
        /** What is off of the kinds that the routines [ids], now switched on, start by. */
        fun switchedOn(ids: Set<String>, routines: List<Routine>, masterOn: (StarterKind) -> Boolean): RoutineMasterPlan {
            val (switched, others) = routines.partition { it.id in ids }
            val kinds = switched.filter { it.enabled }.flatMap { r -> r.starters.filter { it.enabled }.map { it.kind } }
            return of(kinds.distinct().filterNot(masterOn), others)
        }

        /**
         * Asks about the masters that the routines [pending], which were switched on, still need. [show] says whether the
         * question is up. Returns what is left to ask about later.
         */
        fun ask(
            pending: Set<String>, routines: List<Routine>, masterOn: (StarterKind) -> Boolean,
            show: (RoutineMasterPlan) -> Boolean,
        ): Set<String> {
            if (pending.isEmpty()) return pending
            val plan = switchedOn(pending, routines, masterOn)
            return if (plan.off.isEmpty() || show(plan)) emptySet() else pending
        }

        fun of(off: List<StarterKind>, others: List<Routine>): RoutineMasterPlan {
            fun waiting(kind: StarterKind) =
                others.filter { r -> r.enabled && r.starters.any { it.enabled && it.kind == kind } }.map { it.id }
            val (ask, turnOn) = off.partition { waiting(it).isNotEmpty() }
            return RoutineMasterPlan(turnOn, ask, ask.flatMap { waiting(it) }.distinct().size)
        }
    }
}
