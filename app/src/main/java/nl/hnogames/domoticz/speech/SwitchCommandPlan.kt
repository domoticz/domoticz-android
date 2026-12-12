package nl.hnogames.domoticz.speech

import nl.hnogames.domoticzapi.DomoticzValues

/** What MainActivity.handleSwitch sends to Domoticz: url type, action and (dim) value. */
data class SwitchCommand(val jsonUrl: Int, val jsonAction: Int, val jsonValue: Int)

/**
 * Pure port of the decision in MainActivity.handleSwitch. Behaviour is kept exactly, quirks included.
 */
object SwitchCommandPlan {

    /**
     * @param inputAction -1 toggles on the current state, 1 means on, anything else off
     * @param value selector level name, empty or null when none
     * @param levelNames level names of the device, null when it has none
     * @param sceneType the scene/group type string of the device (only used for scenes and groups)
     */
    @JvmStatic
    fun plan(
        switchTypeVal: Int,
        statusOn: Boolean,
        isSceneOrGroup: Boolean,
        sceneType: String?,
        levelNames: List<String>?,
        inputAction: Int,
        value: String?
    ): SwitchCommand {
        var jsonAction: Int
        var jsonUrl = DomoticzValues.Json.Url.Set.SWITCHES
        var jsonValue = 0
        val hasValue = !value.isNullOrEmpty()

        if (!isSceneOrGroup) {
            val blind = switchTypeVal == DomoticzValues.Device.Type.Value.BLINDS ||
                switchTypeVal == DomoticzValues.Device.Type.Value.BLINDSTOP ||
                switchTypeVal == DomoticzValues.Device.Type.Value.BLINDPERCENTAGE ||
                switchTypeVal == DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP
            // Blinds are inverted: the "on" branch below is taken when a normal switch would go off.
            val normalOn = if (inputAction < 0) !statusOn else inputAction == 1
            val sendOn = if (blind) !normalOn else normalOn
            if (sendOn) {
                jsonAction = DomoticzValues.Device.Switch.Action.ON
                if (hasValue) {
                    jsonAction = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL
                    jsonValue = selectorValue(levelNames, value)
                }
            } else {
                jsonAction = DomoticzValues.Device.Switch.Action.OFF
                if (hasValue) {
                    jsonAction = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL
                    jsonValue = 0
                }
            }

            when (switchTypeVal) {
                DomoticzValues.Device.Type.Value.PUSH_ON_BUTTON -> jsonAction = DomoticzValues.Device.Switch.Action.ON
                DomoticzValues.Device.Type.Value.PUSH_OFF_BUTTON -> jsonAction = DomoticzValues.Device.Switch.Action.OFF
            }
        } else {
            jsonUrl = DomoticzValues.Json.Url.Set.SCENES
            val on = if (inputAction < 0) !statusOn else inputAction == 1
            jsonAction = if (on) DomoticzValues.Scene.Action.ON else DomoticzValues.Scene.Action.OFF
            if (sceneType == DomoticzValues.Scene.Type.SCENE)
                jsonAction = DomoticzValues.Scene.Action.ON
        }
        return SwitchCommand(jsonUrl, jsonAction, jsonValue)
    }

    /** Port of getSelectorValue: 10 per level name before the match; no match gives 10 * size. */
    @JvmStatic
    fun selectorValue(levelNames: List<String>?, value: String?): Int {
        if (levelNames == null) return 0
        if (value.isNullOrEmpty()) return 0
        var counter = 0
        for (l in levelNames) {
            if (l == value) break else counter += 10
        }
        return counter
    }
}

/** Outcome of a switch command, reported once. */
interface SwitchResult {
    fun onSent()
    fun onFailed(message: String)
}
