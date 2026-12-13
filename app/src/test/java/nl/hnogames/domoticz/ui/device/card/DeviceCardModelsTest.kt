package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.color.ColorCommands
import nl.hnogames.domoticz.ui.device.color.ColorLightMode
import nl.hnogames.domoticz.ui.device.color.ColorValue
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ads.AdSlot
import nl.hnogames.domoticz.ui.device.CellState
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCardModelsTest {
    private val m = mapper()

    private fun dimmer(level: Int = 40, max: Int = 100, status: String = "On") =
        m.fromDevice(device(switchTypeVal = 7, status = status) { put("LevelInt", level); put("MaxDimLevel", max) })

    @Test
    fun theAdIsSkippedAndEverythingElseIsMappedWithDeviceKeys() {
        val ad = DevicesInfo().apply { idx = AdSlot.ADS_IDX; name = "Ads"; type = "advertisement" }
        val list = listOf(device(idx = 3), ad, device(idx = 4, switchTypeVal = 7))
        val models = DeviceCardModels.build(list, m)
        assertEquals(setOf(DeviceKey(KeySource.DEVICE, 3), DeviceKey(KeySource.DEVICE, 4)), models.keys)
        assertEquals(DeviceKey(KeySource.DEVICE, 3), models[DeviceKey(KeySource.DEVICE, 3)]!!.key)
    }

    private fun sceneDevice(idx: Int) = device(type = "Scene", subType = "Scene", switchType = null, status = "Off", data = "Activate", idx = idx)

    @Test
    fun aDeviceAndASceneWithTheSameIdxAreDistinct() {
        val d = device(idx = 5)
        val s = sceneDevice(5)
        val models = DeviceCardModels.build(listOf(d, s), m)
        assertEquals(2, models.size)
        assertEquals(listOf(DeviceKey(KeySource.DEVICE, 5), DeviceKey(KeySource.SCENE, 5)), models.keys.toList())
        assertEquals(DeviceKey(KeySource.SCENE, 5), DeviceCardModels.keyOf(s))
        assertEquals(m.fromDevice(s).key, DeviceCardModels.keyOf(s))
        assertNotEquals(DeviceCardModels.stableId(DeviceKey(KeySource.DEVICE, 5)), DeviceCardModels.stableId(DeviceKey(KeySource.SCENE, 5)))
    }

    @Test
    fun stableIdPutsTheSourceInTheHighBits() {
        assertEquals(5L, DeviceCardModels.stableId(DeviceKey(KeySource.DEVICE, 5)))
        assertEquals((1L shl 32) or 5L, DeviceCardModels.stableId(DeviceKey(KeySource.SCENE, 5)))
        // a negative idx (the ad) does not spill into the source bits
        assertEquals(0xffffffffL and -9998L, DeviceCardModels.stableId(DeviceKey(KeySource.DEVICE, -9998)))
    }

    @Test
    fun sortTokensRoundTripAndALegacyIdxIsADevice() {
        val device = DeviceKey(KeySource.DEVICE, 12)
        val scene = DeviceKey(KeySource.SCENE, 12)
        assertEquals("12", DeviceCardModels.sortToken(device))
        assertEquals("s:12", DeviceCardModels.sortToken(scene))
        assertEquals(device, DeviceCardModels.parseSortToken(DeviceCardModels.sortToken(device)))
        assertEquals(scene, DeviceCardModels.parseSortToken(DeviceCardModels.sortToken(scene)))
        assertEquals(device, DeviceCardModels.parseSortToken("12"))
        assertNull(DeviceCardModels.parseSortToken("x"))
        assertNull(DeviceCardModels.parseSortToken("s:x"))
    }

    @Test
    fun aLegacyIdxFallsBackToTheSceneWhenThereIsNoSuchDevice() {
        val device5 = DeviceKey(KeySource.DEVICE, 5)
        val scene5 = DeviceKey(KeySource.SCENE, 5)
        val scene8 = DeviceKey(KeySource.SCENE, 8)
        // no device 8: the old bare "8" was the scene
        assertEquals(scene8, DeviceCardModels.resolveSortKey("8", setOf(device5, scene8)))
        // a device with that idx wins, also when a scene has the same idx
        assertEquals(device5, DeviceCardModels.resolveSortKey("5", setOf(device5, scene5)))
        // an explicit scene token stays a scene, an unknown one stays what it parses to
        assertEquals(scene5, DeviceCardModels.resolveSortKey("s:5", setOf(device5, scene5)))
        assertEquals(DeviceKey(KeySource.DEVICE, 9), DeviceCardModels.resolveSortKey("9", setOf(device5)))
        assertNull(DeviceCardModels.resolveSortKey("x", setOf(device5)))
    }

    @Test
    fun sortTokensSkipTheAd() {
        val ad = DevicesInfo().apply { idx = AdSlot.ADS_IDX; name = "Ads"; type = "advertisement" }
        assertEquals(listOf("3", "s:8"), DeviceCardModels.sortTokens(listOf(device(idx = 3), ad, sceneDevice(8))))
    }

    @Test
    fun switchingOnAndOffChangesTheCellTheSwitchAndTheStatus() {
        val off = m.fromDevice(device(switchTypeVal = 0, status = "Off"))
        val on = DeviceCardModels.withOn(off, true)
        assertEquals(CellState.ON, on.cellState)
        assertEquals(listOf<DeviceControl>(DeviceControl.Switch(true)), on.controls)
        assertEquals(UiText.Res(R.string.button_state_on), on.status)
        assertEquals(off, DeviceCardModels.withOn(on, false).copy(status = off.status))
    }

    private fun groupDevice(status: String) =
        m.fromDevice(device(type = "Group", subType = "Group", switchType = null, status = status, data = status, typeImg = "group", idx = 9))

    @Test
    fun aGroupGoesOnAndOffAtOnce() {
        val off = groupDevice("Off")
        val on = DeviceCardModels.withOn(off, true)
        assertTrue(on.isOn)
        assertFalse(on.isMixed)
        assertEquals(UiText.Res(R.string.button_state_on), on.status)
        assertEquals(listOf<DeviceControl>(DeviceControl.OnOff), on.controls)
        val back = DeviceCardModels.withOn(on, false)
        assertFalse(back.isOn)
        assertEquals(UiText.Res(R.string.button_state_off), back.status)
        assertTrue(DeviceCardModels.optimistic(off, DeviceCommand(DeviceCommand.Kind.SWITCH, 9, flag = true)).isOn)
    }

    @Test
    fun aMixedGroupSwitchedOnIsNoLongerMixed() {
        val mixed = groupDevice("Mixed")
        assertTrue(mixed.isMixed)
        val on = DeviceCardModels.withOn(mixed, true)
        assertTrue(on.isOn)
        assertFalse(on.isMixed)
        assertFalse(DeviceCardModels.withOn(mixed, false).isMixed)
    }

    @Test
    fun aSceneIsLeftAlone() {
        val scene = m.fromDevice(sceneDevice(3))
        assertSame(scene, DeviceCardModels.withOn(scene, true))
    }

    @Test
    fun aDeviceWithoutASwitchIsLeftAlone() {
        val sensor = m.fromDevice(device(switchTypeVal = 2))
        assertSame(sensor, DeviceCardModels.withOn(sensor, true))
    }

    @Test
    fun aDimmerLevelFillsAndTurnsTheDimmerOn() {
        val off = dimmer(level = 0, status = "Off")
        assertEquals(0f, off.fillFraction, 0f)
        val set = DeviceCardModels.withLevel(off, 60)
        assertEquals(60, set.level!!.raw)
        assertEquals(0.6f, set.fillFraction, 0.0001f)
        assertTrue(set.isOn)
        assertEquals(UiText.Raw("Set Level: 60 %"), set.status)
        assertEquals(listOf<DeviceControl>(DeviceControl.Switch(true)), set.controls)
    }

    @Test
    fun aDimmerAtZeroIsOffAndALevelIsClampedToItsRange() {
        val zero = DeviceCardModels.withLevel(dimmer(), 0)
        assertFalse(zero.isOn)
        assertEquals(0f, zero.fillFraction, 0f)
        val over = DeviceCardModels.withLevel(dimmer(max = 15, level = 3), 99)
        assertEquals(15, over.level!!.raw)
        assertEquals(1f, over.level!!.fraction, 0f)
    }

    @Test
    fun aBlindOnlyChangesItsLevel() {
        val blind = m.fromDevice(device(switchTypeVal = 13, status = "Closed") { put("LevelInt", 100); put("MaxDimLevel", 100) })
        val set = DeviceCardModels.withLevel(blind, 30)
        assertEquals(30, set.level!!.raw)
        assertEquals(blind.cellState, set.cellState)
        assertEquals(blind.controls, set.controls)
    }

    @Test
    fun noLevelNoChange() {
        val toggle = m.fromDevice(device(switchTypeVal = 0))
        assertNull(toggle.level)
        assertSame(toggle, DeviceCardModels.withLevel(toggle, 50))
    }

    @Test
    fun aSelectorShowsTheChosenOption() {
        val sel = m.fromDevice(device(switchTypeVal = 18, status = "Set Level: 10 %") {
            put("LevelNames", "Off|Low|Mid|High"); put("LevelInt", 10)
        })
        val chosen = DeviceCardModels.withSelectorLevel(sel, 30)
        val control = chosen.controls.single() as DeviceControl.Selector
        assertEquals(3, control.selectedIndex)
        assertEquals(UiText.Raw("High"), chosen.status)
        assertSame(sel, DeviceCardModels.withSelectorLevel(sel, 70))
    }

    @Test
    fun optimisticFollowsTheCommandKind() {
        val toggle = m.fromDevice(device(switchTypeVal = 0, status = "Off"))
        assertTrue(DeviceCardModels.optimistic(toggle, DeviceCommand(DeviceCommand.Kind.SWITCH, 1, flag = true)).isOn)
        val d = dimmer(level = 10)
        assertEquals(70, DeviceCardModels.optimistic(d, DeviceCommand(DeviceCommand.Kind.DIMMER, 1, 70)).level!!.raw)
        val sel = m.fromDevice(device(switchTypeVal = 18, status = "Set Level: 10 %") {
            put("LevelNames", "Off|Low|Mid|High"); put("LevelInt", 10)
        })
        // the selector arg is the level minus 10
        val chosen = DeviceCardModels.optimistic(sel, DeviceCommand(DeviceCommand.Kind.SELECTOR, 1, 20))
        assertEquals(3, (chosen.controls.single() as DeviceControl.Selector).selectedIndex)
        assertSame(d, DeviceCardModels.optimistic(d, DeviceCommand(DeviceCommand.Kind.BLIND, 1, 35)))
    }

    private fun lamp(level: Int = 40) =
        m.fromDevice(device(subType = "RGB", switchTypeVal = 7) { put("LevelInt", level); put("MaxDimLevel", 100) })

    @Test
    fun withColorValueSetsTheColourOnTheModelAndTheSwatchAndKeepsTheRest() {
        val before = lamp()
        val after = DeviceCardModels.withColorValue(before, ColorValue.Rgb(0xFF336699.toInt()), null)
        assertEquals(0xFF336699.toInt(), after.lampColor)
        assertEquals(DeviceControl.ColorSwatch(0xFF336699.toInt()), after.controls.filterIsInstance<DeviceControl.ColorSwatch>().single())
        assertEquals(before.copy(lampColor = after.lampColor, controls = after.controls), after)
        assertEquals(before.controls.first(), after.controls.first())
        assertEquals(before.level, after.level)
        assertEquals(before.cellState, after.cellState)
    }

    @Test
    fun withColorValueNullClearsTheColour() {
        val coloured = DeviceCardModels.withColorValue(lamp(), ColorValue.Rgb(0xFF336699.toInt()), null)
        val white = DeviceCardModels.withColorValue(coloured, null, null)
        assertNull(white.lampColor)
        assertEquals(DeviceControl.ColorSwatch(null), white.controls.filterIsInstance<DeviceControl.ColorSwatch>().single())
    }

    private fun swatch(m: DeviceUiModel) = m.controls.filterIsInstance<DeviceControl.ColorSwatch>().single()

    @Test
    fun anRgbPreviewClearsTheKelvinOfAWhiteLamp() {
        val white = lamp().let { it.copy(controls = it.controls.map { c -> if (c is DeviceControl.ColorSwatch) DeviceControl.ColorSwatch(null, c.mode, 100) else c }) }
        val after = DeviceCardModels.withColorValue(white, ColorValue.Rgb(0xFF336699.toInt()), null)
        assertNull(swatch(after).kelvin)
        assertEquals(0xFF336699.toInt(), swatch(after).color)
    }

    @Test
    fun aKelvinPreviewSetsTheKelvinAndClearsTheColour() {
        val coloured = DeviceCardModels.withColorValue(lamp(), ColorValue.Rgb(0xFF336699.toInt()), null)
        val after = DeviceCardModels.withColorValue(coloured, ColorValue.Kelvin(30), null)
        assertEquals(30, swatch(after).kelvin)
        assertNull(swatch(after).color)
        assertNull(after.lampColor)
    }

    @Test
    fun aWhitePreviewShowsTheNeutralWhite() {
        val after = DeviceCardModels.withColorValue(lamp(), ColorValue.Rgb(-1), null)
        assertNull(swatch(after).color)
        assertEquals(50, swatch(after).kelvin)
    }

    @Test
    fun withColorValueAndALevelMovesTheLevelToo() {
        val after = DeviceCardModels.withColorValue(lamp(40), ColorValue.Rgb(0xFF336699.toInt()), 70)
        assertEquals(70, after.level!!.raw)
        assertEquals(0xFF336699.toInt(), after.lampColor)
    }

    @Test
    fun withColorValueLeavesADeviceWithoutASwatchAlone() {
        val dim = dimmer()
        assertSame(dim, DeviceCardModels.withColorValue(dim, ColorValue.Rgb(0xFF336699.toInt()), null))
    }

    @Test
    fun withColorValueKeepsTheModeOfTheSwatch() {
        val ww = m.fromDevice(device(subType = "RGBWW", switchTypeVal = 7) { put("LevelInt", 40); put("MaxDimLevel", 100) })
        val after = DeviceCardModels.withColorValue(ww, ColorValue.Rgb(0xFF336699.toInt()), null)
        assertEquals(
            DeviceControl.ColorSwatch(0xFF336699.toInt(), ColorLightMode.RGBWW),
            after.controls.filterIsInstance<DeviceControl.ColorSwatch>().single()
        )
    }

    @Test
    fun withColorValueNullAndNullClearsBothColourAndKelvin() {
        val white = lamp().let { it.copy(controls = it.controls.map { c -> if (c is DeviceControl.ColorSwatch) DeviceControl.ColorSwatch(0xFF336699.toInt(), c.mode, 30) else c }, lampColor = 0xFF336699.toInt()) }
        val after = DeviceCardModels.withColorValue(white, null, null)
        assertNull(after.lampColor)
        assertNull(swatch(after).color)
        assertNull(swatch(after).kelvin)
    }

    @Test
    fun withColorValueAppliesANonNullLevel() {
        val after = DeviceCardModels.withColorValue(lamp(40), ColorValue.Kelvin(30), 80)
        assertEquals(80, after.level!!.raw)
        assertEquals(30, swatch(after).kelvin)
    }

    @Test
    fun withColorValueReturnsTheSameInstanceWithoutASwatch() {
        val dim = dimmer()
        assertSame(dim, DeviceCardModels.withColorValue(dim, ColorValue.Kelvin(30), 50))
    }

    @Test
    fun withColorValueWhiteRgbIsKelvin50AndNoLampColor() {
        val after = DeviceCardModels.withColorValue(lamp(), ColorValue.Rgb(ColorCommands.WHITE), null)
        assertEquals(50, swatch(after).kelvin)
        assertNull(swatch(after).color)
        assertNull(after.lampColor)
    }
}
