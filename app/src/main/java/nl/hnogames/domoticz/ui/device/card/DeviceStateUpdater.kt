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
        private val level: Int,
        private val imitated: Boolean
    ) {
        fun restore() {
            device.status = status
            device.data = data
            device.level = level
            device.isStatusImitated = imitated
        }
    }

    @JvmStatic
    fun snapshot(device: DevicesInfo): Snapshot = 
        Snapshot(device, device.status, device.data, device.level, device.isStatusImitated)

    /**
     * Switches [device] on or off. A dimmer that goes on with a known level shows that level ("Set Level: 60 %", as
     * the server reports it) instead of "On".
     */
    @JvmStatic
    fun applySwitch(device: DevicesInfo, on: Boolean): Snapshot {
        val before = snapshot(device)
        if (on && device.switchTypeVal == DomoticzValues.Device.Type.Value.DIMMER && device.level > 0) {
            writeLevelText(device, device.level, levelMax(device))
        } else {
            device.setSwitchedOn(on)
            // setSwitchedOn leaves Data of scenes and groups alone, but a group card shows Data first
            if (device.type == DomoticzValues.Scene.Type.GROUP) device.data = if (on) "On" else "Off"
            // the server words a selector's status as its level
            if (device.switchTypeVal == DomoticzValues.Device.Type.Value.SELECTOR) device.isStatusImitated = true
        }
        return before
    }

    /**
     * Sets a dimmer to [level] on its own 0..[max] scale, the way the server reports it: "Set Level: 60 %" in Status
     * and Data, or plain Off at level 0. The one formatter for a level that was sent.
     */
    @JvmStatic
    fun applyLevel(device: DevicesInfo, level: Int, max: Int): Snapshot {
        val before = snapshot(device)
        device.level = level
        if (level > 0) writeLevelText(device, level, max) else device.setSwitchedOn(false)
        return before
    }

    private fun writeLevelText(device: DevicesInfo, level: Int, max: Int) {
        val text = LevelPercent.format(level, if (max <= 0) 100 else max)
        device.setSwitchedOn(true)
        device.status = text
        device.data = text
    }

    /** MaxDimLevel of [device]; 0 or absent means a 0..100 scale. */
    @JvmStatic
    fun levelMax(device: DevicesInfo): Int = if (device.maxDimLevel <= 0) 100 else device.maxDimLevel

    /**
     * Sets Status and Data of a blind to the state [action] leads to (Open, Closed or Stopped). A percent blind also
     * gets the level of that state, so the fill follows: open is level 0 and closed is the full scale (the card fill
     * is never inverted, see DeviceUiModel.fillFraction). A stop keeps the level.
     */
    @JvmStatic
    fun applyBlind(device: DevicesInfo, action: Int): Snapshot {
        val before = snapshot(device)
        val text = BlindActions.stateAfter(action)
        device.status = text
        device.data = text
        val percent = device.switchTypeVal == DomoticzValues.Device.Type.Value.BLINDPERCENTAGE ||
            device.switchTypeVal == DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP
        if (percent) {
            // the server may word a position as its level
            device.isStatusImitated = true
            when {
                BlindActions.isUp(action) -> device.level = 0
                BlindActions.isDown(action) -> device.level = levelMax(device)
            }
        }
        return before
    }

    /**
     * Selects the option of the real Domoticz [level] (as Domoticz counts, the index in the full list times 10). Status
     * is what getStatusBoolean reads, so it is plain On or Off (level 0 is Off, also when the Off option is hidden);
     * the label of the option goes to Data. The level alone changes when [labels] has no name for it.
     */
    @JvmStatic
    fun applySelector(device: DevicesInfo, level: Int, labels: LabelSource): Snapshot {
        val before = snapshot(device)
        device.level = level
        device.setSwitchedOn(level > 0)
        device.isStatusImitated = true
        val label = labels.levelNames(device)?.getOrNull(level / DeviceCardActions.SELECTOR_OFFSET)
        if (label != null) device.data = label
        return before
    }
}
