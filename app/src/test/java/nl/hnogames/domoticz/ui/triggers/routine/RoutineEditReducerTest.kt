package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures
import org.junit.Assert.assertEquals
import org.junit.Test

class RoutineEditReducerTest {
    private val empty = RoutineDraft.new("s1", "Home", "n1")

    private fun RoutineDraft.edit(vararg edits: RoutineEdit) = edits.fold(this, RoutineEditReducer::reduce)

    private fun RoutineDraft.targets() = actions.map { it.action.idx }

    private val three = empty.edit(
        RoutineEdit.AddAction(1, "A", false), RoutineEdit.AddAction(2, "B", false), RoutineEdit.AddAction(3, "C", false),
    )

    @Test
    fun newRows_getTheirDefaults() {
        val events = mapOf(
            TriggerKind.NFC to TriggerEvent.FIRE, TriggerKind.QR to TriggerEvent.FIRE, TriggerKind.WIFI to TriggerEvent.CONNECT,
            TriggerKind.BLUETOOTH to TriggerEvent.CONNECT, TriggerKind.BEACON to TriggerEvent.ENTER,
            TriggerKind.GEOFENCE to TriggerEvent.ENTER,
        )
        for ((kind, event) in events) {
            val row = empty.edit(RoutineEdit.AddSource(kind, "a"), RoutineEdit.AddSource(kind, "a")).sources.single()
            assertEquals(listOf(event), row.events.map { it.event })
        }
        assertEquals(true, empty.enabled)
        assertEquals(RoutineCommand.ON, three.actions[0].action.command)
        assertEquals(RoutineCheck.TimeWindow(1320, 360), RoutineDefaults.window())
        assertEquals((1..7).toSet(), RoutineDefaults.weekdays().days)
    }

    @Test
    fun serverEventsAndLimits() {
        assertEquals("s2", empty.edit(RoutineEdit.SetServer("s2", "B")).serverId)
        assertEquals("s1", three.edit(RoutineEdit.SetServer("s2", "B")).serverId)
        val wifi = empty.edit(RoutineEdit.AddSource(TriggerKind.WIFI, "a"))
        val both = wifi.edit(RoutineEdit.SetEvents(1, setOf(TriggerEvent.DISCONNECT, TriggerEvent.CONNECT, TriggerEvent.FIRE)))
        assertEquals(listOf(TriggerEvent.CONNECT, TriggerEvent.DISCONNECT), both.sources[0].events.map { it.event })
        var full = empty
        repeat(31) { full = full.edit(RoutineEdit.AddAction(it + 1, "A", false)) }
        assertEquals(30, full.actions.size)
        val checks = empty.edit(
            RoutineEdit.AddCheck(RoutineDefaults.window()), RoutineEdit.AddCheck(RoutineCheck.TimeWindow(1, 2)),
            RoutineEdit.AddCheck(RoutineDefaults.weekdays()), RoutineEdit.AddCheck(RoutineDefaults.weekdays()),
        ).checks
        assertEquals(2, checks.size)
        // stored ones beyond that stay
        val stored = RoutineDraft.of(
            RoutineFixtures.routine().copy(checks = listOf(RoutineCheck.TimeWindow(1, 2), RoutineCheck.TimeWindow(3, 4)))
        )
        assertEquals(2, stored.edit(RoutineEdit.ReplaceCheck(2, RoutineCheck.TimeWindow(5, 6))).checks.size)
        assertEquals(2, stored.edit(RoutineEdit.RemoveCheck(2), RoutineEdit.UndoRemove).checks.size)
        assertEquals(
            1,
            empty.edit(
                RoutineEdit.AddCheck(RoutineDefaults.window()), RoutineEdit.RemoveCheck(1),
                RoutineEdit.AddCheck(RoutineDefaults.window()), RoutineEdit.UndoRemove,
            ).checks.size,
        )
    }

    @Test
    fun aServerChange_leavesNoIdxOfTheOldServerBehind() {
        val move = RoutineEdit.SetServer("s2", "B")
        val sensor = RoutineCheck.SensorRange(3, "Hall", "Temp", null, 20.0)
        // a removed action does not come back under another server
        val undone = empty.edit(RoutineEdit.AddAction(1, "A", false), RoutineEdit.RemoveAction(1), move, RoutineEdit.UndoRemove)
        assertEquals("s2", undone.serverId)
        assertEquals(emptyList<Int>(), undone.targets())
        // nor does a removed sensor check
        val checked = empty.edit(RoutineEdit.AddCheck(sensor), RoutineEdit.RemoveCheck(1), move, RoutineEdit.UndoRemove)
        assertEquals("s2", checked.serverId)
        assertEquals(0, checked.checks.size)
        // and a sensor check keeps the server
        assertEquals("s1", empty.edit(RoutineEdit.AddCheck(sensor), move).serverId)
        // what holds no idx can still be undone
        val window = empty.edit(RoutineEdit.AddCheck(RoutineDefaults.window()), RoutineEdit.RemoveCheck(1), move, RoutineEdit.UndoRemove)
        assertEquals(1, window.checks.size)
        // the same server is no change
        val same = three.edit(RoutineEdit.RemoveAction(1), RoutineEdit.SetServer("s1", "Home"), RoutineEdit.UndoRemove)
        assertEquals(listOf(1, 2, 3), same.targets())
    }

    @Test
    fun commandsAndValues() {
        val level = three.edit(RoutineEdit.SetCommand(1, RoutineCommand.LEVEL), RoutineEdit.SetValue(1, 30.0))
        assertEquals(30.0, level.actions[0].action.value)
        val selector = level.edit(
            RoutineEdit.SetCommand(1, RoutineCommand.SELECTOR_LEVEL), RoutineEdit.SetSelectorLevel(1, 20, "Mid"),
        )
        assertEquals(20.0 to "Mid", selector.actions[0].action.let { it.value to it.levelName })
        val cleared = selector.edit(RoutineEdit.SetCommand(1, RoutineCommand.OFF), RoutineEdit.SetValue(1, 5.0)).actions[0].action
        assertEquals(RoutineCommand.OFF, cleared.command)
        assertEquals(null, cleared.value)
        assertEquals(null, cleared.levelName)
        assertEquals(three, three.edit(RoutineEdit.SetCommand(1, RoutineCommand.FOLLOW_TRIGGER)))
        val red = level.edit(RoutineEdit.SetColor(1, "rgb:FF0000", 60)).actions[0].action
        assertEquals(Triple(RoutineCommand.COLOR, "rgb:FF0000", 60.0), Triple(red.command, red.color, red.value))
        assertEquals(level, level.edit(RoutineEdit.ReplaceTarget(1, 1, "A", false)))
        val replaced = level.edit(RoutineEdit.ReplaceTarget(1, 9, "Z", false)).actions[0]
        assertEquals(1 to RoutineCommand.ON, replaced.key to replaced.action.command)
        assertEquals(null, replaced.action.value)
    }

    @Test
    fun followTrigger_survivesEditsToOtherRows() {
        val routine = RoutineFixtures.routine()
        val follow = routine.actions[0].copy(command = RoutineCommand.FOLLOW_TRIGGER, levelName = "Mid")
        val draft = RoutineDraft.of(routine.copy(actions = listOf(follow))).edit(
            RoutineEdit.AddAction(8, "B", false), RoutineEdit.SetCommand(3, RoutineCommand.OFF),
            RoutineEdit.MoveAction(3, -1), RoutineEdit.Rename("x"),
        )
        assertEquals(follow, draft.toRoutine().actions[1])
    }

    @Test
    fun move_stopsAtBothEnds() {
        assertEquals(three, three.edit(RoutineEdit.MoveAction(1, -1)))
        assertEquals(three, three.edit(RoutineEdit.MoveAction(3, 1)))
        assertEquals(listOf(2, 3, 1), three.edit(RoutineEdit.MoveAction(1, 9)).targets())
        assertEquals(listOf(1, 3, 2), three.edit(RoutineEdit.MoveAction(3, -1)).targets())
    }

    @Test
    fun undo_putsTheRowBackAfterAnotherEdit() {
        val draft = three.edit(RoutineEdit.RemoveAction(2), RoutineEdit.RemoveAction(99), RoutineEdit.MoveAction(3, -1))
        assertEquals(listOf(3, 1), draft.targets())
        val undone = draft.edit(RoutineEdit.UndoRemove)
        assertEquals(listOf(3, 2, 1), undone.targets())
        assertEquals(undone, undone.edit(RoutineEdit.UndoRemove))
        val source = empty.edit(
            RoutineEdit.AddSource(TriggerKind.NFC, "a"), RoutineEdit.RemoveSource(1),
            RoutineEdit.AddSource(TriggerKind.NFC, "a"), RoutineEdit.UndoRemove,
        )
        assertEquals(1, source.sources.size)
    }

    @Test fun aReplacedTriggerKeepsItsPlace() {
        val two = empty.edit(RoutineEdit.AddSource(TriggerKind.NFC, "a"), RoutineEdit.AddSource(TriggerKind.NFC, "b"))
        val first = two.sources.first().key
        val replaced = two.edit(RoutineEdit.ReplaceSource(first, TriggerKind.QR, "c"))
        assertEquals(listOf("c", "b"), replaced.sources.map { it.source })
        assertEquals(RoutineDefaults.events(TriggerKind.QR), replaced.sources.first().events)
        // one that is there already is not added twice
        assertEquals(listOf("b"), two.edit(RoutineEdit.ReplaceSource(first, TriggerKind.NFC, "b")).sources.map { it.source })
    }

    @Test fun aReplacementOfTheSameKindKeepsTheEvents() {
        val wifi = empty.edit(
            RoutineEdit.AddSource(TriggerKind.WIFI, "a"), RoutineEdit.SetEvents(1, setOf(TriggerEvent.DISCONNECT)),
        )
        val same = wifi.edit(RoutineEdit.ReplaceSource(wifi.sources.single().key, TriggerKind.WIFI, "b"))
        assertEquals(listOf(TriggerEvent.DISCONNECT), same.sources.single().events.map { it.event })
        val other = wifi.edit(RoutineEdit.ReplaceSource(wifi.sources.single().key, TriggerKind.NFC, "c"))
        assertEquals(RoutineDefaults.events(TriggerKind.NFC), other.sources.single().events)
    }
}
