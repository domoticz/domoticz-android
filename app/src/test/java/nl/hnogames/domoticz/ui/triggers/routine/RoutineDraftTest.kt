package nl.hnogames.domoticz.ui.triggers.routine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures
import nl.hnogames.domoticz.triggers.routine.RoutineSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import nl.hnogames.domoticz.ui.device.color.ColorValue

class RoutineDraftTest {
    private fun extra(value: String) = JsonObject().apply { addProperty("later", value) }

    private fun RoutineDraft.edit(vararg edits: RoutineEdit) = edits.fold(this, RoutineEditReducer::reduce)

    private fun full(): RoutineDraft {
        val r = RoutineFixtures.routine("r1", "tag-a", "tag-b")
        return RoutineDraft.of(
            r.copy(
                triggers = r.triggers.map { it.copy(extra = extra("t")) },
                checks = listOf(
                    RoutineCheck.TimeWindow(60, 120, extra("c")), RoutineCheck.Weekdays(setOf(1, 7)),
                    RoutineCheck.Night(-10, 10), RoutineCheck.SensorRange(3, "Hall", "Temp", null, 20.5),
                ),
                actions = listOf(r.actions[0].copy(value = 21.5, command = RoutineCommand.SETPOINT, extra = extra("a"))),
                extra = extra("r"), serverExtra = extra("s"),
            )
        )
    }

    @Test
    fun draftsSurviveTheRoundTrip() {
        val empty = RoutineDraft.new(null, null, "n1")
        val incomplete = empty.edit(
            RoutineEdit.AddSource(TriggerKind.WIFI, "home"),
            RoutineEdit.SetEvents(1, emptySet()),
            RoutineEdit.AddCheck(RoutineCheck.Weekdays(emptySet())),
            RoutineEdit.AddCheck(RoutineCheck.TimeWindow(5, 5)),
            RoutineEdit.AddCheck(RoutineCheck.SensorRange(3, "Hall", "Temp", null, null, extra = extra("min"))),
            RoutineEdit.AddAction(5, "Lamp", false),
            RoutineEdit.SetCommand(5, RoutineCommand.LEVEL),
        )
        val removed = full().edit(RoutineEdit.RemoveSource(1))
        val drafts = listOf(
            empty, incomplete, full(), removed, full().edit(RoutineEdit.RemoveCheck(3)), full().edit(RoutineEdit.RemoveAction(7)),
        )
        for (draft in drafts) assertEquals(draft, RoutineDraftJson.read(RoutineDraftJson.write(draft)))
        assertNull(RoutineDraftJson.read("{}"))
        assertNull(RoutineDraftJson.read(null))
    }

    @Test
    fun commandsTheEditorDoesNotOffer_areSavedAsStored() {
        val r = RoutineFixtures.routine()
        val stored = r.copy(
            actions = listOf(
                r.actions[0].copy(command = RoutineCommand.FOLLOW_TRIGGER, levelName = "Low"),
                r.actions[0].copy(idx = 6, command = RoutineCommand.COLOR, value = 40.0, color = "{\"m\":3}"),
            )
        )
        val read = RoutineDraftJson.read(RoutineDraftJson.write(RoutineDraft.of(stored)))!!
        assertEquals(stored.actions, read.toRoutine().actions)
    }

    @Test
    fun dirty_isADifferenceFromTheBaseline() {
        val new = RoutineDraft.new("s1", "Home")
        assertFalse(new.isDirty)
        assertTrue(new.edit(RoutineEdit.Rename("x")).isDirty)
        val stored = full()
        assertFalse(stored.isDirty)
        assertTrue(stored.edit(RoutineEdit.Rename("x")).isDirty)
        assertFalse(stored.edit(RoutineEdit.Rename("x"), RoutineEdit.Rename(stored.name)).isDirty)
        assertFalse(stored.edit(RoutineEdit.RemoveSource(1), RoutineEdit.UndoRemove).isDirty)
    }

    @Test
    fun claimDiff_namesWhatASaveTakesAndGivesUp() {
        val draft = full().edit(RoutineEdit.RemoveSource(1), RoutineEdit.AddSource(TriggerKind.QR, "code"))
        assertEquals(
            RoutineClaimDiff(listOf(RoutineSource("QR", "code")), listOf(RoutineSource("NFC", "tag-a"))),
            RoutineClaimDiff.of(draft),
        )
        assertEquals(RoutineClaimDiff(emptyList(), emptyList()), RoutineClaimDiff.of(full()))
    }

    @Test
    fun anEmptyName_becomesTheNameOfTheFirstTrigger() {
        assertEquals("tag-a!", RoutineDefaults.name(full().copy(name = "  ")) { it.source + "!" })
        assertEquals("Evening", RoutineDefaults.name(full()) { null })
        assertEquals("", RoutineDefaults.name(RoutineDraft.new(null, null)) { "x" })
    }

    @Test
    fun texts_areBuiltFromTheInjectedStrings() {
        val texts = RoutineEditorTexts(
            RoutineEditorTexts.Strings(
                "%1\$s-%2\$s", "%s, next day", "%1\$s: %2\$s", "%s%%", "%s\u00b0", "on", "off", "toggle", "follow", "?",
            ),
            Locale.US, true, colorName = { if (it is ColorValue.Rgb) "Red" else "White" },
        )
        assertEquals("22:00-06:00, next day", texts.window(RoutineDefaults.window()))
        assertEquals("01:05-02:00", texts.window(RoutineCheck.TimeWindow(65, 120)))
        val lamp = RoutineFixtures.routine().actions[0].copy(name = "Lamp B")
        assertEquals("Lamp B: 30%", texts.action(lamp.copy(command = RoutineCommand.LEVEL, value = 30.0)))
        assertEquals("Lamp B: 21.5\u00b0", texts.action(lamp.copy(command = RoutineCommand.SETPOINT, value = 21.5)))
        assertEquals("Lamp B: ?", texts.action(lamp.copy(command = RoutineCommand.LEVEL)))
        assertEquals("Lamp B: on", texts.action(lamp))
        val red = lamp.copy(command = RoutineCommand.COLOR, color = "rgb:FF0000", value = 80.0)
        assertEquals("Lamp B: Red, 80%", texts.action(red))
        assertEquals("Lamp B: ?", texts.action(red.copy(color = "{}")))
        assertEquals("Lamp B: ?", texts.action(red.copy(value = null)))
    }

    @Test
    fun texts_showTimesAsTheSystemSettingSays() {
        val strings = RoutineEditorTexts.Strings("%1\$s-%2\$s", "%s", "", "", "", "", "", "", "", "")
        val half = RoutineCheck.TimeWindow(0, 13 * 60 + 5)
        assertEquals("00:00-13:05", RoutineEditorTexts(strings, Locale.US, true).window(half))
        assertEquals("12:00 AM-1:05 PM", RoutineEditorTexts(strings, Locale.US, false).window(half))
    }

    @Test
    fun everySchema2FieldSurvivesTheDraft_andAnotherCommandIsNoLongerExact() {
        val plain = RoutineFixtures.routine("r1", "tag-a")
        val data = extra("d")
        val starter = plain.triggers[0].copy(extra = extra("t"), name = "Door", data = data)
        val routine = plain.copy(
            triggers = listOf(starter, starter.copy(name = "Back door", enabled = false, data = null)),
            actions = listOf(plain.actions[0].copy(exact = true, id = "a1", allowGuarded = true, unconfirmed = true)),
            note = "duplicate", serverId = null, serverName = null, activeServer = true,
        )
        val draft = RoutineDraft.of(routine)
        assertEquals(routine, draft.toRoutine())
        assertEquals(draft, RoutineDraftJson.read(RoutineDraftJson.write(draft)))
        val key = draft.actions.single().key
        fun exact(edit: RoutineEdit) = draft.edit(edit).actions.single().action.exact
        assertFalse(exact(RoutineEdit.SetCommand(key, RoutineCommand.OFF)))
        assertFalse(exact(RoutineEdit.ReplaceTarget(key, 9, "Other", false)))
        assertTrue(exact(RoutineEdit.ReplaceTarget(key, 5, "Renamed", false)))
        assertTrue(exact(RoutineEdit.SetCommand(key, RoutineCommand.ON)))
    }
}
