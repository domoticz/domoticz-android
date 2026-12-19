package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.triggers.VoiceTargets
import nl.hnogames.domoticzapi.Containers.DevicesInfo

/**
 * Last check before a heard command is sent: a lock or a security panel is never operated by voice, also when an old entry
 * (made before the picker left them out) points at one. Uses the device info the executor has fetched anyway, so no extra request.
 */
object VoiceSendGuard {
    /** True when [device] must not be sent to by voice. */
    @JvmStatic
    fun refuses(device: DevicesInfo): Boolean =
        !VoiceTargets.allowed(device.switchTypeVal, device.switchType, device.type, device.subType)
}
