package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.routine.ActionAnswer
import nl.hnogames.domoticz.triggers.routine.CheckFacts
import nl.hnogames.domoticz.triggers.routine.FakeRoutinePrefs
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineExecution
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineRunLog
import nl.hnogames.domoticz.triggers.routine.RoutineSave
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.RoutineRunStore
import nl.hnogames.domoticz.triggers.routine.RunRequest
import nl.hnogames.domoticz.triggers.run.RunScheduler
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

/** A routine made with the editor's edits, saved, read back and run. */
class RoutineEditorEndToEndTest {
    private val draft = listOf(
        RoutineEdit.AddSource(TriggerKind.NFC, "tag"),
        RoutineEdit.AddSource(TriggerKind.WIFI, "home"),
        RoutineEdit.AddCheck(RoutineDefaults.window()),
        RoutineEdit.AddAction(1, "Lamp A", false),
        RoutineEdit.AddAction(2, "Lamp B", false),
        RoutineEdit.SetCommand(5, RoutineCommand.LEVEL),
        RoutineEdit.SetValue(5, 30.0),
    ).fold(RoutineDraft.new("s1", "Home", "r1"), RoutineEditReducer::reduce)

    private fun sentAt(kind: TriggerKind, event: TriggerEvent, hour: Int, minute: Int, store: RoutineStore): List<String> {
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
                done(ActionAnswer(TriggerOutcome.SENT))
            },
            notify = {},
            scheduler = RunScheduler { _, _ -> {} },
            now = { at },
            clock = { at },
            zone = ZoneOffset.UTC,
            locale = Locale.US,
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
        for ((kind, event) in listOf(TriggerKind.NFC to TriggerEvent.FIRE, TriggerKind.WIFI to TriggerEvent.CONNECT)) {
            assertEquals(both, sentAt(kind, event, 23, 0, store))
            assertEquals(both, sentAt(kind, event, 5, 59, store))
            assertEquals(emptyList<String>(), sentAt(kind, event, 6, 0, store))
            assertEquals(emptyList<String>(), sentAt(kind, event, 12, 0, store))
        }
    }
}
