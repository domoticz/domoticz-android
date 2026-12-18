package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.color.ColorValue
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.DeviceCardActions
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks.Companion.ARG_OFF
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks.Companion.ARG_ON
import nl.hnogames.domoticz.ui.device.card.DeviceCardEvent
import nl.hnogames.domoticz.ui.device.card.DeviceCommand
import nl.hnogames.domoticz.ui.device.card.DeviceCommand.Kind
import nl.hnogames.domoticz.ui.device.card.DeviceMenuItem
import nl.hnogames.domoticz.ui.device.card.SceneCommand
import nl.hnogames.domoticz.ui.device.detail.DetailFixtures as F
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailActionsTest {
    private fun cmd(model: DeviceUiModel, intent: DetailIntent) = DetailActions.command(model, intent)

    @Test
    fun controlIntentsRouteExactlyLikeTheCard() {
        var checked = 0
        for (model in F.all()) {
            for (control in model.controls) {
                val args = when (control) {
                    is DeviceControl.Selector -> control.options.indices.toList() + (control.options.size + 3)
                    is DeviceControl.ModeSelector -> control.modes.indices.toList() + (control.modes.size + 3) + -1
                    DeviceControl.OnOff, is DeviceControl.Switch -> listOf(ARG_OFF, ARG_ON)
                    is DeviceControl.Blinds -> listOf(0, 1, 2)
                    else -> listOf(0)
                }
                for (arg in args) {
                    assertEquals(
                        "${model.family} $control $arg",
                        DeviceCardActions.route(model, DeviceCardEvent.Control(control, arg), false),
                        cmd(model, DetailIntent.Control(control, arg))
                    )
                    checked++
                }
            }
            if (model.level != null)
                for (raw in listOf(0, 40, 250))
                    assertEquals(DeviceCardActions.route(model, DeviceCardEvent.Level(raw), false), cmd(model, DetailIntent.Level(raw)))
        }
        assertEquals(true, checked > 30)
        assertEquals(DeviceCommand(Kind.SWITCH, 3, flag = true), cmd(F.toggle(), DetailIntent.Control(DeviceControl.Switch(false), ARG_ON)))
        assertEquals(DeviceCommand(Kind.DIMMER, 1, 100), cmd(F.dimmer(), DetailIntent.Level(250)))
        assertEquals(DeviceCommand.NONE, cmd(F.toggle(), DetailIntent.Level(40)))
    }

    @Test
    fun setpointIntentCarriesTheValueAndEvohomeFlag() {
        assertEquals(DeviceCommand(Kind.SETPOINT_SET, 12, flag = false, value = 21.5), cmd(F.thermostat(), DetailIntent.Setpoint(21.5)))
        assertEquals(DeviceCommand(Kind.SETPOINT_SET, 13, flag = true, value = 19.0), cmd(F.evohomeZone(), DetailIntent.Setpoint(19.0)))
        // a protected plain thermostat is editable: the fragment asks for the password
        assertEquals(DeviceCommand(Kind.SETPOINT_SET, 12, flag = false, value = 22.0), cmd(F.thermostat(protected = true), DetailIntent.Setpoint(22.0)))
        // no setpoint control, or no number
        assertEquals(DeviceCommand.NONE, cmd(F.toggle(), DetailIntent.Setpoint(21.0)))
        assertEquals(DeviceCommand.NONE, cmd(F.thermostat(), DetailIntent.Setpoint(Double.NaN)))
    }

    @Test
    fun setpointOnProtectedEvohomeIsNone() {
        assertEquals(DeviceCommand.NONE, cmd(F.evohomeZone(protected = true), DetailIntent.Setpoint(21.0)))
        assertEquals(DeviceCommand.NONE, cmd(F.evohomeZone(protected = true), DetailIntent.FollowSchedule))
    }

    @Test
    fun followScheduleOnlyForEvohomeZone() {
        assertEquals(DeviceCommand(Kind.FOLLOW_SCHEDULE, 13), cmd(F.evohomeZone(), DetailIntent.FollowSchedule))
        for (model in listOf(F.thermostat(), F.thermostat(modes = true), F.toggle(), F.sensor(), F.evohomeController()))
            assertEquals("${model.family}", DeviceCommand.NONE, cmd(model, DetailIntent.FollowSchedule))
    }

    @Test
    fun modeIntentSendsModeSetIndex() {
        val model = F.thermostat(modes = true)
        val modes = model.controls.filterIsInstance<DeviceControl.ModeSelector>().single()
        assertEquals(DeviceCommand(Kind.MODE_SET, 12, 1), cmd(model, DetailIntent.Control(modes, 1)))
        assertEquals(DeviceCommand(Kind.MODE_SET, 12, 0), cmd(model, DetailIntent.Control(modes, 0)))
        val onlyModes = F.thermostatMode()
        assertEquals(DeviceCommand(Kind.MODE_SET, 14, 1), cmd(onlyModes, DetailIntent.Control(onlyModes.controls.single(), 1)))
    }

    @Test
    fun modeOutOfRangeIsNone() {
        val model = F.thermostat(modes = true)
        val modes = model.controls.filterIsInstance<DeviceControl.ModeSelector>().single()
        assertEquals(DeviceCommand.NONE, cmd(model, DetailIntent.Control(modes, 2)))
        assertEquals(DeviceCommand.NONE, cmd(model, DetailIntent.Control(modes, -1)))
    }

    @Test
    fun favoriteFlips() {
        assertEquals(DeviceCommand(Kind.LIKE, 3, flag = true), cmd(F.toggle().copy(isFavorite = false), DetailIntent.Favorite))
        assertEquals(DeviceCommand(Kind.LIKE, 3, flag = false), cmd(F.toggle().copy(isFavorite = true), DetailIntent.Favorite))
    }

    @Test
    fun logTimersNotificationsCameraMatchTheMenu() {
        val model = F.toggle().copy(hasTimers = true, hasNotifications = true, cameraIdx = 4)
        assertEquals(DeviceCommand(Kind.LOG, 3), cmd(model, DetailIntent.Log))
        assertEquals(DeviceCommand(Kind.TIMERS, 3), cmd(model, DetailIntent.Timers))
        assertEquals(DeviceCommand(Kind.NOTIFICATIONS, 3), cmd(model, DetailIntent.Notifications))
        assertEquals(DeviceCommand(Kind.CAMERA, 3, 4), cmd(model, DetailIntent.Camera))
        val bare = model.copy(hasTimers = false, hasNotifications = false, cameraIdx = null)
        for (intent in listOf(DetailIntent.Timers, DetailIntent.Notifications, DetailIntent.Camera))
            assertEquals("$intent", DeviceCommand.NONE, cmd(bare, intent))
        // Details of the menu opens the sheet itself
        assertEquals(DeviceCommand(Kind.DETAILS, 3), DeviceCardActions.route(model, DeviceCardEvent.Menu(DeviceMenuItem.INFO), false))
        for (item in DeviceMenuItem.entries.filter { it != DeviceMenuItem.INFO }) {
            val intent = when (item) {
                DeviceMenuItem.INFO -> error("skipped")
                DeviceMenuItem.LOG -> DetailIntent.Log
                DeviceMenuItem.TIMERS -> DetailIntent.Timers
                DeviceMenuItem.NOTIFICATIONS -> DetailIntent.Notifications
                DeviceMenuItem.CAMERA -> DetailIntent.Camera
                DeviceMenuItem.FAVORITE -> DetailIntent.Favorite
            }
            assertEquals("$item", DeviceCardActions.route(model, DeviceCardEvent.Menu(item), false), cmd(model, intent))
        }
    }

    @Test
    fun editRangesSendsNothing() {
        assertEquals(DeviceCommand.NONE, cmd(F.rangeSensor(), DetailIntent.EditRanges))
        assertEquals(SceneCommand.NONE, DetailActions.sceneCommand(F.scene(), DetailIntent.EditRanges))
    }

    @Test
    fun sceneIntentsBecomeSceneCommands() {
        val scene = F.scene(timers = true)
        val group = F.group()
        assertEquals(SceneCommand(SceneCommand.Kind.SCENE_CLICK, 7, true), DetailActions.sceneCommand(scene, DetailIntent.Control(DeviceControl.Activate, ARG_ON)))
        assertEquals(SceneCommand(SceneCommand.Kind.SCENE_CLICK, 9, true), DetailActions.sceneCommand(group, DetailIntent.Control(DeviceControl.OnOff, ARG_ON)))
        assertEquals(SceneCommand(SceneCommand.Kind.SCENE_CLICK, 9, false), DetailActions.sceneCommand(group, DetailIntent.Control(DeviceControl.OnOff, ARG_OFF)))
        assertEquals(SceneCommand(SceneCommand.Kind.LOG, 7), DetailActions.sceneCommand(scene, DetailIntent.Log))
        assertEquals(SceneCommand(SceneCommand.Kind.TIMERS, 7), DetailActions.sceneCommand(scene, DetailIntent.Timers))
        assertEquals(SceneCommand(SceneCommand.Kind.LIKE, 7, true), DetailActions.sceneCommand(scene.copy(isFavorite = false), DetailIntent.Favorite))
        assertEquals(SceneCommand(SceneCommand.Kind.LIKE, 7, false), DetailActions.sceneCommand(scene.copy(isFavorite = true), DetailIntent.Favorite))
        assertEquals(SceneCommand.NONE, DetailActions.sceneCommand(F.scene(timers = false).copy(hasTimers = false), DetailIntent.Timers))
        for (intent in listOf(DetailIntent.Level(10), DetailIntent.Setpoint(20.0), DetailIntent.FollowSchedule, DetailIntent.Notifications, DetailIntent.Camera))
            assertEquals("$intent", SceneCommand.NONE, DetailActions.sceneCommand(scene, intent))
    }

    @Test
    fun oldCommandsStayEqualWithDefaultValue() {
        assertEquals(DeviceCommand(Kind.SWITCH, 3, 0, true), DeviceCommand(Kind.SWITCH, 3, flag = true))
        assertEquals(DeviceCommand(Kind.SWITCH, 3, 0, true).hashCode(), DeviceCommand(Kind.SWITCH, 3, flag = true).hashCode())
        assertEquals(true, DeviceCommand.NONE.value.isNaN())
        // the value takes part in equality
        assertEquals(false, DeviceCommand(Kind.SETPOINT_SET, 1, value = 20.0) == DeviceCommand(Kind.SETPOINT_SET, 1, value = 21.0))
    }

    @Test
    fun aColourPresetIsOnlyForALampWithASwatch() {
        val rgb = ColorValue.Rgb(0xFFFF8800.toInt())
        assertEquals(DeviceCommand(Kind.COLOR_PRESET, 1, arg = 0xFFFF8800.toInt()), cmd(F.colour(), DetailIntent.ColorPreset(rgb)))
        assertEquals(DeviceCommand(Kind.COLOR_PRESET, 1, arg = 40, flag = true), cmd(F.colour(), DetailIntent.ColorPreset(ColorValue.Kelvin(40))))
        assertEquals(DeviceCommand.NONE, cmd(F.dimmer(), DetailIntent.ColorPreset(rgb)))
        assertEquals(DeviceCommand.NONE, cmd(F.scene(), DetailIntent.ColorPreset(rgb)))
        assertEquals(SceneCommand.NONE, DetailActions.sceneCommand(F.scene(), DetailIntent.ColorPreset(rgb)))
    }
}
