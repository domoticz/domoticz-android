package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.Badge
import nl.hnogames.domoticz.ui.device.CellState
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceFixtures.scene
import nl.hnogames.domoticz.ui.device.DeviceHue
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.TapAction
import nl.hnogames.domoticz.ui.device.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCardStateTest {
    private val m = mapper()

    private fun state(model: DeviceUiModel, drag: Boolean = false) = DeviceCardState.from(model, Density.ROW, drag)
    private fun sceneModel(type: String = "Scene", status: String = "Off", protected: Boolean = false, favorite: Int = 0) =
        m.fromScene(scene(type = type, status = status, protected = protected, favorite = favorite))

    /** A group row, built through the mapper like the screen does. */
    private fun group(status: String): DeviceUiModel = sceneModel("Group", status)

    @Test
    fun cellRoleFollowsTheCellState() {
        assertEquals(CellRole.STATELESS, state(sceneModel()).cellRole)
        assertEquals(CellRole.ON_HUE, state(group("On")).cellRole)
        assertEquals(CellRole.OFF, state(group("Off")).cellRole)
        assertEquals(CellRole.OFF, state(group("Mixed")).cellRole)
        assertEquals(CellState.ON, m.fromDevice(device(status = "On")).cellState)
        assertEquals(CellRole.ON_HUE, state(m.fromDevice(device(status = "On"))).cellRole)
        assertEquals(CellRole.OFF, state(m.fromDevice(device(status = "Off"))).cellRole)
    }

    @Test
    fun iconVariantIsFilledExceptWhenOff() {
        assertTrue(state(sceneModel()).iconFilled)
        assertTrue(state(group("On")).iconFilled)
        assertFalse(state(group("Off")).iconFilled)
        assertFalse(state(group("Mixed")).iconFilled)
    }

    @Test
    fun badgesAreLockFavouriteAndLowBattery() {
        val plain = state(sceneModel())
        assertFalse(plain.showLock)
        assertFalse(plain.showFavorite)
        assertFalse(plain.showLowBattery)
        assertTrue(state(sceneModel(protected = true)).showLock)
        assertTrue(state(sceneModel(favorite = 1)).showFavorite)
        val both = state(sceneModel("Group", "On", protected = true, favorite = 1))
        assertTrue(both.showLock && both.showFavorite)
        val battery = m.fromDevice(device { put("BatteryLevel", 5) })
        assertTrue(Badge.LOW_BATTERY in battery.badges)
        assertTrue(state(battery).showLowBattery)
    }

    @Test
    fun scenesShowActivateAndGroupsShowOnOff() {
        val scene = state(sceneModel())
        assertEquals(listOf<DeviceControl>(DeviceControl.Activate), scene.controls)
        assertTrue(scene.hasActivate)
        assertFalse(scene.hasOnOff)
        val group = state(group("On"))
        assertEquals(listOf<DeviceControl>(DeviceControl.OnOff), group.controls)
        assertTrue(group.hasOnOff)
        assertFalse(group.hasActivate)
    }

    @Test
    fun allControlsOfTheModelAreEmitted() {
        val toggle = m.fromDevice(device())
        assertTrue(toggle.controls.isNotEmpty())
        val s = state(toggle)
        assertEquals(toggle.controls, s.controls)
        assertFalse(s.hasActivate)
        assertFalse(s.hasOnOff)
        val sensor = state(m.fromDevice(nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor()))
        assertTrue(sensor.controls.isEmpty())
        val colour = m.fromDevice(device(subType = "RGB", switchTypeVal = 7) { put("LevelInt", 40) })
        assertEquals(2, state(colour).controls.size)
    }

    @Test
    fun onOffSelection() {
        assertEquals(OnOffSelection.ON, state(group("On")).onOffSelection)
        assertEquals(OnOffSelection.OFF, state(group("Off")).onOffSelection)
        assertEquals(OnOffSelection.NEITHER, state(group("Mixed")).onOffSelection)
        assertEquals(OnOffSelection.NEITHER, state(sceneModel()).onOffSelection)
        // a Mixed group coming from a device row keeps its raw status
        val mixedDevice = m.fromDevice(device(type = "Group", subType = "Group", switchType = null, status = "Mixed", data = "Mixed"))
        assertEquals(OnOffSelection.NEITHER, state(mixedDevice).onOffSelection)
        assertTrue(DeviceCardState.isMixedGroup(mixedDevice))
        assertTrue(DeviceCardState.isMixedGroup(group("Mixed")))
        assertFalse(DeviceCardState.isMixedGroup(group("Off")))
        assertFalse(DeviceCardState.isMixedGroup(sceneModel()))
    }

    @Test
    fun clickAndLongClickLabels() {
        val scene = state(sceneModel())
        assertTrue(scene.clickable)
        assertEquals(ClickLabel.ACTIVATE, scene.clickLabel)
        val group = state(group("On"))
        assertTrue(group.clickable)
        assertEquals(ClickLabel.DETAILS, group.clickLabel)
        val sensor = m.fromDevice(device(switchTypeVal = 3))
        assertEquals(ClickLabel.DETAILS, state(sensor).clickLabel)
        assertEquals(ClickLabel.NONE, state(m.fromDevice(device(switchTypeVal = 0))).clickLabel) // toggle
        val none = state(sceneModel().copy(tap = TapAction.NONE))
        assertFalse(none.clickable)
        assertEquals(ClickLabel.NONE, none.clickLabel)
    }

    @Test
    fun longPressIsAvailableOnlyWhenDragIsOff() {
        assertTrue(state(sceneModel(), drag = false).longPressEnabled)
        assertFalse(state(sceneModel(), drag = true).longPressEnabled)
        assertTrue(state(group("On"), drag = false).longPressEnabled)
        assertFalse(state(group("On"), drag = true).longPressEnabled)
    }

    @Test
    fun groupStateText() {
        assertEquals(StateText.OnOff(true), state(group("On")).stateText)
        assertEquals(StateText.OnOff(false), state(group("Off")).stateText)
        assertNull(state(group("Mixed")).stateText)
    }

    @Test
    fun sortModeKeepsTheLevelDragAndDefersTheTouchClaim() {
        val dimmer = m.fromDevice(device(switchTypeVal = 7) { put("LevelInt", 12); put("MaxDimLevel", 15) })
        val sort = state(dimmer, drag = true)
        assertEquals(FillSource.Hue(DeviceHue.LIGHT), sort.fillSource)
        assertTrue(sort.deferTouchClaim)
        assertFalse(sort.longPressEnabled)
        val plain = state(dimmer, drag = false)
        assertFalse(plain.deferTouchClaim)
        assertTrue(plain.longPressEnabled)
    }

    @Test
    fun sceneHasNoStateText() {
        assertNull(state(sceneModel()).stateText)
    }

    @Test
    fun levelDevicesAnnouncePercentAndFill() {
        val dimmer = m.fromDevice(device(switchTypeVal = 7) { put("LevelInt", 12); put("MaxDimLevel", 15) })
        val s = state(dimmer)
        assertEquals(StateText.Percent(80), s.stateText)
        assertTrue(s.hasFill)
        assertEquals(FillSource.Hue(DeviceHue.LIGHT), s.fillSource)
        assertEquals(12f / 15f, s.fillFraction, 0.0001f)
        val off = state(m.fromDevice(device(switchTypeVal = 7, status = "Off") { put("LevelInt", 7); put("MaxDimLevel", 15) }))
        assertTrue(off.hasFill)
        assertEquals(0f, off.fillFraction, 0f)
        assertNotNull(off.stateText)
    }

    @Test
    fun theFillIsTheRealLevelForEveryFamily() {
        fun fill(level: Int, max: Int = 100, status: String = "On") = state(
            m.fromDevice(device(switchTypeVal = 7, status = status) { put("LevelInt", level); put("MaxDimLevel", max) })
        )
        assertEquals(0.05f, fill(5).fillFraction, 0.0001f)
        assertEquals(0.1f, fill(10).fillFraction, 0.0001f)
        assertEquals(0f, fill(0).fillFraction, 0f)
        // an off device shows no fill, whatever its remembered level
        assertEquals(0f, fill(50, status = "Off").fillFraction, 0f)
        assertEquals(7f / 15f, fill(7, max = 15).fillFraction, 0.0001f)
        assertEquals(StateText.Percent(5), fill(5).stateText)
        val blinds = state(m.fromDevice(device(switchTypeVal = 13, status = "Open") { put("LevelInt", 5); put("MaxDimLevel", 100) }))
        assertEquals(0.05f, blinds.fillFraction, 0.0001f)
        val colour = state(m.fromDevice(device(subType = "RGB", switchTypeVal = 7) { put("LevelInt", 5); put("MaxDimLevel", 100) }))
        assertEquals(0.05f, colour.fillFraction, 0.0001f)
    }

    @Test
    fun noLevelMeansNoFill() {
        val s = state(sceneModel())
        assertFalse(s.hasFill)
        assertNull(s.fillSource)
        assertEquals(0f, s.fillFraction, 0f)
    }

    @Test
    fun lampColourBecomesTheFillSource() {
        val lamp = m.fromDevice(device(subType = "RGB", switchTypeVal = 7) {
            put("Color", """{"m":3,"t":0,"r":255,"g":128,"b":0,"cw":0,"ww":0}""")
            put("LevelInt", 50)
        })
        assertEquals(FillSource.Lamp(0xFFFF8000.toInt()), state(lamp).fillSource)
    }

    @Test
    fun metaIsShownWhenThereIsALastUpdate() {
        assertNotNull(state(sceneModel()).metaMillis)
        assertNull(state(sceneModel().copy(meta = sceneModel().meta.copy(lastUpdateMillis = null))).metaMillis)
    }

    @Test
    fun protectedFlagIsCarried() {
        assertTrue(state(sceneModel(protected = true)).isProtected)
        assertFalse(state(sceneModel()).isProtected)
    }

    @Test
    fun densityIsCarried() {
        assertEquals(Density.TILE, DeviceCardState.from(sceneModel(), Density.TILE, false).density)
    }

    @Test
    fun tileClickFollowsTheTileTap() {
        fun tile(model: DeviceUiModel) = DeviceCardState.from(model, Density.TILE, false)
        val toggle = m.fromDevice(device(status = "On"))
        assertTrue(tile(toggle).clickable)
        assertEquals(ClickLabel.NONE, tile(toggle).clickLabel)
        assertEquals(ClickLabel.NONE, tile(group("Mixed")).clickLabel)
        assertEquals(ClickLabel.ACTIVATE, tile(sceneModel()).clickLabel)
        assertEquals(ClickLabel.ACTIVATE, tile(m.fromDevice(device(switchTypeVal = 9, status = "Off"))).clickLabel)
        val sensor = m.fromDevice(nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor())
        assertTrue(tile(sensor).clickable)
        assertEquals(ClickLabel.DETAILS, tile(sensor).clickLabel)
        val unknown = m.fromDevice(device(switchTypeVal = 6, status = "Open"))
        assertEquals(TapAction.NONE, unknown.tap)
        assertTrue(tile(unknown).clickable)
        assertEquals(ClickLabel.DETAILS, tile(unknown).clickLabel)
        // the row keeps its own rules
        assertFalse(state(unknown).clickable)
        assertEquals(ClickLabel.NONE, state(unknown).clickLabel)
    }

    @Test
    fun tileLongPressFollowsTheSortMode() {
        assertTrue(DeviceCardState.from(m.fromDevice(device()), Density.TILE, false).longPressEnabled)
        assertFalse(DeviceCardState.from(m.fromDevice(device()), Density.TILE, true).longPressEnabled)
    }

    @Test
    fun longClickLabelIsDetailsOnATileAndOnARow() {
        assertEquals(LongClickLabel.DETAILS, DeviceCardState.from(m.fromDevice(device()), Density.TILE, false).longClickLabel)
        assertEquals(LongClickLabel.DETAILS, DeviceCardState.from(m.fromDevice(device()), Density.ROW, false).longClickLabel)
        assertEquals(LongClickLabel.NONE, DeviceCardState.from(m.fromDevice(device()), Density.TILE, true).longClickLabel)
    }
}
