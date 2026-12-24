package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject

/** A note of a routine as the screens tell it; [other] is the name of the routine the code points at. */
data class RoutineReason(val code: String, val other: String? = null) {
    companion object {
        fun of(routine: Routine, all: List<Routine>): RoutineReason? {
            val code = routine.note ?: return null
            val id = code.substringAfter(':', "")
            return RoutineReason(code.substringBefore(':'), all.firstOrNull { it.id == id }?.name)
        }
    }
}

object RoutineNotes {
    /** A starter that was converted without anything to start on. */
    fun isLost(source: String, data: JsonObject?): Boolean =
        source.startsWith("legacy:") || data?.get("missing")?.let { it.isJsonPrimitive && it.asBoolean } == true

    /**
     * The note to save with [routine], which was [before]: null once its cause is solved. A code this version does not
     * know stays. [others] are the other stored routines.
     */
    fun after(routine: Routine, before: Routine?, others: List<Routine>): String? {
        val note = routine.note ?: return null
        val on = routine.triggers.filter { it.enabled }
        if (on.isEmpty() || on.any { isLost(it.source, it.data) }) return note
        fun starters(r: Routine?) = r?.triggers.orEmpty().map { listOf(it.kind, it.source, it.enabled, it.data) }.toSet()
        val changed = before != null && starters(before) != starters(routine)
        val solved = when (note.substringBefore(':')) {
            // the user only has to look at these: turning the routine on says so too
            RoutineMigration.NOTE_BEACON_OFF, RoutineMigration.NOTE_DAMAGED_LIST, RoutineMigration.NOTE_UNKNOWN ->
                changed || routine.enabled
            RoutineMigration.NOTE_NO_ID -> changed
            RoutineMigration.NOTE_DUPLICATE, RoutineMigration.NOTE_REPLACED, RoutineMigration.NOTE_REPLACED_BY,
            RoutineMigration.NOTE_STARTER_IN_USE -> changed && on.none { mine ->
                others.any { other -> other.triggers.any { it.kind == mine.kind && it.source == mine.source } }
            }
            else -> false
        }
        return if (solved) null else note
    }
}
