package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.routine.RoutineSource

/** The sources a save takes and gives up, against the stored routine. */
data class RoutineClaimDiff(val added: List<RoutineSource>, val removed: List<RoutineSource>) {
    companion object {
        fun of(d: RoutineDraft): RoutineClaimDiff {
            val before = d.baselineRoutine()?.triggers?.map { RoutineSource(it.kind.name, it.source) }.orEmpty().distinct()
            // a row without an event is not saved, so it holds nothing
            val after = d.sources.filter { it.events.isNotEmpty() }.map { it.routineSource }.distinct()
            return RoutineClaimDiff(after - before.toSet(), before - after.toSet())
        }
    }
}
