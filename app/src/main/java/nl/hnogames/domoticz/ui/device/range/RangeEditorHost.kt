package nl.hnogames.domoticz.ui.device.range

import nl.hnogames.domoticz.ui.device.color.ColorDeviceSync
import nl.hnogames.domoticzapi.Containers.DevicesInfo

/** What the range editor needs from the page it was opened on (a page that shows sensors or thermostats with the detail sheet). */
interface RangeEditorHost {
    /** The current device of [idx] on the page, or null when the page has no data or no such device. */
    fun rangeDevice(idx: Int): DevicesInfo?

    /** The card list of the page, which refreshes one device after a save; null before it exists. */
    fun rangeSync(): ColorDeviceSync?
}
