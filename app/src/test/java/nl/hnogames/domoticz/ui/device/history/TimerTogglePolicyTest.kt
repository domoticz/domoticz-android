package nl.hnogames.domoticz.ui.device.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerTogglePolicyTest {
    @Test
    fun adminsAndUnknownRightsMayToggle() {
        assertTrue(TimerTogglePolicy.allowed(null))
        assertTrue(TimerTogglePolicy.allowed(2))
        assertTrue(TimerTogglePolicy.allowed(3))
        assertFalse(TimerTogglePolicy.allowed(1))
        assertFalse(TimerTogglePolicy.allowed(0))
    }

    @Test
    fun noConfigOrUserIsUnknown() {
        assertEquals(null, TimerTogglePolicy.rightsOf(null, "bob"))
    }
}
