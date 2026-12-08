package nl.hnogames.domoticz.permissions

import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionReconcilerTest {
    @Test
    fun shouldRestart_truthTable() {
        for (was in listOf(null, false, true)) for (usable in listOf(false, true)) for (enabled in listOf(false, true)) {
            val expected = was == false && usable && enabled
            assertEquals("was=$was usable=$usable enabled=$enabled", expected, shouldRestart(was, usable, enabled))
        }
    }

    @Test
    fun shouldRestart_namedCases() {
        assertEquals(false, shouldRestart(null, true, true))
        assertEquals(true, shouldRestart(false, true, true))
        assertEquals(false, shouldRestart(false, true, false))
        assertEquals(false, shouldRestart(true, true, true))
        assertEquals(false, shouldRestart(false, false, true))
    }
}
