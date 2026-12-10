package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticzapi.DomoticzValues.Device.Switch.Action
import nl.hnogames.domoticzapi.DomoticzValues.Device.Type.Value

/** Which way a switch type talks to the server: an inverted type sends Off to turn on (open, unlock). */
object SwitchPolarity {
    /** Blinds, % blinds and an inverted door lock; the on state of their card is the Off command. */
    @JvmStatic
    fun isInverted(switchTypeVal: Int): Boolean = switchTypeVal == Value.BLINDS ||
        switchTypeVal == Value.BLINDPERCENTAGE ||
        switchTypeVal == Value.BLINDPERCENTAGESTOP ||
        switchTypeVal == Value.DOORLOCKINVERTED

    /** The `DomoticzValues.Device.Switch.Action` to send for [checked] (the card state) on a device of [switchTypeVal]. */
    @JvmStatic
    fun wireAction(switchTypeVal: Int, checked: Boolean): Int =
        if (checked != isInverted(switchTypeVal)) Action.ON else Action.OFF
}
