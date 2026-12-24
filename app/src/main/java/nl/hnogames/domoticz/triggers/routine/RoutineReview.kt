package nl.hnogames.domoticz.triggers.routine

/** Which routines wait for the user to look at them before they are switched on. */
internal object RoutineReview {
    fun awaits(routine: Routine): Boolean = routine.actions.any { it.unconfirmed } || !routine.enabled &&
        routine.note?.substringBefore(':').let {
            it == RoutineMigration.NOTE_IMPORTED || it == RoutineMigration.NOTE_STARTER_IN_USE
        }
}
