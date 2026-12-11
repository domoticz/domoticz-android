package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.Level
import nl.hnogames.domoticz.ui.device.card.DeviceCardActions
import nl.hnogames.domoticz.ui.device.detail.DetailFixtures as F
import org.junit.Assert.assertEquals
import org.junit.Test

class LevelSliderMathTest {
    @Test
    fun theSliderMaxIsTheDeviceMaxCappedAtTheSentLevel() {
        assertEquals(32, LevelSliderMath.sliderMax(32))
        assertEquals(100, LevelSliderMath.sliderMax(100))
        assertEquals(DeviceCardActions.MAX_SENT_LEVEL, LevelSliderMath.sliderMax(255))
    }

    @Test
    fun aMaxOfZeroOrLessMeansOneHundred() {
        assertEquals(100, LevelSliderMath.sliderMax(0))
        assertEquals(100, LevelSliderMath.sliderMax(-4))
    }

    @Test
    fun clampAndRoundToTheStep() {
        assertEquals(0, LevelSliderMath.clampToStep(-3f, 100))
        assertEquals(100, LevelSliderMath.clampToStep(180f, 100))
        assertEquals(41, LevelSliderMath.clampToStep(40.6f, 100))
        assertEquals(40, LevelSliderMath.clampToStep(42f, 100, 10))
        assertEquals(50, LevelSliderMath.clampToStep(45f, 100, 10))
        assertEquals(0, LevelSliderMath.clampToStep(Float.NaN, 100))
        // the top is reachable when it is not a multiple of the step
        assertEquals(32, LevelSliderMath.clampToStep(32f, 32, 5))
        // a step below one counts as one
        assertEquals(7, LevelSliderMath.clampToStep(7.2f, 100, 0))
    }

    @Test
    fun rawAndSliderConvert() {
        assertEquals(30f, LevelSliderMath.toSlider(30, 100), 0f)
        assertEquals(32f, LevelSliderMath.toSlider(40, 32), 0f)
        assertEquals(0f, LevelSliderMath.toSlider(-5, 100), 0f)
        assertEquals(100f, LevelSliderMath.toSlider(200, 255), 0f)
        assertEquals(30, LevelSliderMath.toRaw(30f, 100))
        assertEquals(32, LevelSliderMath.toRaw(99f, 32))
        assertEquals(100, LevelSliderMath.toRaw(150f, 0))
        for (raw in 0..32) assertEquals(raw, LevelSliderMath.toRaw(LevelSliderMath.toSlider(raw, 32), 32))
    }

    @Test
    fun thePercentLabelMatchesTheCardStateText() {
        // the card announces LevelFillMath.percent(level.fraction): 7 of 15 is 47
        assertEquals(47, LevelSliderMath.percent(Level(7, 15, 7f / 15)))
        assertEquals(47, LevelSliderMath.percent(7, 15))
        assertEquals(40, LevelSliderMath.percent(F.dimmer().level!!))
        assertEquals(0, LevelSliderMath.percent(0, 0))
    }

    @Test
    fun theLabelFollowsTheThumbWhenTheDeviceMaxIsAboveTheCap() {
        // max 255: the track is 0..100, so raw 50 is half the track, and the label says so
        assertEquals(50f, LevelSliderMath.toSlider(50, 255), 0f)
        assertEquals(50, LevelSliderMath.percent(50, 255))
        assertEquals(100, LevelSliderMath.percent(100, 255))
        assertEquals(100, LevelSliderMath.percent(255, 255))
        assertEquals(0, LevelSliderMath.percent(-4, 255))
        assertEquals(50, LevelSliderMath.percent(50, 0))
    }

    @Test
    fun theBlindLevelIsNotInverted() {
        val blind = F.blindsPercent().level!!
        assertEquals(30, blind.raw)
        assertEquals(30, LevelSliderMath.percent(blind))
        assertEquals(30f, LevelSliderMath.toSlider(blind.raw, blind.max), 0f)
        assertEquals(100, LevelSliderMath.percent(Level(100, 100, 1f)))
    }
}
