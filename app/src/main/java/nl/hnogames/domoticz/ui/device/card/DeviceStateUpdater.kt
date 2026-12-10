package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.LabelSource
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues

/**
 * Changes a [DevicesInfo] ahead of the server's answer, the way the server will report it after the command. Every
 * helper returns a [Snapshot] of what it replaced; [Snapshot.restore] puts it back when the command does not go through.
 */
object DeviceStateUpdater {
    /** Status, Data and level of a device at one moment. */
    class Snapshot internal constructor(
        private val device: DevicesInfo,
        private val status: String?,
        private val data: String?,
        private val level: Int
    ) {
        fun restore() {
            device.status = status
            device.data = data
            device.level = level
        }
    }

    @JvmStatic
    fun snapshot(device: DevicesInfo): Snapshot = Snapshot(device, device.status, device.data, device.level)

    /**
     * Switches [device] on or off. A dimmer that goes on with a known level shows that level ("Set Level: 60 %", as
     * the server reports it) instead of "On".
     */
    @JvmStatic
    fun applySwitch(device: DevicesInfo, on: Boolean): Snapshot {
        val before = snapshot(device)
        if (on && device.switchTypeVal == DomoticzValues.Device.Type.Value.DIMMER && device.level > 0) {
            val max = if (device.maxDimLevel <= 0) 100 else device.maxDimLevel
            val text = LevelPercent.format(device.level, max)
            device.setSwitchedOn(true)
            device.status = text
            device.data = text
        } else {
            device.setSwitchedOn(on)
        }
        return before
    }

    /** Sets Status and Data of a blind to the state [action] leads to (Open, Closed or Stopped). */
    @JvmStatic
    fun applyBlind(device: DevicesInfo, action: Int): Snapshot {
        val before = snapshot(device)
        val text = BlindActions.stateAfter(action)
        device.status = text
        device.data = text
        return before
    }

    /**
     * Selects the option of the real Domoticz [level] (as Domoticz counts, the index in the full list times 10) and
     * shows its label as the status. The level alone changes when [labels] has no name for it.
     */
    @JvmStatic
    fun applySelector(device: DevicesInfo, level: Int, labels: LabelSource): Snapshot {
        val before = snapshot(device)
        device.level = level
        val label = labels.levelNames(device)?.getOrNull(level / DeviceCardActions.SELECTOR_OFFSET)
        if (label != null) device.status = label
        return before
    }
}
