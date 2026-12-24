package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject

/** A note of a routine as the screens tell it; [other] is the name of the routine the code points at. */
data class RoutineReason(val code: String, val other: String? = null) {
    companion object {
        fun of(routine: Routine, all: List<Routine>): RoutineReason? {
            val code = routine.note ?: return null
            // a routine that is on was looked at, so it is not told as left off
            if (routine.enabled && RoutineNotes.lookOnly(code)) return null
            val id = code.substringAfter(':', "")
            return RoutineReason(code.substringBefore(':'), all.firstOrNull { it.id == id }?.name)
        }
    }
}

object RoutineNotes {
    /** A starter that was converted without anything to start on. */
    fun isLost(source: String, data: JsonObject?): Boolean =
        source.startsWith("legacy:") || data?.get("missing")?.let { it.isJsonPrimitive && it.asBoolean } == true

    /** A note that only asks the user to look at the routine: turning it on answers it. */
    fun lookOnly(note: String?): Boolean = when (note?.substringBefore(':')) {
        RoutineMigration.NOTE_BEACON_OFF, RoutineMigration.NOTE_DAMAGED_LIST, RoutineMigration.NOTE_UNKNOWN,
        RoutineMigration.NOTE_IMPORTED, RoutineMigration.NOTE_WAS_OFF, RoutineMigration.NOTE_OFF_UNKNOWN -> true
        else -> false
    }

    /**
     * The note to save with [routine], which was [before]: null once its cause is solved. A code this version does not
     * know stays. [others] are the other stored routines, [blocked] the stored ones that cannot be read.
     */
    fun after(
        routine: Routine, before: Routine?, others: List<Routine>, blocked: List<RoutineEntry.Blocked> = emptyList(),
    ): String? {
        val note = routine.note ?: return null
        val on = routine.triggers.filter { it.enabled }
        if (on.isEmpty() || on.any { isLost(it.source, it.data) }) return note
        fun starters(r: Routine?) = r?.triggers.orEmpty().map { listOf(it.kind, it.source, it.enabled, it.data) }.toSet()
        val changed = before != null && starters(before) != starters(routine)
        // one that cannot be read in full may use any starter
        fun held(mine: RoutineTrigger) =
            others.any { other -> other.triggers.any { it.kind == mine.kind && it.source == mine.source } } ||
                blocked.any { !it.sourcesComplete || RoutineSource(mine.kind.name, mine.source) in it.sources }
        val named = note.substringAfter(':', "")
        val otherGone = named.isNotEmpty() && others.none { it.id == named } && blocked.none { it.id == named }
        val solved = when (note.substringBefore(':')) {
            // the user only has to look at these: turning the routine on says so too
            RoutineMigration.NOTE_BEACON_OFF, RoutineMigration.NOTE_DAMAGED_LIST -> changed || routine.enabled
            // whether another routine took it over is not answered by a change of starters
            RoutineMigration.NOTE_UNKNOWN, RoutineMigration.NOTE_WAS_OFF, RoutineMigration.NOTE_OFF_UNKNOWN -> routine.enabled
            RoutineMigration.NOTE_IMPORTED -> routine.actions.none { it.unconfirmed }
            RoutineMigration.NOTE_NO_ID -> changed
            RoutineMigration.NOTE_DUPLICATE, RoutineMigration.NOTE_REPLACED, RoutineMigration.NOTE_REPLACED_BY,
            RoutineMigration.NOTE_STARTER_IN_USE, RoutineMigration.NOTE_OFF_IN_USE ->
                (changed || otherGone) && on.none(::held)
            else -> false
        }
        return if (solved) null else note
    }
}
