package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartIndexTest {
    @Test
    fun codesAreCountedFromTheRoutines_oncePerCode() {
        var routines = emptyList<Routine>()
        val index = StartIndex(object : StartSources {
            override fun routines() = routines
        })
        assertEquals(0, index.qrCount())
        val coded = RoutineFixtures.routine("r").copy(triggers = listOf(RoutineTrigger(TriggerKind.QR, "ab12", TriggerEvent.FIRE)))
        routines = listOf(coded, coded.copy(id = "s"))
        assertEquals(1, index.qrCount())
        assertTrue(StarterMatch.holds(routines, TriggerKind.QR, "ab12"))
        assertFalse(StarterMatch.holds(routines, TriggerKind.NFC, "ab12"))
    }
}
