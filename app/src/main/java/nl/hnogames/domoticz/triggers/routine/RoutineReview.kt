package nl.hnogames.domoticz.triggers.routine

/** Which routines wait for the user to look at them before they are switched on. */
internal object RoutineReview {
    fun awaits(routine: Routine): Boolean {
        val code = routine.note?.substringBefore(':')
        // another routine does what these do: they are not offered, and stay switched off in the hub
        if (!routine.enabled && code in NOT_OFFERED) return false
        return routine.actions.any { it.unconfirmed } || !routine.enabled && code in OFFERED
    }

    val NOT_OFFERED = setOf(
        RoutineMigration.NOTE_DUPLICATE, RoutineMigration.NOTE_REPLACED, RoutineMigration.NOTE_REPLACED_BY,
    )
    private val OFFERED = setOf(
        RoutineMigration.NOTE_IMPORTED, RoutineMigration.NOTE_WAS_OFF, RoutineMigration.NOTE_STARTER_IN_USE,
        RoutineMigration.NOTE_UNKNOWN, RoutineMigration.NOTE_OFF_IN_USE, RoutineMigration.NOTE_OFF_UNKNOWN,
    )
}
