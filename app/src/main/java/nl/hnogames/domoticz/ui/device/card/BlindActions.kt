package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticzapi.DomoticzValues.Device.Blind.Action
import nl.hnogames.domoticzapi.DomoticzValues.Device.Blind.State

/** What a blind action means, for the status shown while it is sent. */
object BlindActions {
    /** Up, Off (an inverted blind) and Open open the blind. */
    @JvmStatic
    fun isUp(action: Int): Boolean = action == Action.UP || action == Action.OFF || action == Action.OPEN

    /** Down, On (an inverted blind) and Close close the blind. */
    @JvmStatic
    fun isDown(action: Int): Boolean = action == Action.DOWN || action == Action.ON || action == Action.CLOSE

    @JvmStatic
    fun isStop(action: Int): Boolean = !isUp(action) && !isDown(action)

    /** The status the blind is going to have; anything else is a stop. */
    @JvmStatic
    fun stateAfter(action: Int): String = when {
        isUp(action) -> State.OPEN
        isDown(action) -> State.CLOSED
        else -> State.STOPPED
    }
}
