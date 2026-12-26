package nl.hnogames.domoticz.ui.routines.editor

import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.RunOutcome
import nl.hnogames.domoticz.routines.engine.ActionAnswer
import nl.hnogames.domoticz.routines.engine.CheckFacts
import nl.hnogames.domoticz.routines.engine.FakeRoutinePrefs
import nl.hnogames.domoticz.routines.engine.RoutineCommand
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineExecution
import nl.hnogames.domoticz.routines.engine.RoutineList
import nl.hnogames.domoticz.routines.engine.RoutineRunLog
import nl.hnogames.domoticz.routines.engine.RoutineSave
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.routines.engine.RoutineRunStore
import nl.hnogames.domoticz.routines.engine.RunRequest
import nl.hnogames.domoticz.routines.run.RunScheduler
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

/** A routine made with the editor's edits, saved, read back and run. */
class RoutineEditorEndToEndTest {
    private val draft = listOf(
        addSource(StarterKind.NFC, "tag"),
        addSource(StarterKind.WIFI, "home"),
        RoutineEdit.AddCheck(RoutineDefaults.window()),
        RoutineEdit.AddAction(1, "Lamp A", false),
        RoutineEdit.AddAction(2, "Lamp B", false),
        RoutineEdit.SetCommand(5, RoutineCommand.LEVEL),
        RoutineEdit.SetValue(5, 30.0),
    ).fold(RoutineDraft.new("s1", "Home", "r1"), RoutineEditReducer::reduce)

    private fun sentAt(kind: StarterKind, event: StarterEvent, hour: Int, minute: Int, store: RoutineStore): List<String> {
        val at = LocalDateTime.of(2026, 3, 4, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()
        val sent = mutableListOf<String>()
        val log = HashMap<String, String>()
        val execution = RoutineExecution(
            log = RoutineRunLog(object : RoutineRunStore {
                override fun get(key: String) = log[key]
                override fun put(key: String, value: String): Boolean {
                    log[key] = value
                    return true
                }
            }),
            find = { id ->
                (store.list() as RoutineList.Ok).entries.filterIsInstance<RoutineEntry.Ready>()
                    .firstOrNull { it.routine.id == id }?.routine
            },
            kindEnabled = { true },
            facts = { _, _, done -> done(CheckFacts()) },
            port = { _, _, action, _, done ->
                sent += "${action.name} ${action.command} ${action.value}"
                done(ActionAnswer(RunOutcome.SENT))
            },
            notify = {},
            scheduler = RunScheduler { _, _ -> {} },
            now = { at },
            clock = { at },
            zone = ZoneOffset.UTC,
            locale = Locale.US,
            paused = { false },
        )
        execution.start(RunRequest("r1", kind, event, at, "w")) {}
        return sent
    }

    @Test
    fun eitherSourceRunsInTheNightWindowOnly() {
        assertEquals(emptyList<RoutineIssue>(), RoutineValidation.check(draft))
        val store = RoutineStore(FakeRoutinePrefs())
        val routine = draft.toRoutine(RoutineDefaults.name(draft) { "Door" })
        assertEquals("Door", routine.name)
        assertEquals(RoutineSave.Saved(RoutineStore.baselineOf(routine)), store.saveEdited(routine, draft.baseline))

        val both = listOf("Lamp A ON null", "Lamp B LEVEL 30.0")
        for ((kind, event) in listOf(StarterKind.NFC to StarterEvent.FIRE, StarterKind.WIFI to StarterEvent.CONNECT)) {
            assertEquals(both, sentAt(kind, event, 23, 0, store))
            assertEquals(both, sentAt(kind, event, 5, 59, store))
            assertEquals(emptyList<String>(), sentAt(kind, event, 6, 0, store))
            assertEquals(emptyList<String>(), sentAt(kind, event, 12, 0, store))
        }
    }
}
