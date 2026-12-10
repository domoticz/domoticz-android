package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticzapi.DomoticzValues.Device.Switch.Action
import nl.hnogames.domoticzapi.DomoticzValues.Device.Type.Value
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwitchPolarityTest {
    @Test
    fun blindsPercentBlindsStopAndInvertedLocksAreInverted() {
        for (t in listOf(Value.BLINDS, Value.BLINDPERCENTAGE, Value.BLINDPERCENTAGESTOP, Value.DOORLOCKINVERTED))
            assertTrue("type $t", SwitchPolarity.isInverted(t))
    }

    @Test
    fun otherTypesPassThrough() {
        for (t in listOf(Value.ON_OFF, Value.DIMMER, Value.DOORLOCK, Value.SELECTOR, Value.BLINDSTOP, Value.PUSH_ON_BUTTON))
            assertFalse("type $t", SwitchPolarity.isInverted(t))
    }

    @Test
    fun wireActionFollowsThePolarityInBothDirections() {
        assertEquals(Action.ON, SwitchPolarity.wireAction(Value.ON_OFF, true))
        assertEquals(Action.OFF, SwitchPolarity.wireAction(Value.ON_OFF, false))
        assertEquals(Action.OFF, SwitchPolarity.wireAction(Value.BLINDS, true))
        assertEquals(Action.ON, SwitchPolarity.wireAction(Value.BLINDS, false))
        assertEquals(Action.OFF, SwitchPolarity.wireAction(Value.DOORLOCKINVERTED, true))
        assertEquals(Action.ON, SwitchPolarity.wireAction(Value.DOORLOCKINVERTED, false))
    }
}
