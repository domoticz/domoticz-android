package nl.hnogames.domoticz.triggers

import nl.hnogames.domoticz.speech.SwitchCommand
import nl.hnogames.domoticz.speech.SwitchCommandPlan
import nl.hnogames.domoticzapi.DomoticzValues
import nl.hnogames.domoticzapi.DomoticzValues.Device.Type.Value as T

/** What happened to make a trigger run. */
enum class TriggerEvent {
    /** NFC tag scanned, QR code scanned, speech command spoken: flips the device. */
    FIRE,
    ENTER,
    EXIT,
    CONNECT,
    DISCONNECT;

    /** True for the events that mean "the thing is here": geofence enter, bluetooth/wifi connect. */
    val isOn: Boolean get() = this == ENTER || this == CONNECT
}

/** The device facts the plan needs, read from the device the trigger points at. */
data class TriggerDevice(
    val switchTypeVal: Int,
    /** The device's current on/off state. */
    val statusOn: Boolean,
    /** The device's status text; for a selector the current level name. */
    val status: String?,
    val levelNames: List<String>?,
    /** The scene/group type string ([DomoticzValues.Scene.Type.SCENE] or group); only used for scenes and groups. */
    val sceneType: String?,
)

/**
 * Pure decision of the command a trigger sends. One plan for every kind. [kind] only decides which
 * device types are inverted (see below), which keeps what each trigger did before.
 *
 * - [TriggerEvent.FIRE] toggles on the current state.
 * - Enter/connect sends on, exit/disconnect sends off. With a selector value: on selects the level, off sets
 *   level 0 and is sent only when the device still shows that level (otherwise something else took over).
 * - Scenes and groups: on for enter; a group is switched off for exit. A scene (not a group) can only be switched on,
 *   so exit/disconnect sends nothing to it; a toggle always switches it on.
 * - Inverted device types: NFC, geofence, bluetooth, wifi and beacon invert blinds, percentage blinds and inverted
 *   door locks; QR and speech invert blinds, blind stop, percentage blinds and percentage blind stop (not door locks).
 *   Push buttons always send their own action.
 *
 * Returns null when nothing should be sent.
 */
object TriggerCommandPlan {
    @JvmStatic
    fun plan(
        kind: TriggerKind,
        event: TriggerEvent,
        device: TriggerDevice,
        isSceneOrGroup: Boolean,
        value: String?,
    ): SwitchCommand? =
        if (event == TriggerEvent.FIRE) toggle(kind, device, isSceneOrGroup, value)
        else directional(kind, event.isOn, device, isSceneOrGroup, value)

    /** True when [kind] sends the opposite action for this device type (see the class comment). */
    internal fun isInverted(kind: TriggerKind, switchTypeVal: Int): Boolean {
        return when (kind) {
            TriggerKind.QR, TriggerKind.SPEECH ->
                switchTypeVal == T.BLINDS || switchTypeVal == T.BLINDSTOP ||
                    switchTypeVal == T.BLINDPERCENTAGE || switchTypeVal == T.BLINDPERCENTAGESTOP
            TriggerKind.NFC, TriggerKind.GEOFENCE, TriggerKind.BLUETOOTH, TriggerKind.WIFI, TriggerKind.BEACON ->
                switchTypeVal == T.BLINDS || switchTypeVal == T.BLINDPERCENTAGE || switchTypeVal == T.DOORLOCKINVERTED
        }
    }

    private fun toggle(kind: TriggerKind, device: TriggerDevice, isSceneOrGroup: Boolean, value: String?): SwitchCommand {
        if (isSceneOrGroup) return scene(!device.statusOn, device)
        val hasValue = !value.isNullOrEmpty()
        // inverted devices: the "on" branch is taken when a normal switch would go off
        val sendOn = if (isInverted(kind, device.switchTypeVal)) device.statusOn else !device.statusOn
        var action: Int
        var jsonValue = 0
        if (sendOn) {
            action = DomoticzValues.Device.Switch.Action.ON
            if (hasValue) {
                action = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL
                jsonValue = SwitchCommandPlan.selectorValue(device.levelNames, value)
            }
        } else {
            action = DomoticzValues.Device.Switch.Action.OFF
            if (hasValue) action = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL
        }
        return SwitchCommand(DomoticzValues.Json.Url.Set.SWITCHES, pushOverride(device.switchTypeVal, action), jsonValue)
    }

    private fun directional(kind: TriggerKind, on: Boolean, device: TriggerDevice, isSceneOrGroup: Boolean, value: String?): SwitchCommand? {
        // a scene has no off, and sending on would activate it when leaving
        if (isSceneOrGroup) return if (!on && device.sceneType == DomoticzValues.Scene.Type.SCENE) null else scene(on, device)
        val hasValue = !value.isNullOrEmpty()
        var action: Int
        var jsonValue = 0
        if (on) {
            action = DomoticzValues.Device.Switch.Action.ON
            if (hasValue) {
                action = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL
                jsonValue = SwitchCommandPlan.selectorValue(device.levelNames, value)
            }
        } else {
            action = DomoticzValues.Device.Switch.Action.OFF
            if (hasValue) {
                action = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL
                // only switch off while the device still shows the level this trigger set
                if (device.status != value) return null
            }
        }
        if (isInverted(kind, device.switchTypeVal))
            action = if (on) DomoticzValues.Device.Switch.Action.OFF else DomoticzValues.Device.Switch.Action.ON
        return SwitchCommand(DomoticzValues.Json.Url.Set.SWITCHES, pushOverride(device.switchTypeVal, action), jsonValue)
    }

    private fun pushOverride(switchTypeVal: Int, action: Int): Int = when (switchTypeVal) {
        DomoticzValues.Device.Type.Value.PUSH_ON_BUTTON -> DomoticzValues.Device.Switch.Action.ON
        DomoticzValues.Device.Type.Value.PUSH_OFF_BUTTON -> DomoticzValues.Device.Switch.Action.OFF
        else -> action
    }

    private fun scene(on: Boolean, device: TriggerDevice): SwitchCommand {
        var action = if (on) DomoticzValues.Scene.Action.ON else DomoticzValues.Scene.Action.OFF
        if (device.sceneType == DomoticzValues.Scene.Type.SCENE) action = DomoticzValues.Scene.Action.ON
        return SwitchCommand(DomoticzValues.Json.Url.Set.SCENES, action, 0)
    }
}
