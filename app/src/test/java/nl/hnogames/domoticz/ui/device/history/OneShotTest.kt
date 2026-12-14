package nl.hnogames.domoticz.ui.device.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OneShotTest {
    @Test
    fun takeGivesTheValueOnceThenNull() {
        val shot = OneShot("x")
        assertEquals("x", shot.take())
        assertNull(shot.take())
        assertNull(shot.take())
    }
}
