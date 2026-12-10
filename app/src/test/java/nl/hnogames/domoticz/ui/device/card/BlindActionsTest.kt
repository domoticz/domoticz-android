package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticzapi.DomoticzValues.Device.Blind.Action
import nl.hnogames.domoticzapi.DomoticzValues.Device.Blind.State
import org.junit.Assert.assertEquals
import org.junit.Test

class BlindActionsTest {
    @Test
    fun openAndUpOpenTheBlind() {
        assertEquals(State.OPEN, BlindActions.stateAfter(Action.UP))
        assertEquals(State.OPEN, BlindActions.stateAfter(Action.OFF))
        assertEquals(State.OPEN, BlindActions.stateAfter(Action.OPEN))
    }

    @Test
    fun closeAndDownCloseTheBlind() {
        assertEquals(State.CLOSED, BlindActions.stateAfter(Action.DOWN))
        assertEquals(State.CLOSED, BlindActions.stateAfter(Action.ON))
        assertEquals(State.CLOSED, BlindActions.stateAfter(Action.CLOSE))
    }

    @Test
    fun stopStops() {
        assertEquals(State.STOPPED, BlindActions.stateAfter(Action.STOP))
    }
}
