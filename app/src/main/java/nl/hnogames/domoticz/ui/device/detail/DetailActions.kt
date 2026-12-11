package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.Density
import nl.hnogames.domoticz.ui.device.card.DeviceCardActions
import nl.hnogames.domoticz.ui.device.card.DeviceCardEvent
import nl.hnogames.domoticz.ui.device.card.DeviceCommand
import nl.hnogames.domoticz.ui.device.card.DeviceMenuItem
import nl.hnogames.domoticz.ui.device.card.SceneCardActions
import nl.hnogames.domoticz.ui.device.card.SceneCardEvent
import nl.hnogames.domoticz.ui.device.card.SceneCommand
import nl.hnogames.domoticz.ui.device.card.SceneMenuItem

/** Something the user did in the detail sheet. */
sealed interface DetailIntent {
    /** A control of [DetailLayout.controls] or the mode selector was used; [arg] is the same as in [DeviceCardEvent.Control]. */
    data class Control(val control: DeviceControl, val arg: Int = 0) : DetailIntent

    /** The level slider was set to [raw], on the device's own scale. */
    data class Level(val raw: Int) : DetailIntent

    /** A new setpoint [value]. */
    data class Setpoint(val value: Double) : DetailIntent

    /** An evohome zone goes back to its schedule. */
    data object FollowSchedule : DetailIntent

    /** Toggles the favourite flag. */
    data object Favorite : DetailIntent

    data object Log : DetailIntent
    data object Timers : DetailIntent
    data object Notifications : DetailIntent
    data object Camera : DetailIntent
    data object Info : DetailIntent
}

/**
 * Turns what happened in the detail sheet into the command the card would have produced, so the sheet and the card
 * cannot drift: controls and levels go through [DeviceCardActions.route] as a row. Pure, tested on the JVM.
 */
object DetailActions {
    /** The command for a device (also a group of a device page); [DeviceCommand.NONE] when the sheet may not do this. */
    @JvmStatic
    fun command(model: DeviceUiModel, intent: DetailIntent): DeviceCommand {
        val idx = model.key.idx
        return when (intent) {
            is DetailIntent.Control -> DeviceCardActions.route(model, DeviceCardEvent.Control(intent.control, intent.arg), false, Density.ROW)
            is DetailIntent.Level -> DeviceCardActions.route(model, DeviceCardEvent.Level(intent.raw), false, Density.ROW)
            is DetailIntent.Setpoint ->
                if (hasSetpoint(model) && !intent.value.isNaN() && editable(model))
                    DeviceCommand(DeviceCommand.Kind.SETPOINT_SET, idx, flag = model.isEvohomeZone, value = intent.value)
                else DeviceCommand.NONE
            DetailIntent.FollowSchedule ->
                if (model.isEvohomeZone && hasSetpoint(model) && editable(model)) DeviceCommand(DeviceCommand.Kind.FOLLOW_SCHEDULE, idx)
                else DeviceCommand.NONE
            DetailIntent.Favorite -> menu(model, DeviceMenuItem.FAVORITE)
            DetailIntent.Log -> menu(model, DeviceMenuItem.LOG)
            DetailIntent.Timers -> menu(model, DeviceMenuItem.TIMERS)
            DetailIntent.Notifications -> menu(model, DeviceMenuItem.NOTIFICATIONS)
            DetailIntent.Camera -> menu(model, DeviceMenuItem.CAMERA)
            // the Device info row opens the old dialog: the Details menu item of the card would open this sheet again
            DetailIntent.Info -> DeviceCommand(DeviceCommand.Kind.INFO, idx)
        }
    }

    /** The command for a scene of the Scenes page; a scene has no level, setpoint, notifications or camera. */
    @JvmStatic
    fun sceneCommand(model: DeviceUiModel, intent: DetailIntent): SceneCommand = when (intent) {
        is DetailIntent.Control -> SceneCardActions.route(model, SceneCardEvent.Control(intent.control, intent.arg), false, Density.ROW)
        DetailIntent.Favorite -> sceneMenu(model, SceneMenuItem.FAVORITE)
        DetailIntent.Log -> sceneMenu(model, SceneMenuItem.LOG)
        DetailIntent.Timers -> sceneMenu(model, SceneMenuItem.TIMERS)
        DetailIntent.Info -> SceneCommand(SceneCommand.Kind.INFO, model.key.idx)
        is DetailIntent.Level, is DetailIntent.Setpoint, DetailIntent.FollowSchedule, DetailIntent.Notifications, DetailIntent.Camera ->
            SceneCommand.NONE
    }

    private fun menu(model: DeviceUiModel, item: DeviceMenuItem) =
        DeviceCardActions.route(model, DeviceCardEvent.Menu(item), false, Density.ROW)

    private fun sceneMenu(model: DeviceUiModel, item: SceneMenuItem) =
        SceneCardActions.route(model, SceneCardEvent.Menu(item), false, Density.ROW)

    private fun hasSetpoint(model: DeviceUiModel) = model.controls.any { it is DeviceControl.Setpoint }

    /** A protected evohome zone is read-only in the sheet; a protected plain thermostat asks for its password per send. */
    private fun editable(model: DeviceUiModel) = !(model.isProtected && model.isEvohomeZone)
}
