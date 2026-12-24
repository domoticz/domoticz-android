package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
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
        val coded = RoutineFixtures.routine("r").copy(starters = listOf(RoutineStarter(StarterKind.QR, "ab12", StarterEvent.FIRE)))
        routines = listOf(coded, coded.copy(id = "s"))
        assertEquals(1, index.qrCount())
        assertTrue(StarterMatch.holds(routines, StarterKind.QR, "ab12"))
        assertFalse(StarterMatch.holds(routines, StarterKind.NFC, "ab12"))
    }
}
