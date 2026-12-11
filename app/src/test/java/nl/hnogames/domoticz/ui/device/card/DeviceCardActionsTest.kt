package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.device.TapAction
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks.Companion.ARG_OFF
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks.Companion.ARG_ON
import nl.hnogames.domoticz.ui.device.card.DeviceCommand.Kind
import nl.hnogames.domoticzapi.DomoticzValues.Device.Blind.Action
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceCardActionsTest {
    private val m = mapper()

    private fun route(model: DeviceUiModel, event: DeviceCardEvent, drag: Boolean = false) = DeviceCardActions.route(model, event, drag)

    private fun toggle(status: String = "On", idx: Int = 3) = m.fromDevice(device(idx = idx, status = status))
    private fun push(on: Boolean) = m.fromDevice(device(switchTypeVal = if (on) 9 else 10, status = "Off"))
    private fun dimmer(status: String = "On", level: Int = 40, max: Int = 100) =
        m.fromDevice(device(switchTypeVal = 7, status = status) { put("LevelInt", level); put("MaxDimLevel", max) })
    private fun colour() = m.fromDevice(device(subType = "RGB", switchTypeVal = 7) { put("LevelInt", 40); put("MaxDimLevel", 100) })
    private fun blinds(sv: Int = 3, status: String = "Closed") = m.fromDevice(device(switchTypeVal = sv, status = status))
    private fun blindsPercent(status: String) =
        m.fromDevice(device(switchTypeVal = 13, status = status) { put("LevelInt", 30); put("MaxDimLevel", 100) })
    private fun selector(names: String, hidden: Boolean, level: Int = 20) = m.fromDevice(device(switchTypeVal = 18) {
        put("LevelNames", names); put("LevelInt", level); put("LevelOffHidden", hidden)
    })
    private fun security() = m.fromDevice(
        device(type = "Security", subType = "Security Panel", switchTypeVal = 0, switchType = "Security", status = "Normal", typeImg = "security")
    )
    private fun evohome() = m.fromDevice(
        device(type = "Heating", subType = "Evohome", switchTypeVal = 0, switchType = "evohome", status = "Auto", typeImg = "override_mini")
    )
    private fun sensor() = m.fromDevice(nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor())
    private fun siren() = m.fromDevice(device(switchTypeVal = 4))

    private fun withDragBoth(model: DeviceUiModel, event: DeviceCardEvent) = listOf(route(model, event, false), route(model, event, true))

    // region body

    @Test
    fun toggleBodyFlipsTheSwitch() {
        assertEquals(DeviceCommand(Kind.SWITCH, 3, flag = false), route(toggle("On"), DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.SWITCH, 3, flag = true), route(toggle("Off"), DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.SWITCH, 1, flag = false), route(dimmer("On"), DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.SWITCH, 1, flag = true), route(colour().copy(cellState = nl.hnogames.domoticz.ui.device.CellState.OFF), DeviceCardEvent.Body))
    }

    @Test
    fun percentBlindBodyOpensAClosedBlindAndClosesAnOpenOne() {
        // an open blind is "on", a closed one is off: the tap sends the opposite
        assertEquals(DeviceCommand(Kind.BLIND, 1, Action.OPEN), route(blindsPercent("Closed"), DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.BLIND, 1, Action.CLOSE), route(blindsPercent("Open"), DeviceCardEvent.Body))
    }

    @Test
    fun pushBodyPresses() {
        assertEquals(DeviceCommand(Kind.BUTTON, 1, flag = true), route(push(true), DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.BUTTON, 1, flag = false), route(push(false), DeviceCardEvent.Body))
    }

    @Test
    fun sheetFamiliesOpenTheDetailSheetOnTap() {
        for (model in listOf(blinds(), selector("Off|A|B", false), security(), evohome(), siren())) {
            assertEquals("${model.family}", DeviceCommand(Kind.DETAILS, model.key.idx), route(model, DeviceCardEvent.Body))
        }
    }

    @Test
    fun noTapMeansNoCommand() {
        val unknown = m.fromDevice(device(switchTypeVal = 6))
        assertEquals(TapAction.NONE, unknown.tap)
        assertEquals(DeviceCommand.NONE, route(unknown, DeviceCardEvent.Body))
    }

    @Test
    fun bodyIsTheSameWithDragOnAndOff() {
        for (model in listOf(toggle(), dimmer(), colour(), push(true), blinds(), blindsPercent("Open"), security(), sensor())) {
            val (off, on) = withDragBoth(model, DeviceCardEvent.Body)
            assertEquals("${model.family}", off, on)
        }
    }

    @Test
    fun longPressOpensTheMenuOnlyWhenDragIsOff() {
        val all = listOf(toggle(), dimmer(), colour(), push(true), blinds(), blindsPercent("Open"), selector("Off|A", false), security(), evohome(), sensor())
        for (model in all) {
            assertEquals("${model.family}", DeviceCommand(Kind.MENU, model.key.idx), route(model, DeviceCardEvent.LongPress, false))
            assertEquals("${model.family}", DeviceCommand.NONE, route(model, DeviceCardEvent.LongPress, true))
            assertEquals("${model.family}", DeviceMenuItem.INFO, DeviceCardActions.menu(model).first())
        }
    }

    // endregion

    // region controls

    @Test
    fun switchControl() {
        val ctl = DeviceControl.Switch(false)
        assertEquals(DeviceCommand(Kind.SWITCH, 3, flag = true), route(toggle(), DeviceCardEvent.Control(ctl, ARG_ON)))
        assertEquals(DeviceCommand(Kind.SWITCH, 3, flag = false), route(toggle(), DeviceCardEvent.Control(ctl, ARG_OFF)))
    }

    @Test
    fun pushControlSendsItsOwnDirection() {
        assertEquals(DeviceCommand(Kind.BUTTON, 1, flag = true), route(push(true), DeviceCardEvent.Control(DeviceControl.Push(true), 0)))
        assertEquals(DeviceCommand(Kind.BUTTON, 1, flag = false), route(push(false), DeviceCardEvent.Control(DeviceControl.Push(false), 0)))
    }

    @Test
    fun blindsControlPassesTheAction() {
        for (a in listOf(Action.OPEN, Action.STOP, Action.CLOSE)) {
            assertEquals(DeviceCommand(Kind.BLIND, 1, a), route(blinds(), DeviceCardEvent.Control(DeviceControl.Blinds(true), a)))
        }
    }

    @Test
    fun colourSecurityAndEvohomeControls() {
        assertEquals(DeviceCommand(Kind.COLOR, 1), route(colour(), DeviceCardEvent.Control(DeviceControl.ColorSwatch(null), 0)))
        assertEquals(DeviceCommand(Kind.SECURITY, 1), route(security(), DeviceCardEvent.Control(DeviceControl.SecurityArm(false), 0)))
        assertEquals(DeviceCommand(Kind.EVOHOME_STATE, 1), route(evohome(), DeviceCardEvent.Control(DeviceControl.EvohomeMode("Auto"), 0)))
    }

    @Test
    fun controlsNotHandledYetDoNothing() {
        val ignored = listOf(
            DeviceControl.Activate, DeviceControl.OnOff, DeviceControl.Setpoint(20.0, 0.5, null, null, null),
            DeviceControl.ModeSelector(listOf("A"), 0)
        )
        for (c in ignored) assertEquals("$c", DeviceCommand.NONE, route(toggle(), DeviceCardEvent.Control(c, ARG_ON)))
    }

    @Test
    fun everyFamilyIgnoresTheControlsOfOthers() {
        // a Switch event on a model of any family is routed by control type, not family; the card only sends what it renders
        for (model in listOf(sensor(), siren())) {
            assertEquals(DeviceCommand.NONE, route(model, DeviceCardEvent.Control(DeviceControl.Activate, ARG_ON)))
        }
    }

    // endregion

    // region level

    @Test
    fun levelIsSentOnTheDeviceScale() {
        assertEquals(DeviceCommand(Kind.DIMMER, 1, 7), route(dimmer(max = 15), DeviceCardEvent.Level(7)))
        assertEquals(DeviceCommand(Kind.DIMMER, 1, 0), route(dimmer(), DeviceCardEvent.Level(0)))
        assertEquals(DeviceCommand(Kind.DIMMER, 1, 55), route(colour(), DeviceCardEvent.Level(55)))
        assertEquals(DeviceCommand(Kind.DIMMER, 1, 30), route(blindsPercent("Open"), DeviceCardEvent.Level(30)))
    }

    @Test
    fun levelIsCappedAtOneHundredAndNeverNegative() {
        assertEquals(100, route(dimmer(), DeviceCardEvent.Level(140)).arg)
        assertEquals(0, route(dimmer(), DeviceCardEvent.Level(-3)).arg)
    }

    @Test
    fun levelWithoutALevelDoesNothing() {
        for (model in listOf(toggle(), push(true), blinds(), security(), sensor())) {
            assertEquals("${model.family}", DeviceCommand.NONE, route(model, DeviceCardEvent.Level(50)))
        }
    }

    @Test
    fun levelIsTheSameWithDragOnAndOff() {
        val (off, on) = withDragBoth(dimmer(), DeviceCardEvent.Level(40))
        assertEquals(off, on)
    }

    // endregion

    // region selector

    private fun pick(model: DeviceUiModel, index: Int) =
        route(model, DeviceCardEvent.Control(model.controls.single(), index))

    @Test
    fun selectorSendsTheOptionLevelMinusTen() {
        // Off shown: option i has level i*10, the fragment gets i*10-10 and adds 10 back (Switches.java setDimmerState)
        val shown = selector("Off|Low|Mid|High", hidden = false)
        assertEquals(listOf(0, 10, 20, 30), (shown.controls.single() as DeviceControl.Selector).options.map { it.level })
        assertEquals(DeviceCommand(Kind.SELECTOR, 1, -10), pick(shown, 0))
        assertEquals(DeviceCommand(Kind.SELECTOR, 1, 0), pick(shown, 1))
        assertEquals(DeviceCommand(Kind.SELECTOR, 1, 20), pick(shown, 3))
    }

    @Test
    fun selectorWithHiddenOffKeepsTheRealLevels() {
        // Off hidden: option i is list index i+1, level (i+1)*10; the adapter sent i*10 for the same pick
        val hidden = selector("Off|Low|Mid|High", hidden = true)
        assertEquals(listOf(10, 20, 30), (hidden.controls.single() as DeviceControl.Selector).options.map { it.level })
        assertEquals(DeviceCommand(Kind.SELECTOR, 1, 0), pick(hidden, 0))
        assertEquals(DeviceCommand(Kind.SELECTOR, 1, 10), pick(hidden, 1))
        assertEquals(DeviceCommand(Kind.SELECTOR, 1, 20), pick(hidden, 2))
    }

    @Test
    fun selectorValueIsTheSameForBothStyles() {
        for (style in DeviceControl.Selector.Style.values()) {
            val s = selector("Off|Low|Mid", hidden = false).let { model ->
                val c = model.controls.single() as DeviceControl.Selector
                model.copy(controls = listOf(c.copy(style = style)))
            }
            assertEquals("$style", DeviceCommand(Kind.SELECTOR, 1, 10), pick(s, 2))
        }
    }

    @Test
    fun selectorWithNoSelectionStillSendsThePickedOption() {
        val s = selector("Off|Low|Mid|High", hidden = true, level = 0)
        assertEquals(null, (s.controls.single() as DeviceControl.Selector).selectedIndex)
        assertEquals(DeviceCommand(Kind.SELECTOR, 1, 0), pick(s, 0))
    }

    @Test
    fun selectorOutOfRangeDoesNothing() {
        val s = selector("Off|Low", hidden = false)
        assertEquals(DeviceCommand.NONE, pick(s, 2))
        assertEquals(DeviceCommand.NONE, pick(s, -1))
    }

    // endregion

    // region menu

    private fun items(model: DeviceUiModel) = DeviceCardActions.menu(model)

    @Test
    fun menuAlwaysHasInfoLogAndFavorite() {
        val bare = sensor().copy(hasTimers = false, hasNotifications = false, cameraIdx = null)
        assertEquals(listOf(DeviceMenuItem.INFO, DeviceMenuItem.LOG, DeviceMenuItem.FAVORITE), items(bare))
    }

    @Test
    fun menuItemsAppearOnlyWhenTheDeviceHasThem() {
        val base = toggle().copy(hasTimers = false, hasNotifications = false, cameraIdx = null)
        assertEquals(
            listOf(DeviceMenuItem.INFO, DeviceMenuItem.LOG, DeviceMenuItem.TIMERS, DeviceMenuItem.FAVORITE),
            items(base.copy(hasTimers = true))
        )
        assertEquals(
            listOf(DeviceMenuItem.INFO, DeviceMenuItem.LOG, DeviceMenuItem.NOTIFICATIONS, DeviceMenuItem.FAVORITE),
            items(base.copy(hasNotifications = true))
        )
        assertEquals(
            listOf(DeviceMenuItem.INFO, DeviceMenuItem.LOG, DeviceMenuItem.CAMERA, DeviceMenuItem.FAVORITE),
            items(base.copy(cameraIdx = 0))
        )
        assertEquals(
            listOf(
                DeviceMenuItem.INFO, DeviceMenuItem.LOG, DeviceMenuItem.TIMERS, DeviceMenuItem.NOTIFICATIONS,
                DeviceMenuItem.CAMERA, DeviceMenuItem.FAVORITE
            ),
            items(base.copy(hasTimers = true, hasNotifications = true, cameraIdx = 5))
        )
    }

    @Test
    fun menuItemsRoute() {
        val full = toggle().copy(hasTimers = true, hasNotifications = true, cameraIdx = 5, isFavorite = false)
        fun menu(i: DeviceMenuItem) = route(full, DeviceCardEvent.Menu(i))
        // the Details item opens the sheet; the sheet's Device info row opens the old dialog
        assertEquals(DeviceCommand(Kind.DETAILS, 3), menu(DeviceMenuItem.INFO))
        assertEquals(DeviceCommand(Kind.LOG, 3), menu(DeviceMenuItem.LOG))
        assertEquals(DeviceCommand(Kind.TIMERS, 3), menu(DeviceMenuItem.TIMERS))
        assertEquals(DeviceCommand(Kind.NOTIFICATIONS, 3), menu(DeviceMenuItem.NOTIFICATIONS))
        assertEquals(DeviceCommand(Kind.CAMERA, 3, 5), menu(DeviceMenuItem.CAMERA))
        assertEquals(DeviceCommand(Kind.LIKE, 3, flag = true), menu(DeviceMenuItem.FAVORITE))
        assertEquals(DeviceCommand(Kind.LIKE, 3, flag = false), route(full.copy(isFavorite = true), DeviceCardEvent.Menu(DeviceMenuItem.FAVORITE)))
    }

    @Test
    fun menuItemsTheDeviceLacksDoNothing() {
        val bare = toggle().copy(hasTimers = false, hasNotifications = false, cameraIdx = null)
        for (i in listOf(DeviceMenuItem.TIMERS, DeviceMenuItem.NOTIFICATIONS, DeviceMenuItem.CAMERA)) {
            assertEquals("$i", DeviceCommand.NONE, route(bare, DeviceCardEvent.Menu(i)))
        }
    }

    @Test
    fun snapshotTapRoutesToTheCameraOfTheDevice() {
        val model = toggle().copy(cameraIdx = 5)
        assertEquals(DeviceCommand(Kind.CAMERA, 3, 5), route(model, DeviceCardEvent.Snapshot))
        assertEquals(DeviceCommand(Kind.CAMERA, 3, 0), route(model.copy(cameraIdx = 0), DeviceCardEvent.Snapshot))
    }

    @Test
    fun snapshotTapWithoutACameraDoesNothing() {
        assertEquals(DeviceCommand.NONE, route(toggle().copy(cameraIdx = null), DeviceCardEvent.Snapshot))
    }

    @Test
    fun cameraIdxZeroIsACamera() {
        val model = mapper(MapperConfig(showCameras = true)).fromDevice(device { put("UsedByCamera", true); put("CameraIdx", "0") })
        assertEquals(DeviceCommand(Kind.CAMERA, model.key.idx, 0), route(model, DeviceCardEvent.Menu(DeviceMenuItem.CAMERA)))
        assert(DeviceMenuItem.CAMERA in items(model))
    }

    @Test
    fun rowsFollowTheMenu() {
        val model = toggle().copy(hasNotifications = true, isFavorite = true, cameraIdx = null, hasTimers = false)
        val rows = DeviceCardActions.rows(model)
        assertEquals(items(model), rows.map { it.item })
        assertEquals(R.string.button_status_notifications, rows.first { it.item == DeviceMenuItem.NOTIFICATIONS }.label)
        val fav = rows.last()
        assertEquals(R.string.remove_from_dashboard, fav.label)
        assertEquals(true, fav.highlighted)
        assertEquals(false, rows.first().highlighted)
    }

    // endregion

    @Test
    fun everyFamilyHasABodyCommandConsistentWithItsTap() {
        // the family x event matrix: a body event never produces a kind that its tap action does not allow
        val models = listOf(toggle(), dimmer(), colour(), push(true), push(false), blinds(), blindsPercent("Open"), selector("Off|A", false), security(), evohome(), sensor(), siren())
        val seen = models.map { it.family }.toSet()
        assertEquals(true, seen.containsAll(listOf(
            DeviceFamily.TOGGLE, DeviceFamily.DIMMER, DeviceFamily.COLOR_LIGHT, DeviceFamily.PUSH, DeviceFamily.BLINDS,
            DeviceFamily.BLINDS_PERCENT, DeviceFamily.SELECTOR, DeviceFamily.SECURITY, DeviceFamily.EVOHOME_CONTROLLER
        )))
        for (model in models) {
            val kind = route(model, DeviceCardEvent.Body).kind
            val allowed = when (model.tap) {
                TapAction.TOGGLE -> setOf(Kind.SWITCH, Kind.BLIND)
                TapAction.PRESS_ON, TapAction.PRESS_OFF -> setOf(Kind.BUTTON)
                TapAction.OPEN_SHEET -> setOf(Kind.DETAILS)
                TapAction.NONE -> setOf(Kind.NONE)
            }
            assertEquals("${model.family}", true, kind in allowed)
        }
    }

    // region thermostats, scenes and groups

    private fun thermostat(protected: Boolean = false) = m.fromDevice(
        nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor(type = "Thermostat", subType = "SetPoint", data = "21.0", idx = 12) {
            put("SetPoint", "21.0"); put("Protected", protected)
        }
    )
    private fun evohomeZone(protected: Boolean = false) = m.fromDevice(
        nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor(type = "Heating", subType = "Zone", data = "20.5 C, 21.0", typeImg = "override_mini", idx = 13) {
            put("Temp", 20.5); put("SetPoint", "21.0"); put("HardwareName", "evohome"); put("Status", "TemporaryOverride"); put("Protected", protected)
        }
    )
    private fun thermostatMode() = m.fromDevice(
        nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor(type = "General", subType = "Thermostat Mode", data = "Heat", idx = 14) {
            put("Modes", "0;Off;1;Heat;"); put("Mode", 1)
        }
    )
    private fun sceneDevice() = m.fromDevice(device(type = "Scene", subType = "Scene", switchType = null, status = "Off", data = "Activate", idx = 8))
    private fun groupDevice() = m.fromDevice(device(type = "Group", subType = "Group", switchType = null, status = "On", data = "On", idx = 9))

    @Test
    fun thermostatBodyOpensTheDetailSheet() {
        assertEquals(DeviceCommand(Kind.DETAILS, 12), route(thermostat(), DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.DETAILS, 12), DeviceCardActions.route(thermostat(), DeviceCardEvent.Body, false, Density.TILE))
    }

    @Test
    fun evohomeZoneBodyOpensTheDetailSheet() {
        assertEquals(DeviceCommand(Kind.DETAILS, 13), route(evohomeZone(), DeviceCardEvent.Body))
    }

    @Test
    fun theEvohomeFlagComesFromTheHardwareNotFromTheZoneState() {
        assertEquals(true, evohomeZone().isEvohomeZone)
        assertEquals(false, thermostat().isEvohomeZone)
        // a zone whose server status is missing is still an evohome zone
        assertEquals(true, evohomeZone().copy(evohomeZoneState = null).isEvohomeZone)
    }

    private fun thermostatWithModes() = m.fromDevice(
        nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor(type = "Thermostat", subType = "SetPoint", data = "21.0", idx = 12) {
            put("SetPoint", "21.0"); put("Modes", "0;Off;1;Heat;"); put("Mode", 1)
        }
    )

    @Test
    fun aThermostatWithModesHasAModeMenuItemThatOpensTheModeDialog() {
        val model = thermostatWithModes()
        assertEquals(DeviceFamily.THERMOSTAT, model.family)
        assertEquals(true, DeviceMenuItem.MODE in items(model))
        assertEquals(DeviceMenuItem.MODE, DeviceCardActions.rows(model).first { it.item == DeviceMenuItem.MODE }.item)
        assertEquals(DeviceCommand(Kind.MODE, 12), route(model, DeviceCardEvent.Menu(DeviceMenuItem.MODE)))
        // the body opens the detail sheet, which has the mode selector
        assertEquals(DeviceCommand(Kind.DETAILS, 12), route(model, DeviceCardEvent.Body))
    }

    @Test
    fun theModeMenuItemIsOnlyForAThermostatWithModes() {
        for (model in listOf(thermostat(), evohomeZone(), toggle(), thermostatMode())) {
            assertEquals("${model.family}", false, DeviceMenuItem.MODE in items(model))
            assertEquals(DeviceCommand.NONE, route(model, DeviceCardEvent.Menu(DeviceMenuItem.MODE)))
        }
    }

    @Test
    fun aProtectedThermostatBodyOpensTheDetailSheetToo() {
        // the sheet decides what a protected thermostat may do (Set button with password, or read-only for evohome)
        assertEquals(DeviceCommand(Kind.DETAILS, 12), route(thermostat(protected = true), DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.DETAILS, 13), route(evohomeZone(protected = true), DeviceCardEvent.Body))
    }

    @Test
    fun thermostatLongPressOpensTheMenuAndDetailsIsItsFirstItem() {
        assertEquals(DeviceCommand(Kind.MENU, 12), route(thermostat(), DeviceCardEvent.LongPress))
        assertEquals(DeviceMenuItem.INFO, DeviceCardActions.menu(thermostat()).first())
        assertEquals(DeviceCommand(Kind.DETAILS, 12), route(thermostat(), DeviceCardEvent.Menu(DeviceMenuItem.INFO)))
    }

    @Test
    fun thermostatModeBodyOpensTheDetailSheet() {
        assertEquals(DeviceCommand(Kind.DETAILS, 14), route(thermostatMode(), DeviceCardEvent.Body))
    }

    @Test
    fun sceneBodyAndActivateActivateTheScene() {
        assertEquals(DeviceCommand(Kind.BUTTON, 8, flag = true), route(sceneDevice(), DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.BUTTON, 8, flag = true), route(sceneDevice(), DeviceCardEvent.Control(DeviceControl.Activate, 0)))
    }

    @Test
    fun groupOnOffSwitchesAndTheBodyOpensTheDetailSheet() {
        assertEquals(DeviceCommand(Kind.SWITCH, 9, flag = true), route(groupDevice(), DeviceCardEvent.Control(DeviceControl.OnOff, ARG_ON)))
        assertEquals(DeviceCommand(Kind.SWITCH, 9, flag = false), route(groupDevice(), DeviceCardEvent.Control(DeviceControl.OnOff, ARG_OFF)))
        assertEquals(DeviceCommand(Kind.DETAILS, 9), route(groupDevice(), DeviceCardEvent.Body))
    }

    @Test
    fun longPressWhileDraggingDoesNothing() {
        for (model in listOf(thermostat(), thermostatMode(), sceneDevice(), groupDevice(), toggle()))
            assertEquals("${model.family}", DeviceCommand.NONE, route(model, DeviceCardEvent.LongPress, drag = true))
    }

    // endregion

    // region tile density

    private fun tile(model: DeviceUiModel, event: DeviceCardEvent, drag: Boolean = false) =
        DeviceCardActions.route(model, event, drag, Density.TILE)

    private fun mixedGroup() = m.fromDevice(device(type = "Group", subType = "Group", switchType = null, status = "Mixed", data = "Mixed", idx = 9))

    @Test
    fun tileLongPressOpensDetails() {
        for (model in listOf(toggle(), dimmer(), thermostat(), groupDevice(), sensor()))
            assertEquals("${model.family}", DeviceCommand(Kind.DETAILS, model.key.idx), tile(model, DeviceCardEvent.LongPress))
    }

    @Test
    fun longPressOpensTheMenuOnARowAndDetailsOnATile() {
        for (model in listOf(toggle(), dimmer(), thermostat(), groupDevice(), sensor())) {
            assertEquals("${model.family}", DeviceCommand(Kind.MENU, model.key.idx), route(model, DeviceCardEvent.LongPress))
            assertEquals("${model.family}", DeviceCommand(Kind.DETAILS, model.key.idx), tile(model, DeviceCardEvent.LongPress))
        }
    }

    @Test
    fun tileLongPressWhileDraggingDoesNothing() {
        for (model in listOf(toggle(), thermostat(), groupDevice()))
            assertEquals("${model.family}", DeviceCommand.NONE, tile(model, DeviceCardEvent.LongPress, drag = true))
    }

    @Test
    fun tilePercentBlindTapOpensDetails() {
        assertEquals(DeviceCommand(Kind.DETAILS, 1), tile(blindsPercent("Open"), DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.DETAILS, 1), tile(blindsPercent("Closed"), DeviceCardEvent.Body))
    }

    @Test
    fun rowPercentBlindTapStillToggles() {
        assertEquals(DeviceCommand(Kind.BLIND, 1, Action.CLOSE), route(blindsPercent("Open"), DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.BLIND, 1, Action.OPEN), route(blindsPercent("Closed"), DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.BLIND, 1, Action.OPEN), DeviceCardActions.route(blindsPercent("Closed"), DeviceCardEvent.Body, false, Density.ROW))
    }

    @Test
    fun tileGroupTapSwitchesToOpposite() {
        assertEquals(DeviceCommand(Kind.SWITCH, 9, flag = false), tile(groupDevice(), DeviceCardEvent.Body))
        val off = groupDevice().copy(cellState = nl.hnogames.domoticz.ui.device.CellState.OFF, isMixed = false)
        assertEquals(DeviceCommand(Kind.SWITCH, 9, flag = true), tile(off, DeviceCardEvent.Body))
        // a row opens the detail sheet
        assertEquals(DeviceCommand(Kind.DETAILS, 9), route(groupDevice(), DeviceCardEvent.Body))
    }

    @Test
    fun tileMixedGroupTapSwitchesOn() {
        assertEquals(true, mixedGroup().isMixed)
        assertEquals(DeviceCommand(Kind.SWITCH, 9, flag = true), tile(mixedGroup(), DeviceCardEvent.Body))
    }

    @Test
    fun tileTapTable() {
        val details = Kind.DETAILS
        val cases = listOf(
            "toggle" to (toggle("On") to DeviceCommand(Kind.SWITCH, 3, flag = false)),
            "toggle off" to (toggle("Off") to DeviceCommand(Kind.SWITCH, 3, flag = true)),
            "dimmer" to (dimmer("On") to DeviceCommand(Kind.SWITCH, 1, flag = false)),
            "colour" to (colour().copy(cellState = nl.hnogames.domoticz.ui.device.CellState.OFF) to DeviceCommand(Kind.SWITCH, 1, flag = true)),
            "group" to (groupDevice() to DeviceCommand(Kind.SWITCH, 9, flag = false)),
            "mixed group" to (mixedGroup() to DeviceCommand(Kind.SWITCH, 9, flag = true)),
            "push on" to (push(true) to DeviceCommand(Kind.BUTTON, 1, flag = true)),
            "push off" to (push(false) to DeviceCommand(Kind.BUTTON, 1, flag = false)),
            "scene" to (sceneDevice() to DeviceCommand(Kind.BUTTON, 8, flag = true)),
            "blinds" to (blinds() to DeviceCommand(details, 1)),
            "percent blind" to (blindsPercent("Open") to DeviceCommand(details, 1)),
            "selector" to (selector("Off|A", false) to DeviceCommand(details, 1)),
            "thermostat" to (thermostat() to DeviceCommand(details, 12)),
            "thermostat mode" to (thermostatMode() to DeviceCommand(details, 14)),
            "security" to (security() to DeviceCommand(details, 1)),
            "evohome" to (evohome() to DeviceCommand(details, 1)),
            "sensor" to (sensor() to DeviceCommand(details, 1)),
            "siren" to (siren() to DeviceCommand(details, 1)),
        )
        for ((name, pair) in cases) assertEquals(name, pair.second, tile(pair.first, DeviceCardEvent.Body))
    }

    @Test
    fun tileTapOfAnUnknownDeviceOpensDetails() {
        val unknown = m.fromDevice(device(switchTypeVal = 6, status = "Open", idx = 21))
        assertEquals(DeviceFamily.UNKNOWN, unknown.family)
        assertEquals(DeviceCommand.NONE, route(unknown, DeviceCardEvent.Body))
        assertEquals(DeviceCommand(Kind.DETAILS, 21), tile(unknown, DeviceCardEvent.Body))
    }

    @Test
    fun tileTapKinds() {
                assertEquals(DeviceCardActions.TileTap.TOGGLE, DeviceCardActions.tileTap(toggle()))
        assertEquals(DeviceCardActions.TileTap.TOGGLE, DeviceCardActions.tileTap(dimmer()))
        assertEquals(DeviceCardActions.TileTap.TOGGLE, DeviceCardActions.tileTap(groupDevice()))
        assertEquals(DeviceCardActions.TileTap.PRESS, DeviceCardActions.tileTap(push(true)))
        assertEquals(DeviceCardActions.TileTap.ACTIVATE, DeviceCardActions.tileTap(sceneDevice()))
        assertEquals(DeviceCardActions.TileTap.DETAILS, DeviceCardActions.tileTap(sensor()))
    }

    @Test
    fun tileBodyOfOtherFamiliesIsTheRowBody() {
        for (model in listOf(toggle(), dimmer(), push(true), blinds(), selector("Off|A", false), thermostat(), sceneDevice()))
            assertEquals("${model.family}", route(model, DeviceCardEvent.Body), tile(model, DeviceCardEvent.Body))
    }

    @Test
    fun modeSelectorControlSendsModeSet() {
        val control = DeviceControl.ModeSelector(listOf("Off", "Heat"), 1)
        assertEquals(DeviceCommand(Kind.MODE_SET, 12, 0), route(thermostatWithModes(), DeviceCardEvent.Control(control, 0)))
        assertEquals(DeviceCommand(Kind.MODE_SET, 12, 1), route(thermostatWithModes(), DeviceCardEvent.Control(control, 1)))
        assertEquals(DeviceCommand.NONE, route(thermostatWithModes(), DeviceCardEvent.Control(control, 2)))
        assertEquals(DeviceCommand.NONE, route(thermostatWithModes(), DeviceCardEvent.Control(control, -1)))
    }

    @Test
    fun theNewFieldsDefaultSoOldCommandsStayEqual() {
        assertEquals(DeviceCommand(Kind.SWITCH, 3, 0, false), DeviceCommand(Kind.SWITCH, 3, flag = false, value = Double.NaN))
        assertEquals(true, DeviceCommand(Kind.NONE).value.isNaN())
    }

    // endregion
}
