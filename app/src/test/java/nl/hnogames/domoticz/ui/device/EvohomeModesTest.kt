package nl.hnogames.domoticz.ui.device

import nl.hnogames.domoticzapi.DomoticzValues.Device.ModalSwitch.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EvohomeModesTest {
    @Test
    fun everyModeHasItsOwnAction() {
        assertEquals(6, EvohomeModes.ACTIONS.size)
        assertEquals(EvohomeModes.ACTIONS.size, EvohomeModes.ACTIONS.toSet().size)
    }

    @Test
    fun dayOffIsNotAway() {
        // evohome_states: Auto, AutoWithEco, Away, DayOff, Custom, HeatingOff
        assertEquals(Action.AWAY, EvohomeModes.ACTIONS[2])
        assertEquals(Action.DAY_OFF, EvohomeModes.ACTIONS[3])
        assertTrue(EvohomeModes.ACTIONS[2] != EvohomeModes.ACTIONS[3])
    }
}
