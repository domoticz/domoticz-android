package nl.hnogames.domoticz.ui.device.color

import nl.hnogames.domoticzapi.Containers.DevicesInfo

/** What the colour sheet needs from the page it was opened on (Dashboard, Plan, Switches): the device by idx, and the commands. */
interface ColorLightHost {
    /** The current device of [idx] on the page, or null when the page has no data or no such device. */
    fun colorLightDevice(idx: Int): DevicesInfo?

    fun colorCommands(): ColorCommands

    /** The card list of the page, which shows a colour ahead of the answer and refreshes one device; null before it exists. */
    fun colorSync(): ColorDeviceSync?
}
