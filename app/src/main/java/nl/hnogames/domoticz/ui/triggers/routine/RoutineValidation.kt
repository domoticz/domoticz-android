package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineColor
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.ui.device.color.ColorLightMode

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

        /** No colour or brightness that can be read, or a colour the lamp does not take. */
        BAD_COLOR,

        /** No minimum and no maximum, or ones no value can be between. */
        BAD_SENSOR_RANGE,
        BAD_NIGHT_OFFSET,

        /** The offsets leave no night, or make it a whole day, whatever the sun does. */
        NIGHT_NEVER,

        /** The target does not take the command of the action. */
        COMMAND_NOT_OFFERED,

        /** The target is a lock, protected or a guarded scene: nothing would ever be sent to it. */
        REFUSED_TARGET,

        /** The target may be a lock or protected, and was not confirmed for what now reaches it. */
        NEEDS_CONFIRMATION,

        /** A lock or alarm panel that only a voice phrase starts: it would never run. */
        VOICE_ONLY_LOCK,
    }
}

object RoutineValidation {
    private const val DAY_MINUTES = 24 * 60

    /** Nights in the temperate zone last about 7 to 17 hours, so a change of this much can leave none, or a whole day. */
    private const val LONG_OFFSET_MINUTES = 7 * 60

    /** Whether the offsets change the length of the night so much that in some season nothing can match. */
    fun longOffsets(c: RoutineCheck.Night) =
        kotlin.math.abs(c.sunriseOffsetMin - c.sunsetOffsetMin) >= LONG_OFFSET_MINUTES

    /**
     * [setpointRange] and [offered] are what the device of a row takes, null when that is not known. [refused] is true
     * for a row whose target is known to be refused, [unconfirmed] for one that the user has to confirm first.
     * [colourMode] is what a colour light takes, null when not known.
     */
    fun check(
        d: RoutineDraft, setpointRange: (ActionRow) -> ClosedRange<Double>? = { null },
        offered: (ActionRow) -> List<RoutineCommand>? = { null }, refused: (ActionRow) -> Boolean = { false },
        colourMode: (ActionRow) -> ColorLightMode? = { null }, unconfirmed: (ActionRow) -> Boolean = { false },
        voiceOnly: (ActionRow) -> Boolean = { false },
    ): List<RoutineIssue> {
        val issues = ArrayList<RoutineIssue>()
        fun add(problem: RoutineIssue.Problem, key: Int? = null) = issues.add(RoutineIssue(problem, key))

        if (!d.activeServer && d.serverId.isNullOrEmpty() && d.serverName.isNullOrEmpty()) add(RoutineIssue.Problem.NO_SERVER)
        if (d.sources.isEmpty()) add(RoutineIssue.Problem.NO_SOURCE)
        val seen = HashSet<Any>()
        for (row in d.sources) {
            if (row.events.isEmpty()) add(RoutineIssue.Problem.NO_EVENT, row.key)
            // not any(): every event has to be noted
            val repeated = row.events.count { !seen.add(listOf(row.kind, row.source, it.event, row.name, row.data)) }
            if (repeated > 0) add(RoutineIssue.Problem.DUPLICATE_SOURCE, row.key)
        }
        for (row in d.checks) when (val c = row.check) {
            is RoutineCheck.TimeWindow -> if (c.startMinute == c.endMinute) add(RoutineIssue.Problem.EMPTY_WINDOW, row.key)
            is RoutineCheck.Weekdays -> if (c.days.isEmpty()) add(RoutineIssue.Problem.NO_WEEKDAY, row.key)
            is RoutineCheck.Night ->
                if (c.sunsetOffsetMin !in -DAY_MINUTES..DAY_MINUTES || c.sunriseOffsetMin !in -DAY_MINUTES..DAY_MINUTES) {
                    add(RoutineIssue.Problem.BAD_NIGHT_OFFSET, row.key)
                } else if (kotlin.math.abs(c.sunriseOffsetMin - c.sunsetOffsetMin) >= DAY_MINUTES) {
                    add(RoutineIssue.Problem.NIGHT_NEVER, row.key)
                }
            is RoutineCheck.SensorRange -> {
                val bounds = listOfNotNull(c.min, c.max)
                if (bounds.isEmpty() || bounds.any { it.isNaN() || it.isInfinite() } ||
                    (c.min != null && c.max != null && c.min > c.max)
                ) add(RoutineIssue.Problem.BAD_SENSOR_RANGE, row.key)
            }
        }
        // a routine stored without actions, a converted trigger without a device, may stay so
        if (d.actions.isEmpty() && d.baselineRoutine()?.actions?.isEmpty() != true) add(RoutineIssue.Problem.NO_ACTION)
        if (d.actions.size > Routine.MAX_ACTIONS) add(RoutineIssue.Problem.TOO_MANY_ACTIONS)
        // a stored action that was not touched must not block saving something else; the run still refuses it
        val stored = d.baselineRoutine()?.actions.orEmpty().map { it.copy(name = "") }
        for (row in d.actions) {
            val a = row.action
            val unchanged = a.copy(name = "") in stored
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
                RoutineCommand.COLOR -> {
                    val colour = RoutineColor.decode(a.color)
                    val mode = colourMode(row)
                    if (!unchanged && (colour == null || RoutineColor.brightness(a.value) == null ||
                            (mode != null && !RoutineColor.supports(mode, colour)))
                    ) add(RoutineIssue.Problem.BAD_COLOR, row.key)
                }
                RoutineCommand.ON, RoutineCommand.OFF, RoutineCommand.TOGGLE, RoutineCommand.FOLLOW_TRIGGER -> Unit
            }
            // never offered, only kept
            if (!unchanged && a.command != RoutineCommand.FOLLOW_TRIGGER &&
                offered(row)?.contains(a.command) == false
            ) add(RoutineIssue.Problem.COMMAND_NOT_OFFERED, row.key)
            if (refused(row)) add(RoutineIssue.Problem.REFUSED_TARGET, row.key)
            if (unconfirmed(row)) add(RoutineIssue.Problem.NEEDS_CONFIRMATION, row.key)
            if (voiceOnly(row)) add(RoutineIssue.Problem.VOICE_ONLY_LOCK, row.key)
        }
        return issues
    }
}
