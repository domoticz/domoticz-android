package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineCommand

/** What keeps a draft from being saved. [key] is the row it is about. */
data class RoutineIssue(val problem: Problem, val key: Int? = null) {
    enum class Problem {
        NO_SOURCE,
        NO_EVENT,
        DUPLICATE_SOURCE,
        NO_ACTION,
        TOO_MANY_ACTIONS,
        NO_SERVER,
        EMPTY_WINDOW,
        NO_WEEKDAY,
        BAD_LEVEL,
        BAD_SETPOINT,
        NO_SELECTOR_LEVEL,

        /** A command the editor cannot edit, that is not as it was stored. */
        READ_ONLY_COMMAND,
    }
}

object RoutineValidation {
    /** [setpointRange] is what the device of a row takes, null when that is not known. */
    fun check(d: RoutineDraft, setpointRange: (ActionRow) -> ClosedRange<Double>? = { null }): List<RoutineIssue> {
        val issues = ArrayList<RoutineIssue>()
        fun add(problem: RoutineIssue.Problem, key: Int? = null) = issues.add(RoutineIssue(problem, key))

        if (d.serverId.isNullOrEmpty() && d.serverName.isNullOrEmpty()) add(RoutineIssue.Problem.NO_SERVER)
        if (d.sources.isEmpty()) add(RoutineIssue.Problem.NO_SOURCE)
        val seen = HashSet<Any>()
        for (row in d.sources) {
            if (row.events.isEmpty()) add(RoutineIssue.Problem.NO_EVENT, row.key)
            // not any(): every event has to be noted
            val repeated = row.events.count { !seen.add(Triple(row.kind, row.source, it.event)) }
            if (repeated > 0) add(RoutineIssue.Problem.DUPLICATE_SOURCE, row.key)
        }
        for (row in d.checks) when (val c = row.check) {
            is RoutineCheck.TimeWindow -> if (c.startMinute == c.endMinute) add(RoutineIssue.Problem.EMPTY_WINDOW, row.key)
            is RoutineCheck.Weekdays -> if (c.days.isEmpty()) add(RoutineIssue.Problem.NO_WEEKDAY, row.key)
            is RoutineCheck.Night, is RoutineCheck.SensorRange -> Unit
        }
        if (d.actions.isEmpty()) add(RoutineIssue.Problem.NO_ACTION)
        if (d.actions.size > Routine.MAX_ACTIONS) add(RoutineIssue.Problem.TOO_MANY_ACTIONS)
        val stored = d.baselineRoutine()?.actions.orEmpty()
        for (row in d.actions) {
            val a = row.action
            val value = a.value?.takeIf { !it.isNaN() && !it.isInfinite() }
            when (a.command) {
                RoutineCommand.LEVEL ->
                    if (value == null || value % 1.0 != 0.0 || value !in 0.0..100.0) add(RoutineIssue.Problem.BAD_LEVEL, row.key)
                RoutineCommand.SETPOINT -> {
                    val range = setpointRange(row)
                    if (value == null || (range != null && value !in range)) add(RoutineIssue.Problem.BAD_SETPOINT, row.key)
                }
                RoutineCommand.SELECTOR_LEVEL ->
                    if (value == null || a.levelName.isNullOrBlank()) add(RoutineIssue.Problem.NO_SELECTOR_LEVEL, row.key)
                RoutineCommand.COLOR -> if (a !in stored) add(RoutineIssue.Problem.READ_ONLY_COMMAND, row.key)
                RoutineCommand.ON, RoutineCommand.OFF, RoutineCommand.TOGGLE, RoutineCommand.FOLLOW_TRIGGER -> Unit
            }
        }
        return issues
    }
}
