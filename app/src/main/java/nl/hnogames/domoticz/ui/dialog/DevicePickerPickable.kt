package nl.hnogames.domoticz.ui.dialog

import nl.hnogames.domoticz.ui.triggers.VoiceTargets
import nl.hnogames.domoticz.utils.DeviceUtils
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.DomoticzValues

/** The devices the single picker offers, and how many it left out only because of the voice rule. */
data class DevicePickerPick(val devices: List<DevicePickerResult>, val skipped: Int)

/** Pure choice of the devices of [DevicePickerSingleFragment]. */
object DevicePickerPickable {
    /**
     * Devices a trigger can switch ([DeviceUtils.isAutomatedToggableDevice]) whose name does not start with [Domoticz.HIDDEN_CHARACTER].
     * With [voice] set, locks, security devices (see [VoiceTargets]) and protected devices are left out and counted in
     * [DevicePickerPick.skipped].
     */
    fun pickable(devices: List<DevicesInfo>, voice: Boolean = false): DevicePickerPick {
        val base = devices.filter { it.name?.startsWith(Domoticz.HIDDEN_CHARACTER) != true && DeviceUtils.isAutomatedToggableDevice(it) }
        val kept = if (voice) base.filter { voiceOk(it) } else base
        return DevicePickerPick(
            kept.map {
                DevicePickerResult(
                    it.idx, it.name.orEmpty(), it.isSceneOrGroup, it.isProtected,
                    !it.isSceneOrGroup && it.switchTypeVal == DomoticzValues.Device.Type.Value.SELECTOR,
                    it.levelNames.orEmpty(),
                )
            },
            base.size - kept.size,
        )
    }

    private fun voiceOk(d: DevicesInfo): Boolean =
        !d.isProtected && VoiceTargets.allowed(d.switchTypeVal, d.switchType, d.type, d.subType)
}
