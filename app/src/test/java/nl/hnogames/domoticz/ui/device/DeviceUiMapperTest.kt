package nl.hnogames.domoticz.ui.device

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceFixtures.scene
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.DomoticzIcons
import org.json.JSONObject
import nl.hnogames.domoticzapi.R as ApiR
import nl.hnogames.domoticz.ui.device.card.TileSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceUiMapperTest {
    private val m = mapper()

    private fun map(sv: Int, subType: String = "Switch", status: String = "On", extra: org.json.JSONObject.() -> Unit = {}) =
        m.fromDevice(device(subType = subType, switchTypeVal = sv, status = status, extra = extra))

    @Test
    fun aSwitchOfAPhoneSensorIsNotALight() {
        val d = map(0) { put("HardwareName", "Phone sensors: Pixel [abc123]") }
        assertEquals(DeviceCategory.SWITCH, d.category)
        assertEquals(DeviceCategory.LIGHT, map(0) { put("HardwareName", "Dummy") }.category)
    }

    @Test
    fun switchedOnDeviceShowsTheNewStatusTextWhenMappedAgain() {
        val d = device(status = "On")
        d.setSwitchedOn(false)
        assertEquals(UiText.Raw("Off"), m.fromDevice(d).status)
        d.setSwitchedOn(true)
        assertEquals(UiText.Raw("On"), m.fromDevice(d).status)
    }

    @Test
    fun switchedOnBlindPercentShowsOpenOrClosedAndKeepsItsState() {
        val d = device(switchTypeVal = 13, status = "Open", data = "Open")
        d.setSwitchedOn(false)
        assertEquals(UiText.Raw("Closed"), m.fromDevice(d).status)
        assertFalse(d.statusBoolean)
        d.setSwitchedOn(true)
        assertEquals(UiText.Raw("Open"), m.fromDevice(d).status)
        assertTrue(d.statusBoolean)
    }

    @Test
    fun switchedOnDoorLockShowsLockedOrUnlockedAndKeepsItsState() {
        val d = device(switchTypeVal = 19, status = "Locked", data = "Locked")
        d.setSwitchedOn(false)
        assertEquals(UiText.Raw("Unlocked"), m.fromDevice(d).status)
        assertFalse(d.statusBoolean)
        d.setSwitchedOn(true)
        assertEquals(UiText.Raw("Locked"), m.fromDevice(d).status)
        assertTrue(d.statusBoolean)
    }

    @Test
    fun switchedOnSceneKeepsItsData() {
        val d = device(type = "Scene", subType = "Scene", switchTypeVal = 0, status = "Off", data = "Scene")
        d.setSwitchedOn(true)
        assertEquals("Scene", d.data)
        assertEquals("On", d.status)
    }

    // region family and tap per switch type

    @Test
    fun familyAndTapPerSwitchTypeVal() {
        data class Row(val sv: Int, val family: DeviceFamily, val tap: TapAction)
        val rows = listOf(
            Row(0, DeviceFamily.TOGGLE, TapAction.TOGGLE),
            Row(17, DeviceFamily.TOGGLE, TapAction.TOGGLE),
            Row(19, DeviceFamily.TOGGLE, TapAction.TOGGLE),
            Row(20, DeviceFamily.TOGGLE, TapAction.TOGGLE),
            Row(4, DeviceFamily.BINARY_SENSOR, TapAction.OPEN_SHEET),
            Row(1, DeviceFamily.BINARY_SENSOR, TapAction.OPEN_SHEET),
            Row(2, DeviceFamily.BINARY_SENSOR, TapAction.OPEN_SHEET),
            Row(5, DeviceFamily.BINARY_SENSOR, TapAction.OPEN_SHEET),
            Row(8, DeviceFamily.BINARY_SENSOR, TapAction.OPEN_SHEET),
            Row(11, DeviceFamily.BINARY_SENSOR, TapAction.OPEN_SHEET),
            Row(12, DeviceFamily.BINARY_SENSOR, TapAction.OPEN_SHEET),
            Row(9, DeviceFamily.PUSH, TapAction.PRESS_ON),
            Row(10, DeviceFamily.PUSH, TapAction.PRESS_OFF),
            Row(7, DeviceFamily.DIMMER, TapAction.TOGGLE),
            Row(13, DeviceFamily.BLINDS_PERCENT, TapAction.TOGGLE),
            Row(21, DeviceFamily.BLINDS_PERCENT, TapAction.TOGGLE),
            Row(3, DeviceFamily.BLINDS, TapAction.OPEN_SHEET),
            Row(22, DeviceFamily.BLINDS, TapAction.OPEN_SHEET),
            Row(14, DeviceFamily.BLINDS, TapAction.OPEN_SHEET),
            Row(15, DeviceFamily.BLINDS, TapAction.OPEN_SHEET),
            Row(18, DeviceFamily.SELECTOR, TapAction.OPEN_SHEET)
        )
        for (r in rows) {
            val model = map(r.sv)
            assertEquals("family of ${r.sv}", r.family, model.family)
            assertEquals("tap of ${r.sv}", r.tap, model.tap)
        }
    }

    @Test
    fun unknownSwitchTypeValsAreReadOnlyAndDoNotThrow() {
        for (sv in listOf(6, 16, 99, 999999)) {
            val model = m.fromDevice(device(switchTypeVal = sv, switchType = DeviceFixtures.SWITCH_TYPE_NAMES[sv] ?: "Future Type"))
            assertEquals("family of $sv", DeviceFamily.UNKNOWN, model.family)
            assertEquals(TapAction.NONE, model.tap)
            assertTrue(model.controls.isEmpty())
        }
    }

    @Test
    fun equalInputsGiveEqualModels() {
        val x = device(switchTypeVal = 7) { put("LevelInt", 40) }
        assertEquals(m.fromDevice(x), m.fromDevice(x))
        assertEquals(m.fromDevice(x).hashCode(), m.fromDevice(x).hashCode())
        val s = scene()
        assertEquals(m.fromScene(s), m.fromScene(s))
        val g = scene(type = "Group", status = "On")
        assertEquals(m.fromScene(g), m.fromScene(g))
    }

    @Test
    fun nullTypeAndSubTypeAreSafe() {
        val expected = mapOf(
            0 to DeviceFamily.TOGGLE, 7 to DeviceFamily.DIMMER, 9 to DeviceFamily.PUSH,
            13 to DeviceFamily.BLINDS_PERCENT, 18 to DeviceFamily.SELECTOR, 22 to DeviceFamily.BLINDS
        )
        for ((sv, family) in expected) {
            val model = m.fromDevice(device(type = null, subType = null, switchTypeVal = sv))
            assertEquals("sv $sv", family, model.family)
        }
        val noSwitchType = m.fromDevice(device(type = null, subType = null, switchType = null, switchTypeVal = 0, typeImg = null, image = null))
        assertEquals(DeviceFamily.SENSOR, noSwitchType.family)
        assertEquals(UiText.Raw("On"), noSwitchType.status)
        val blinds = m.fromDevice(device(type = null, subType = null, switchTypeVal = 3))
        assertEquals(DeviceControl.Blinds(false), blinds.controls.single())
    }

    @Test
    fun defaultsForAbsentFields() {
        val model = m.fromDevice(device(status = null, data = null, image = null, typeImg = null))
        assertEquals(UiText.Raw(""), model.status)
        assertEquals(CellState.OFF, model.cellState)
        assertEquals(DeviceCategory.SWITCH, model.category)
    }

    // endregion

    // region toggle

    @Test
    fun toggleSwitchFollowsStatus() {
        val on = map(0, status = "On")
        assertEquals(listOf<DeviceControl>(DeviceControl.Switch(true)), on.controls)
        assertTrue(on.isOn)
        val off = map(0, status = "Off")
        assertEquals(listOf<DeviceControl>(DeviceControl.Switch(false)), off.controls)
        assertFalse(off.isOn)
        assertEquals(UiText.Raw("Off"), off.status)
    }

    @Test
    fun unlockedDoorLockIsOff() {
        assertEquals(CellState.OFF, map(19, status = "Unlocked").cellState)
        assertEquals(CellState.ON, map(19, status = "Locked").cellState)
    }

    @Test
    fun toggleCategoryFromImageAndTypeImg() {
        fun cat(image: String?, typeImg: String?, custom: Int) =
            m.fromDevice(device(switchTypeVal = 0, image = image, typeImg = typeImg, customImage = custom)).category
        assertEquals(DeviceCategory.LIGHT, cat("Light", "lightbulb", 1))
        assertEquals(DeviceCategory.HEAT, cat("Heating", "lightbulb", 1))
        assertEquals(DeviceCategory.HEAT, cat("Fireplace", "lightbulb", 1))
        assertEquals(DeviceCategory.COOL, cat("Fan", "lightbulb", 1))
        assertEquals(DeviceCategory.COOL, cat("Cooling", "lightbulb", 1))
        assertEquals(DeviceCategory.COOL, cat("Freezing", "lightbulb", 1))
        assertEquals(DeviceCategory.WATER, cat("Water", "lightbulb", 1))
        assertEquals(DeviceCategory.WATER, cat("Irrigation", "lightbulb", 1))
        for (media in listOf("Media", "TV", "Speaker", "Amplifier")) assertEquals(media, DeviceCategory.MEDIA, cat(media, "lightbulb", 1))
        assertEquals(DeviceCategory.ALERT, cat("Alarm", "lightbulb", 1))
        assertEquals(DeviceCategory.SWITCH, cat("WallSocket", "lightbulb2", 1))
        // without a custom image the TypeImg decides; the default Image "Light" must not make a door lock a lamp
        assertEquals(DeviceCategory.SWITCH, cat("Light", "door", 0))
        assertEquals(DeviceCategory.LIGHT, cat("Light", "lightbulb", 0))
        assertEquals(DeviceCategory.MEDIA, cat("Light", "media", 0))
    }

    @Test
    fun x10SirenIsAnAlertThatDoesNotToggle() {
        val model = map(4)
        assertEquals(DeviceFamily.BINARY_SENSOR, model.family)
        assertEquals(DeviceCategory.ALERT, model.category)
        assertEquals(TapAction.OPEN_SHEET, model.tap)
        assertTrue(model.controls.isEmpty())
    }

    @Test
    fun binarySensorCellComesFromStatusBoolean() {
        assertEquals(CellState.ON, map(8, status = "On").cellState)
        assertEquals(CellState.OFF, map(8, status = "Off").cellState)
        assertEquals(CellState.ON, map(2, status = "Open").cellState)
        assertEquals(CellState.OFF, map(2, status = "Closed").cellState)
        assertEquals(DeviceCategory.ALERT, map(8).category)
        assertEquals(DeviceCategory.ALERT, map(2).category)
        assertEquals(DeviceCategory.ALERT, map(5).category)
        assertEquals(DeviceCategory.ALERT, map(1).category)
        assertEquals(DeviceCategory.ALERT, map(11).category)
        assertEquals(DeviceCategory.LIGHT, map(12).category)
        assertTrue(map(8).controls.isEmpty())
    }

    @Test
    fun pushButtons() {
        assertEquals(listOf<DeviceControl>(DeviceControl.Push(true)), map(9).controls)
        assertEquals(listOf<DeviceControl>(DeviceControl.Push(false)), map(10).controls)
    }

    // endregion

    // region dimmer, colour lamp, blinds, level

    @Test
    fun dimmerHasSwitchAndLevel() {
        val model = map(7, status = "Set Level: 40 %") { put("LevelInt", 40); put("MaxDimLevel", 100) }
        assertEquals(DeviceFamily.DIMMER, model.family)
        assertEquals(DeviceCategory.LIGHT, model.category)
        assertEquals(listOf<DeviceControl>(DeviceControl.Switch(true)), model.controls)
        assertEquals(UiText.Raw("Set Level: 40 %"), model.status)
        assertEquals(Level(40, 100, 0.4f), model.level)
    }

    @Test
    fun rgbAndWwDimmersAreColourLights() {
        for (sub in listOf("RGB", "RGBW", "WW", "RGBWW", "RGB + WW + CW")) {
            val model = map(7, subType = sub)
            assertEquals(sub, DeviceFamily.COLOR_LIGHT, model.family)
            assertEquals(2, model.controls.size)
            assertTrue(model.controls[1] is DeviceControl.ColorSwatch)
            assertEquals(DeviceCategory.LIGHT, model.category)
            assertEquals(TapAction.TOGGLE, model.tap)
            assertNotNullLevel(model)
        }
        assertEquals(DeviceFamily.DIMMER, map(7, subType = "Switch").family)
    }

    private fun assertNotNullLevel(model: DeviceUiModel) = assertTrue(model.level != null)

    @Test
    fun levelFractionAgainstMaxDimLevel() {
        fun lvl(level: Int, max: Int?) = map(7) { put("LevelInt", level); if (max != null) put("MaxDimLevel", max) }.level!!
        assertEquals(0.4667f, lvl(7, 15).fraction, 0.0001f)
        assertEquals(15, lvl(7, 15).max)
        assertEquals(0.5f, lvl(50, 100).fraction, 0.0001f)
        // MaxDimLevel 0 or absent is a 0..100 scale
        assertEquals(100, lvl(50, 0).max)
        assertEquals(0.5f, lvl(50, 0).fraction, 0.0001f)
        assertEquals(100, lvl(50, null).max)
        // clamped
        assertEquals(Level(15, 15, 1f), lvl(40, 15))
        assertEquals(Level(0, 15, 0f), lvl(-3, 15))
    }

    @Test
    fun fillFractionIsZeroWhenOff() {
        val on = map(7, status = "On") { put("LevelInt", 60) }
        assertEquals(0.6f, on.fillFraction, 0.0001f)
        val off = map(7, status = "Off") { put("LevelInt", 60) }
        assertEquals(0f, off.fillFraction, 0f)
        assertEquals(0f, map(0).fillFraction, 0f)
    }

    @Test
    fun percentBlindsHaveLevelWhichIsNotInverted() {
        val model = map(13, status = "Open") { put("LevelInt", 100) }
        assertEquals(DeviceFamily.BLINDS_PERCENT, model.family)
        assertEquals(1, TileSpan.of(model))
        assertEquals(1f, model.level!!.fraction, 0f)
        assertEquals(1f, model.fillFraction, 0f)
    }

    @Test
    fun percentBlindFillFollowsLevelWhateverTheState() {
        // "Closed" is not on, but a blind closed at 100 is full
        assertEquals(1f, map(13, status = "Closed") { put("LevelInt", 100) }.fillFraction, 0f)
        assertEquals(0f, map(13, status = "Open") { put("LevelInt", 0) }.fillFraction, 0f)
        assertEquals(0.3f, map(13, status = "Open") { put("LevelInt", 30) }.fillFraction, 0.0001f)
    }

    @Test
    fun colorLightFillIsZeroWhenOff() {
        val off = m.fromDevice(device(subType = "RGB", switchTypeVal = 7, status = "Off") { put("LevelInt", 60); put("Color", "{\"m\":3,\"t\":0,\"r\":255,\"g\":0,\"b\":0,\"cw\":0,\"ww\":0}") })
        assertEquals(0f, off.fillFraction, 0f)
    }

    @Test
    fun blindsStopVariants() {
        assertEquals(DeviceControl.Blinds(false), map(3).controls.single())
        assertEquals(DeviceControl.Blinds(true), map(22).controls.single())
        assertEquals(DeviceControl.Blinds(true), map(3, subType = "RFY").controls.single())
        assertEquals(DeviceControl.Blinds(true), map(3, subType = "A-OK AC114").controls.single())
        assertEquals(DeviceControl.Blinds(false), map(13).controls.single())
        assertEquals(DeviceControl.Blinds(true), map(21).controls.single())
        assertEquals(DeviceControl.Blinds(true), map(13, subType = "RTS").controls.single())
        assertEquals(DeviceControl.Blinds(true), map(14).controls.single())
        assertEquals(DeviceControl.Blinds(true), map(15).controls.single())
        assertEquals(1, TileSpan.of(map(3)))
    }

    @Test
    fun plainBlindsSelectorAndSwitchesHaveNoLevel() {
        for (sv in listOf(0, 3, 14, 15, 18, 22, 9, 8)) assertNull("sv $sv", map(sv).level)
    }

    // endregion

    // region selector

    private fun selector(names: String, hidden: Boolean = false, level: Int = 20, style: Int? = null, status: String = "Set Level: 20 %") =
        m.fromDevice(device(switchTypeVal = 18, status = status, typeImg = "lightbulb") {
            put("LevelNames", names)
            put("LevelInt", level)
            put("LevelOffHidden", hidden)
            if (style != null) put("SelectorStyle", style)
        })

    private fun DeviceUiModel.sel() = controls.single() as DeviceControl.Selector

    @Test
    fun selectorStyleDependsOnOptionCountAndSelectorStyle() {
        val four = selector("Off|Low|Mid|High").sel()
        assertEquals(DeviceControl.Selector.Style.SEGMENTED, four.style)
        assertEquals(1, TileSpan.of(selector("Off|Low|Mid|High")))
        val five = selector("Off|A|B|C|D")
        assertEquals(DeviceControl.Selector.Style.DROPDOWN, five.sel().style)
        assertEquals(1, TileSpan.of(five))
        val styleOne = selector("Off|Low|Mid", style = 1)
        assertEquals(DeviceControl.Selector.Style.DROPDOWN, styleOne.sel().style)
        assertEquals(1, TileSpan.of(styleOne))
        assertEquals(DeviceControl.Selector.Style.SEGMENTED, selector("Off|Low|Mid", style = 0).sel().style)
    }

    @Test
    fun selectorOptionsCarryRealLevelsAndSelection() {
        val s = selector("Off|Low|Mid|High", level = 20).sel()
        assertEquals(listOf("Off" to 0, "Low" to 10, "Mid" to 20, "High" to 30), s.options.map { it.label to it.level })
        assertEquals(2, s.selectedIndex)
        assertEquals(0, selector("Off|Low|Mid|High", level = 0).sel().selectedIndex)
    }

    @Test
    fun selectorWithHiddenOffKeepsRealLevels() {
        val s = selector("Off|Low|Mid|High", hidden = true, level = 20).sel()
        assertEquals(listOf("Low" to 10, "Mid" to 20, "High" to 30), s.options.map { it.label to it.level })
        assertEquals(1, s.selectedIndex)
        assertEquals(0, selector("Off|Low|Mid|High", hidden = true, level = 10).sel().selectedIndex)
        assertNull(selector("Off|Low|Mid|High", hidden = true, level = 0).sel().selectedIndex)
        // hiding Off leaves 3 options, so a 5 name list with a hidden Off is 4 options and stays segmented
        assertEquals(DeviceControl.Selector.Style.SEGMENTED, selector("Off|A|B|C|D", hidden = true).sel().style)
    }

    @Test
    fun selectorStatusShowsTheLevelName() {
        assertEquals(UiText.Raw("Mid"), selector("Off|Low|Mid|High", level = 20).status)
        assertEquals(UiText.Raw("Mid"), selector("Off|Low|Mid|High", hidden = true, level = 20).status)
        // nothing selected: fall back to the raw status
        assertEquals(UiText.Raw("Set Level: 20 %"), selector("Off|Low|Mid|High", hidden = true, level = 0, status = "Set Level: 20 %").status)
    }

    @Test
    fun selectorLevelBeyondOptionsHasNoSelection() {
        val s = selector("Off|Low|Mid", level = 90)
        assertNull(s.sel().selectedIndex)
        assertEquals(3, s.sel().options.size)
        assertNull(selector("Off|Low|Mid", hidden = true, level = 90).sel().selectedIndex)
    }

    @Test
    fun selectorWithHiddenOffAndNoLevelNames() {
        val s = m.fromDevice(device(switchTypeVal = 18) { put("LevelOffHidden", true); put("LevelInt", 10) }).sel()
        assertTrue(s.options.isEmpty())
        assertNull(s.selectedIndex)
    }

    @Test
    fun selectorOfOnlyOffWithOffHiddenHasNoOptions() {
        val s = selector("Off", hidden = true, level = 0).sel()
        assertTrue(s.options.isEmpty())
        assertNull(s.selectedIndex)
    }

    @Test
    fun selectorWithoutLevelNamesHasNoOptions() {
        val s = m.fromDevice(device(switchTypeVal = 18)).sel()
        assertTrue(s.options.isEmpty())
        assertNull(s.selectedIndex)
    }

    // endregion

    // region scenes and groups

    @Test
    fun sceneInfoIsStatelessAndPressesOn() {
        val model = m.fromScene(scene(type = "Scene", status = "Off"))
        assertEquals(DeviceFamily.SCENE, model.family)
        assertEquals(CellState.STATELESS, model.cellState)
        assertEquals(TapAction.PRESS_ON, model.tap)
        assertEquals(listOf<DeviceControl>(DeviceControl.Activate), model.controls)
        assertEquals(DeviceCategory.NEUTRAL, model.category)
        assertEquals(DeviceKey(KeySource.SCENE, 5), model.key)
        assertEquals(UiText.Raw("Scene"), model.status)
        assertEquals(1, TileSpan.of(model))
    }

    @Test
    fun protectedDevicesRequirePasswordForEveryFamily() {
        val scene = m.fromScene(scene(protected = true))
        assertTrue(scene.isProtected)
        assertTrue(scene.requiresPassword)
        assertTrue(m.fromScene(scene(type = "Group", protected = true)).requiresPassword)
        assertTrue(map(0) { put("Protected", true) }.requiresPassword)
        assertTrue(map(7) { put("Protected", true) }.requiresPassword)
        assertTrue(map(18) { put("Protected", true) }.requiresPassword)
        assertFalse(map(0).requiresPassword)
        assertFalse(m.fromScene(scene()).requiresPassword)
    }

    @Test
    fun groupInfoUsesOnOffAndItsStatus() {
        val on = m.fromScene(scene(type = "Group", status = "On"))
        assertEquals(DeviceFamily.GROUP, on.family)
        assertEquals(TapAction.OPEN_SHEET, on.tap)
        assertEquals(listOf<DeviceControl>(DeviceControl.OnOff), on.controls)
        assertEquals(CellState.ON, on.cellState)
        assertEquals(CellState.OFF, m.fromScene(scene(type = "Group", status = "Off")).cellState)
        assertEquals(CellState.OFF, m.fromScene(scene(type = "Group", status = "Mixed")).cellState)
    }

    @Test
    fun groupStatusShowsOnOffOrMixedInsteadOfGroup() {
        assertEquals(UiText.Res(R.string.button_state_on), m.fromScene(scene(type = "Group", status = "On")).status)
        assertEquals(UiText.Res(R.string.button_state_off), m.fromScene(scene(type = "Group", status = "Off")).status)
        assertEquals(UiText.Res(R.string.group_mixed), m.fromScene(scene(type = "Group", status = "Mixed")).status)
        assertEquals(UiText.Res(R.string.button_state_on), m.fromScene(scene(type = "Group", status = "on")).status)
        assertEquals(UiText.Raw("Group"), m.fromScene(scene(type = "Group", status = "")).status)
        assertEquals(UiText.Raw("Scene"), m.fromScene(scene(type = "Scene", status = "On")).status)
    }

    @Test
    fun onlyAMixedGroupIsFlaggedMixed() {
        assertTrue(m.fromScene(scene(type = "Group", status = "Mixed")).isMixed)
        assertFalse(m.fromScene(scene(type = "Group", status = "On")).isMixed)
        assertFalse(m.fromScene(scene(type = "Scene", status = "Mixed")).isMixed)
        assertTrue(m.fromDevice(device(type = "Group", subType = "Group", switchType = null, status = "Mixed", data = "Mixed")).isMixed)
        assertFalse(m.fromDevice(device(type = "Group", subType = "Group", switchType = null, status = "Off", data = "Off")).isMixed)
    }

    @Test
    fun aGroupOrSceneRowWithASwitchTypeStaysAGroupOrScene() {
        val group = m.fromDevice(device(type = "Group", subType = "Group", switchTypeVal = 0, switchType = "On/Off", status = "On", idx = 9))
        assertEquals(DeviceFamily.GROUP, group.family)
        assertEquals(listOf<DeviceControl>(DeviceControl.OnOff), group.controls)
        assertEquals(DeviceKey(KeySource.SCENE, 9), group.key)
        val scene = m.fromDevice(device(type = "Scene", subType = "Scene", switchTypeVal = 0, switchType = "On/Off", status = "Off", idx = 8))
        assertEquals(DeviceFamily.SCENE, scene.family)
        assertEquals(listOf<DeviceControl>(DeviceControl.Activate), scene.controls)
        assertEquals(DeviceKey(KeySource.SCENE, 8), scene.key)
    }

    @Test
    fun aSceneWithoutTimersAndProtectedStillMapsToAModel() {
        val info = SceneInfo(JSONObject("{\"idx\":\"4\",\"Name\":\"Kitchen\",\"Type\":\"Group\",\"Status\":\"On\"}"))
        val model = m.fromScene(info)
        assertEquals(DeviceFamily.GROUP, model.family)
        assertFalse(model.isProtected)
        assertFalse(model.hasTimers)
    }

    @Test
    fun sceneAndGroupDevicesUseTheSceneKeySource() {
        val scene = m.fromDevice(device(type = "Scene", subType = "Scene", switchType = null, status = "Off", data = "Activate", typeImg = "scene", idx = 8))
        assertEquals(DeviceFamily.SCENE, scene.family)
        assertEquals(CellState.STATELESS, scene.cellState)
        assertEquals(TapAction.PRESS_ON, scene.tap)
        assertEquals(DeviceKey(KeySource.SCENE, 8), scene.key)
        val group = m.fromDevice(device(type = "Group", subType = "Group", switchType = null, status = "On", data = "On", typeImg = "group", idx = 9))
        assertEquals(DeviceFamily.GROUP, group.family)
        assertEquals(TapAction.OPEN_SHEET, group.tap)
        assertEquals(CellState.ON, group.cellState)
        assertEquals(listOf<DeviceControl>(DeviceControl.OnOff), group.controls)
        assertEquals(DeviceKey(KeySource.SCENE, 9), group.key)
        assertEquals(DeviceKey(KeySource.DEVICE, 1), m.fromDevice(device()).key)
    }

    @Test
    fun mixedGroupIsOffAndShowsTheRawStatus() {
        val group = m.fromDevice(device(type = "Group", subType = "Group", switchType = null, status = "Mixed", data = "Mixed"))
        assertEquals(CellState.OFF, group.cellState)
        assertEquals(UiText.Raw("Mixed"), group.status)
    }

    @Test
    fun sceneAndGroupIconsMatchTheSceneAdapter() {
        val sceneIcon = DomoticzIcons.getDeviceIcon("scene", null, null, null, false, false, null)
        assertEquals(sceneIcon.onRes, m.fromScene(scene()).icon.onRes)
        assertEquals(ApiR.drawable.dz_light_group_fill, m.fromScene(scene(type = "Group")).icon.onRes)
    }

    // endregion

    @Test
    fun modelsAreComparableForDiffUtil() {
        assertEquals(map(7) { put("LevelInt", 30) }, map(7) { put("LevelInt", 30) })
        assertTrue(map(7) { put("LevelInt", 30) } != map(7) { put("LevelInt", 31) })
    }

    private fun texts(model: DeviceUiModel): List<String> = (listOf(model.status) + model.secondary).map { it.toString() }
    private fun semiSensor(type: String, subType: String, data: String, typeImg: String? = null, extra: JSONObject.() -> Unit = {}) =
        m.fromDevice(DeviceFixtures.sensor(type = type, subType = subType, data = data, typeImg = typeImg, extra = extra))

    @Test
    fun windSemicolonDataBecomesSpeedAndDirection() {
        val model = semiSensor("Wind", "WTGR800", "202.5;SSW;10;12;8.0;8.0", "wind") { put("Speed", "10"); put("DirectionStr", "SSW"); put("Gust", "12") }
        val status = model.status as UiText.Raw
        assertTrue(status.text.startsWith("10") && status.text.endsWith("SSW"))
        assertTrue(model.secondary.any { it is UiText.Labeled && (it.label as? UiText.Res)?.id == R.string.wind_gust })
        texts(model).forEach { assertFalse(it, ';' in it) }
    }

    @Test
    fun windWithoutSpeedShowsTheDirection() {
        val model = semiSensor("Wind", "WTGR800", "202.5;SSW;10;12", "wind") { put("DirectionStr", "SSW") }
        assertEquals(UiText.Raw("SSW"), model.status)
    }

    @Test
    fun p1SemicolonDataShowsNetUsage() {
        val model = semiSensor("P1 Smart Meter", "Energy", "123;456;0;0;300;20", "counter") { put("Usage", "300 Watt"); put("UsageDeliv", "20 Watt") }
        assertEquals(UiText.Raw("280W"), model.status)
    }

    @Test
    fun gasSemicolonDataShowsCounterToday() {
        val model = semiSensor("Gas", "Gas", "1234;5", "counter") { put("CounterToday", "0.5 m3") }
        assertEquals(UiText.Raw("0.5 m3"), model.status)
    }

    @Test
    fun rainSemicolonDataShowsRain() {
        val model = semiSensor("Rain", "Rain", "0;12.3", "rain") { put("Rain", "12.3") }
        assertEquals(UiText.Raw("12.3"), model.status)
    }

    @Test
    fun unknownSemicolonDataShowsTheFirstNumber() {
        assertEquals(UiText.Raw("5"), semiSensor("Foo", "Bar", "5;abc;7").status)
        assertEquals(UiText.Raw("5"), semiSensor("Foo", "Bar", "abc;5;7").status)
    }

    @Test
    fun textDeviceKeepsItsSemicolonData() {
        assertEquals(UiText.Raw("a;b"), semiSensor("General", "Text", "a;b", "text").status)
    }

    @Test
    fun alertDeviceKeepsItsSemicolonData() {
        assertEquals(UiText.Raw("a;b"), semiSensor("General", "Alert", "a;b", "alert").status)
    }

    @Test
    fun unknownNonTextTypeWithAllTextSemicolonDataHasNoSemicolon() {
        val model = semiSensor("Foo", "Bar", "abc;def;ghi")
        assertFalse(';' in model.status.toString())
        assertFalse(texts(model).any { ';' in it })
    }
}
