package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.TapAction
import nl.hnogames.domoticzapi.DomoticzValues

/** Something that happened on a device card (scenes and groups use [SceneCardEvent]). */
sealed interface DeviceCardEvent {
    data object Body : DeviceCardEvent
    data object LongPress : DeviceCardEvent

    /** A control was used; [arg] depends on the control, see [DeviceCardActions.route]. */
    data class Control(val control: DeviceControl, val arg: Int) : DeviceCardEvent

    /** The card was dragged or stepped to [raw], on the device's own level scale. */
    data class Level(val raw: Int) : DeviceCardEvent

    data class Menu(val item: DeviceMenuItem) : DeviceCardEvent

    /** The camera snapshot area of the card was tapped. */
    data object Snapshot : DeviceCardEvent
}

/**
 * What the fragment does about an event: [Kind] maps to a switchesClickListener call.
 * - [Kind.SWITCH], [Kind.BUTTON]: [flag] is the new state (true is on).
 * - [Kind.BLIND]: [arg] is the `DomoticzValues.Device.Blind.Action`.
 * - [Kind.DIMMER]: [arg] is the level on the device scale, capped at 100.
 * - [Kind.SELECTOR]: [arg] is the value for `onSelectorChange`, the level of the option minus 10 (the fragment adds 10 back).
 * - [Kind.CAMERA]: [arg] is the camera idx. [Kind.LIKE]: [flag] is the new favourite state.
 * - [Kind.MODE]: opens the mode dialog of the device; the choice ends in `OnModeChanged`.
 * - [Kind.INFO]: opens the legacy device info dialog (the Device info row of the sheet).
 * - [Kind.DETAILS]: opens the detail sheet of the device (the Details menu item and the body of a card without an action of its own). [Kind.MENU]: opens the overflow menu, anchored at the card.
 * - [Kind.MODE_SET]: [arg] is the index of the mode to set. [Kind.SETPOINT_SET]: [value] is the setpoint and [flag] is true
 *   for an evohome zone. [Kind.FOLLOW_SCHEDULE]: an evohome zone goes back to its schedule.
 */
data class DeviceCommand(
    val kind: Kind,
    val idx: Int = 0,
    val arg: Int = 0,
    val flag: Boolean = false,
    val value: Double = Double.NaN
) {
    enum class Kind {
        NONE, SWITCH, BUTTON, BLIND, DIMMER, SELECTOR, COLOR, SECURITY, EVOHOME_STATE, INFO, LOG, TIMERS, NOTIFICATIONS, CAMERA, LIKE,
        MODE, DETAILS, MENU, MODE_SET, SETPOINT_SET, FOLLOW_SCHEDULE
    }

    companion object {
        val NONE = DeviceCommand(Kind.NONE)
    }
}

/** Routes the events of a device card to a [DeviceCommand]. Pure, so every family is tested on the JVM. */
object DeviceCardActions {
    /**
     * Highest level that is sent for a dimmer, whatever MaxDimLevel is (SwitchesAdapter.handleDimmerChange). Deliberate:
     * it matches the old adapter, so a device with MaxDimLevel above 100 is never sent more than 100. See
     * `levelIsCappedAtOneHundredAndNeverNegative`.
     */
    const val MAX_SENT_LEVEL = 100

    @JvmStatic
    @JvmOverloads
    fun route(model: DeviceUiModel, event: DeviceCardEvent, dragEnabled: Boolean, density: Density = Density.ROW): DeviceCommand {
        val idx = model.key.idx
        return when (event) {
            DeviceCardEvent.Body -> if (density == Density.TILE) tileBody(model) else body(model)
            // with drag on the card has no long-click listener and the drag keeps working; otherwise a tile opens the
            // detail sheet (which has every action of the menu) and a row the overflow menu
            DeviceCardEvent.LongPress ->
                if (dragEnabled) DeviceCommand.NONE
                else if (density == Density.TILE) DeviceCommand(DeviceCommand.Kind.DETAILS, idx)
                else DeviceCommand(DeviceCommand.Kind.MENU, idx)
            is DeviceCardEvent.Control -> control(model, event.control, event.arg)
            is DeviceCardEvent.Level ->
                if (model.level == null) DeviceCommand.NONE
                else DeviceCommand(DeviceCommand.Kind.DIMMER, idx, event.raw.coerceIn(0, MAX_SENT_LEVEL))
            is DeviceCardEvent.Menu -> menu(model, event.item)
            DeviceCardEvent.Snapshot -> model.cameraIdx?.let { DeviceCommand(DeviceCommand.Kind.CAMERA, idx, it) } ?: DeviceCommand.NONE
        }
    }

    /** What a tap on a tile does; a tile has no buttons, so only the single-action families act. */
    enum class TileTap { TOGGLE, PRESS, ACTIVATE, DETAILS }

    @JvmStatic
    fun tileTap(model: DeviceUiModel): TileTap = when (model.family) {
        DeviceFamily.TOGGLE, DeviceFamily.DIMMER, DeviceFamily.COLOR_LIGHT, DeviceFamily.GROUP -> TileTap.TOGGLE
        DeviceFamily.PUSH -> TileTap.PRESS
        DeviceFamily.SCENE -> TileTap.ACTIVATE
        else -> TileTap.DETAILS
    }

    /**
     * Tap on a tile: toggles, pushes or activates for the single-action families (a group switches to the opposite
     * of its state and a Mixed group on); every other family, an unknown device included, opens its details.
     */
    private fun tileBody(model: DeviceUiModel): DeviceCommand {
        val idx = model.key.idx
        return when (tileTap(model)) {
            TileTap.TOGGLE ->
                if (model.family == DeviceFamily.GROUP) DeviceCommand(DeviceCommand.Kind.SWITCH, idx, flag = model.isMixed || !model.isOn)
                else DeviceCommand(DeviceCommand.Kind.SWITCH, idx, flag = !model.isOn)
            TileTap.PRESS -> body(model)
            TileTap.ACTIVATE -> DeviceCommand(DeviceCommand.Kind.BUTTON, idx, flag = true)
            TileTap.DETAILS -> DeviceCommand(DeviceCommand.Kind.DETAILS, idx)
        }
    }

    private fun body(model: DeviceUiModel): DeviceCommand {
        val idx = model.key.idx
        return when (model.tap) {
            // the new state is the opposite of the current one; an open blind is "on" (a closed one is off) and closes
            TapAction.TOGGLE ->
                if (model.family == DeviceFamily.BLINDS_PERCENT) {
                    DeviceCommand(
                        DeviceCommand.Kind.BLIND, idx,
                        if (model.isOn) DomoticzValues.Device.Blind.Action.CLOSE else DomoticzValues.Device.Blind.Action.OPEN
                    )
                } else DeviceCommand(DeviceCommand.Kind.SWITCH, idx, flag = !model.isOn)
            TapAction.PRESS_ON -> DeviceCommand(DeviceCommand.Kind.BUTTON, idx, flag = true)
            TapAction.PRESS_OFF -> DeviceCommand(DeviceCommand.Kind.BUTTON, idx, flag = false)
            // the sheet families (thermostats and their modes included) open the detail sheet, which sets the setpoint
            // and the mode and has the Device info row for the old dialog
            TapAction.OPEN_SHEET -> DeviceCommand(DeviceCommand.Kind.DETAILS, idx)
            TapAction.NONE -> DeviceCommand.NONE
        }
    }

    /**
     * [arg] is [DeviceCardCallbacks.ARG_ON] or ARG_OFF for a switch, a blind action for blinds and the option index
     * for a selector.
     */
    private fun control(model: DeviceUiModel, control: DeviceControl, arg: Int): DeviceCommand {
        val idx = model.key.idx
        return when (control) {
            is DeviceControl.Switch -> DeviceCommand(DeviceCommand.Kind.SWITCH, idx, flag = arg == DeviceCardCallbacks.ARG_ON)
            // only a scene has an Activate button and only a group On and Off buttons
            DeviceControl.Activate ->
                if (model.family == DeviceFamily.SCENE) DeviceCommand(DeviceCommand.Kind.BUTTON, idx, flag = true) else DeviceCommand.NONE
            DeviceControl.OnOff ->
                if (model.family == DeviceFamily.GROUP) DeviceCommand(DeviceCommand.Kind.SWITCH, idx, flag = arg == DeviceCardCallbacks.ARG_ON)
                else DeviceCommand.NONE
            is DeviceControl.Push -> DeviceCommand(DeviceCommand.Kind.BUTTON, idx, flag = control.on)
            is DeviceControl.Blinds -> DeviceCommand(DeviceCommand.Kind.BLIND, idx, arg)
            is DeviceControl.ColorSwatch -> DeviceCommand(DeviceCommand.Kind.COLOR, idx)
            is DeviceControl.SecurityArm -> DeviceCommand(DeviceCommand.Kind.SECURITY, idx)
            is DeviceControl.EvohomeMode -> DeviceCommand(DeviceCommand.Kind.EVOHOME_STATE, idx)
            // the sheet's mode buttons: arg is the index in the modes of the control
            is DeviceControl.ModeSelector ->
                if (arg in control.modes.indices) DeviceCommand(DeviceCommand.Kind.MODE_SET, idx, arg) else DeviceCommand.NONE
            is DeviceControl.Selector -> {
                val option = control.options.getOrNull(arg)
                // Option.level is the real Domoticz level; Switches.onSelectorChange adds 10 back (setDimmerState)
                if (option == null) DeviceCommand.NONE else DeviceCommand(DeviceCommand.Kind.SELECTOR, idx, option.level - SELECTOR_OFFSET)
            }
            else -> DeviceCommand.NONE
        }
    }

    private fun menu(model: DeviceUiModel, item: DeviceMenuItem): DeviceCommand {
        val idx = model.key.idx
        return when (item) {
            DeviceMenuItem.INFO -> DeviceCommand(DeviceCommand.Kind.DETAILS, idx)
            DeviceMenuItem.LOG -> DeviceCommand(DeviceCommand.Kind.LOG, idx)
            DeviceMenuItem.TIMERS -> if (model.hasTimers) DeviceCommand(DeviceCommand.Kind.TIMERS, idx) else DeviceCommand.NONE
            DeviceMenuItem.NOTIFICATIONS ->
                if (model.hasNotifications) DeviceCommand(DeviceCommand.Kind.NOTIFICATIONS, idx) else DeviceCommand.NONE
            DeviceMenuItem.CAMERA -> model.cameraIdx?.let { DeviceCommand(DeviceCommand.Kind.CAMERA, idx, it) } ?: DeviceCommand.NONE
            DeviceMenuItem.MODE -> if (hasModes(model)) DeviceCommand(DeviceCommand.Kind.MODE, idx) else DeviceCommand.NONE
            DeviceMenuItem.FAVORITE -> DeviceCommand(DeviceCommand.Kind.LIKE, idx, flag = !model.isFavorite)
        }
    }

    /** The overflow menu of [model]: Timers, Notifications and Camera only when the device has them. */
    @JvmStatic
    fun menu(model: DeviceUiModel): List<DeviceMenuItem> = buildList {
        add(DeviceMenuItem.INFO)
        add(DeviceMenuItem.LOG)
        if (hasModes(model)) add(DeviceMenuItem.MODE)
        if (model.hasTimers) add(DeviceMenuItem.TIMERS)
        if (model.hasNotifications) add(DeviceMenuItem.NOTIFICATIONS)
        if (model.cameraIdx != null) add(DeviceMenuItem.CAMERA)
        add(DeviceMenuItem.FAVORITE)
    }

    /** A thermostat whose device reports modes: the menu has a shortcut to the mode dialog. */
    private fun hasModes(model: DeviceUiModel): Boolean =
        model.family == DeviceFamily.THERMOSTAT && model.controls.any { it is DeviceControl.ModeSelector && it.modes.isNotEmpty() }

    /** The popup rows of [menu]. */
    @JvmStatic
    fun rows(model: DeviceUiModel): List<MenuRow> = menu(model).map { DeviceMenu.row(it, model.isFavorite) }

    const val SELECTOR_OFFSET = 10
}
