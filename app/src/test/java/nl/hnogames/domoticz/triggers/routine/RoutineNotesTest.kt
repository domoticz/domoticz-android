package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutineNotesTest {
    private fun noted(note: String, source: String, on: Boolean = true, enabled: Boolean = false) =
        RoutineFixtures.routine("r1", source).let { r ->
            r.copy(note = note, enabled = enabled, triggers = r.triggers.map { it.copy(enabled = on, name = "n") })
        }

    private val other = RoutineFixtures.routine("r2", "tag-b")

    @Test
    fun aNoteStaysWhileNothingWasDoneAboutIt() {
        val lost = noted(RoutineMigration.NOTE_NO_ID, "legacy:r1", on = false)
        assertEquals("no_id", RoutineNotes.after(lost, lost, emptyList()))
        val shared = noted("replaced_by:r2", "tag-b")
        assertEquals("replaced_by:r2", RoutineNotes.after(shared, shared, listOf(other)))
    }

    @Test
    fun aNewStarterOfItsOwnClearsIt() {
        val wifi = RoutineTrigger(TriggerKind.WIFI, "home", TriggerEvent.CONNECT, name = "Home")
        for ((note, source) in listOf("no_id" to "legacy:r1", "duplicate" to "tag-b", "replaced_by:r2" to "tag-b")) {
            val before = noted(note, source, on = false)
            assertNull(RoutineNotes.after(before.copy(triggers = listOf(wifi)), before, listOf(other)))
        }
    }

    @Test
    fun aStarterAnotherRoutineUsesKeepsAConflictNote() {
        val before = noted("duplicate", "legacy:r1", on = false)
        assertEquals("duplicate", RoutineNotes.after(noted("duplicate", "tag-b"), before, listOf(other)))
    }

    @Test
    fun aRoutineThatWasOnlyOffIsClearedOnceTurnedOn_andAnUnknownNoteStays() {
        val off = noted(RoutineMigration.NOTE_BEACON_OFF, "tag-a")
        assertEquals("beacon_off", RoutineNotes.after(off, off, emptyList()))
        val on = off.copy(enabled = true)
        assertNull(RoutineNotes.after(on, on, emptyList()))
        val later = noted("later", "tag-a", enabled = true)
        assertEquals("later", RoutineNotes.after(later, off, emptyList()))
    }
}
