package nl.hnogames.domoticz.ui.sun

import org.junit.Assert.assertEquals
import org.junit.Test

class SunBandColorsTest {
    private val day = 0xFFFFFFFF.toInt()
    private val night = 0xFF000000.toInt()

    @Test
    fun endpoints() {
        assertEquals(day, SunBandColors.mix(day, night, 0f))
        assertEquals(night, SunBandColors.mix(day, night, 1f))
        assertEquals(day, SunBandColors.forPhase(Phase.DAY, day, night))
        assertEquals(night, SunBandColors.forPhase(Phase.NIGHT, day, night))
    }

    @Test
    fun twilightPhasesAtQuarterSteps() {
        assertEquals(0xFFBFBFBF.toInt(), SunBandColors.forPhase(Phase.CIVIL, day, night))
        assertEquals(0xFF808080.toInt(), SunBandColors.forPhase(Phase.NAUTICAL, day, night))
        assertEquals(0xFF404040.toInt(), SunBandColors.forPhase(Phase.ASTRO, day, night))
    }

    @Test
    fun interpolatesEachChannelAndAlpha() {
        val a = 0x00FF0000
        val b = 0xFF0000FF.toInt()
        assertEquals(0x80800080.toInt(), SunBandColors.mix(a, b, 0.5f))
    }

    @Test
    fun fractionIsClamped() {
        assertEquals(night, SunBandColors.mix(day, night, 2f))
        assertEquals(day, SunBandColors.mix(day, night, -1f))
    }
}
