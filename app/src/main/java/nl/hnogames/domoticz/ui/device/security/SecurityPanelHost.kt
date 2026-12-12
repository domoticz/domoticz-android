package nl.hnogames.domoticz.ui.device.security

import nl.hnogames.domoticzapi.Containers.DevicesInfo

/** What the security sheet needs from the page it was opened on (Dashboard, Plan, Switches). */
interface SecurityPanelHost {
    /** The current device of [idx] on the page, or null when the page has no data or no such device. */
    fun securityPanelDevice(idx: Int): DevicesInfo?
}
