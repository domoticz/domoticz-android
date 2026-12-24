package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures
import nl.hnogames.domoticz.ui.triggers.routine.RoutineIssue.Problem
import org.junit.Assert.assertEquals
import org.junit.Test
import nl.hnogames.domoticz.ui.device.color.ColorLightMode

class RoutineValidationTest {
    private val valid = RoutineDraft.of(RoutineFixtures.routine())

    private fun problems(d: RoutineDraft, range: ClosedRange<Double>? = null) =
        RoutineValidation.check(d, { range }).map { it.problem }

    private fun with(command: RoutineCommand, value: Double? = null, levelName: String? = null) = valid.copy(
        actions = listOf(ActionRow(2, RoutineAction(99, "Lamp", false, command, value, levelName = levelName))),
    )

    @Test
    fun theDraftAsAWhole() {
        assertEquals(emptyList<Problem>(), problems(valid))
        assertEquals(listOf(Problem.NO_SERVER, Problem.NO_SOURCE, Problem.NO_ACTION), problems(RoutineDraft.new(null, null)))
        val source = valid.sources[0]
        assertEquals(listOf(Problem.NO_EVENT), problems(valid.copy(sources = listOf(source.copy(events = emptyList())))))
        assertEquals(listOf(Problem.DUPLICATE_SOURCE), problems(valid.copy(sources = listOf(source, source.copy(key = 9)))))
        val twice = source.copy(kind = TriggerKind.NFC, events = source.events + source.events)
        assertEquals(listOf(Problem.DUPLICATE_SOURCE), problems(valid.copy(sources = listOf(twice))))
        val many = valid.copy(actions = List(31) { valid.actions[0] })
        assertEquals(listOf(Problem.TOO_MANY_ACTIONS), problems(many))
    }

    @Test
    fun checksAndValues() {
        fun check(c: RoutineCheck) = problems(valid.copy(checks = listOf(CheckRow(9, c))))
        assertEquals(listOf(Problem.EMPTY_WINDOW), check(RoutineCheck.TimeWindow(5, 5)))
        assertEquals(emptyList<Problem>(), check(RoutineCheck.TimeWindow(1320, 360)))
        assertEquals(listOf(Problem.NO_WEEKDAY), check(RoutineCheck.Weekdays(emptySet())))

        for (bad in listOf(null, -1.0, 101.0, 30.5, Double.NaN)) {
            assertEquals(listOf(Problem.BAD_LEVEL), problems(with(RoutineCommand.LEVEL, bad)))
        }
        for (good in listOf(0.0, 100.0)) assertEquals(emptyList<Problem>(), problems(with(RoutineCommand.LEVEL, good)))

        for (bad in listOf(null, Double.POSITIVE_INFINITY)) {
            assertEquals(listOf(Problem.BAD_SETPOINT), problems(with(RoutineCommand.SETPOINT, bad)))
        }
        assertEquals(emptyList<Problem>(), problems(with(RoutineCommand.SETPOINT, 99.0)))
        assertEquals(listOf(Problem.BAD_SETPOINT), problems(with(RoutineCommand.SETPOINT, 99.0), 5.0..30.0))

        assertEquals(listOf(Problem.NO_SELECTOR_LEVEL), problems(with(RoutineCommand.SELECTOR_LEVEL, 10.0)))
        assertEquals(emptyList<Problem>(), problems(with(RoutineCommand.SELECTOR_LEVEL, 10.0, "Low")))
    }

    @Test
    fun checksThatCanNeverBeJudged() {
        fun check(c: RoutineCheck) = problems(valid.copy(checks = listOf(CheckRow(9, c))))
        fun sensor(min: Double?, max: Double?) = check(RoutineCheck.SensorRange(3, "Hall", "Temp", min, max))
        for ((min, max) in listOf(null to null, 5.0 to 4.0, Double.NaN to null, null to Double.POSITIVE_INFINITY)) {
            assertEquals(listOf(Problem.BAD_SENSOR_RANGE), sensor(min, max))
        }
        for ((min, max) in listOf(5.0 to 5.0, null to 4.0, 5.0 to null)) assertEquals(emptyList<Problem>(), sensor(min, max))
        assertEquals(listOf(Problem.BAD_NIGHT_OFFSET), check(RoutineCheck.Night(1441, 0)))
        assertEquals(listOf(Problem.BAD_NIGHT_OFFSET), check(RoutineCheck.Night(0, -1441)))
        assertEquals(emptyList<Problem>(), check(RoutineCheck.Night(1440, 1440)))
        assertEquals(emptyList<Problem>(), check(RoutineCheck.Night(-700, 700)))
        // at run time the offsets would fill the whole day, whatever the sun does
        assertEquals(listOf(Problem.NIGHT_NEVER), check(RoutineCheck.Night(-720, 720)))
    }

    @Test
    fun aCommandTheTargetDoesNotTake_isAnError() {
        fun offered(command: RoutineCommand) =
            RoutineValidation.check(with(command), offered = { listOf(RoutineCommand.SELECTOR_LEVEL) }).map { it.problem }
        assertEquals(listOf(Problem.COMMAND_NOT_OFFERED), offered(RoutineCommand.ON))
        assertEquals(emptyList<Problem>(), offered(RoutineCommand.FOLLOW_TRIGGER))
        // what the target takes is not known
        assertEquals(emptyList<Problem>(), problems(with(RoutineCommand.ON)))
    }

    @Test
    fun aColourAction_needsAColourTheLampTakes() {
        val routine = RoutineFixtures.routine()
        fun problems(color: String?, value: Double?, mode: ColorLightMode?): List<Problem> {
            val action = routine.actions[0].copy(command = RoutineCommand.COLOR, color = color, value = value)
            val opened = RoutineDraft.of(routine)
            val draft = opened.copy(actions = listOf(ActionRow(9, action)))
            return RoutineValidation.check(draft, colourMode = { mode }).map { it.problem }
        }
        assertEquals(emptyList<Problem>(), problems("rgb:FF0000", 80.0, ColorLightMode.RGB))
        assertEquals(emptyList<Problem>(), problems("kelvin:50", 1.0, ColorLightMode.RGBWW))
        // the lamp was not read
        assertEquals(emptyList<Problem>(), problems("kelvin:50", 100.0, null))
        for (bad in listOf(
            problems("{}", 80.0, null), problems(null, 80.0, null), problems("rgb:FF0000", null, null),
            problems("rgb:FF0000", 0.0, null), problems("rgb:FF0000", 80.0, ColorLightMode.WW),
            problems("kelvin:50", 80.0, ColorLightMode.RGB),
        )) assertEquals(listOf(Problem.BAD_COLOR), bad)
    }

    @Test
    fun aStoredActionThatWasNotTouched_doesNotBlockSaving() {
        val routine = RoutineFixtures.routine()
        val unreadable = routine.actions[0].copy(command = RoutineCommand.COLOR, color = "hsv:1", value = 80.0)
        val opened = RoutineDraft.of(routine.copy(actions = listOf(unreadable)))
        fun problems(action: RoutineAction) = RoutineValidation.check(
            opened.copy(name = "Other", actions = listOf(opened.actions[0].copy(action = action))),
            offered = { listOf(RoutineCommand.ON) },
        ).map { it.problem }

        assertEquals(emptyList<Problem>(), problems(unreadable))
        // the same device under a new name is the same action
        assertEquals(emptyList<Problem>(), problems(unreadable.copy(name = "Renamed")))
        assertEquals(listOf(Problem.BAD_COLOR, Problem.COMMAND_NOT_OFFERED), problems(unreadable.copy(value = 50.0)))
    }
}
