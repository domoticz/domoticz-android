package nl.hnogames.domoticz.ui.device

import nl.hnogames.domoticzapi.DomoticzValues.Device.ModalSwitch.Action

/** Evohome controller modes. */
object EvohomeModes {
    /**
     * The modal action of each entry of the `evohome_states` array, in the same order: Auto, AutoWithEco, Away,
     * DayOff, Custom, HeatingOff.
     */
    @JvmField
    val ACTIONS: IntArray = intArrayOf(Action.AUTO, Action.ECONOMY, Action.AWAY, Action.DAY_OFF, Action.CUSTOM, Action.HEATING_OFF)
}
