package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticzapi.DomoticzValues

/**
 * Which devices a spoken phrase may switch. A voice command can be triggered by anyone in earshot (or a recording), so locks
 * and security panels are never offered and never sent to. Pure, checked against the Domoticz type constants.
 */
object VoiceTargets {
    /** False for a door lock (also inverted), a "Security" switch and a "Security Panel"; true for everything else. */
    @Suppress("UNUSED_PARAMETER") // [type] is part of the rule's input; no type alone is refused today
    fun allowed(switchTypeVal: Int, switchType: String?, type: String?, subType: String?): Boolean {
        if (switchTypeVal == DomoticzValues.Device.Type.Value.DOORLOCK || switchTypeVal == DomoticzValues.Device.Type.Value.DOORLOCKINVERTED) return false
        if (switchType == DomoticzValues.Device.Type.Name.DOORLOCK || switchType == DomoticzValues.Device.Type.Name.DOORLOCKINVERTED) return false
        if (switchType == DomoticzValues.Device.Type.Name.SECURITY) return false
        if (subType == DomoticzValues.Device.SubType.Name.SECURITYPANEL) return false
        return true
    }
}
