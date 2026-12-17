package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.widgets.WidgetLayout.COMPACT
import nl.hnogames.domoticz.widgets.WidgetLayout.DETAILED
import nl.hnogames.domoticz.widgets.WidgetLayout.MEDIUM
import nl.hnogames.domoticz.widgets.WidgetLayout.STANDARD
import nl.hnogames.domoticz.widgets.WidgetLayout.TINY
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetLayoutPickerTest {
    private fun assertPick(expected: WidgetLayout, w: Int, h: Int) =
        assertEquals("${w}x$h", expected, WidgetLayoutPicker.pick(w, h))

    @Test
    fun noSizeGivesMedium() = assertPick(MEDIUM, 0, 0)

    @Test
    fun oneByOneIsTiny() {
        assertPick(TINY, 40, 40)
        assertPick(TINY, 109, 109)
    }

    @Test
    fun aWideStripIsCompact() = assertPick(COMPACT, 110, 40)

    @Test
    fun aNarrowColumnIsDetailed() = assertPick(DETAILED, 40, 180)

    @Test
    fun aTwoByTwoIsMedium() = assertPick(MEDIUM, 180, 180)

    @Test
    fun aWideShortWidgetIsStandard() = assertPick(STANDARD, 300, 100)

    @Test
    fun aTallNarrowWidgetIsDetailed() = assertPick(DETAILED, 100, 300)

    @Test
    fun aLargeSquareIsDetailed() = assertPick(DETAILED, 300, 300)

    @Test
    fun aWideTwoRowWidgetIsStandard() = assertPick(STANDARD, 260, 200)

    @Test
    fun theSmallThresholdIsExclusiveAt110() {
        assertPick(TINY, 109, 109)
        assertPick(COMPACT, 110, 109)
        assertPick(COMPACT, 109, 110)
    }

    @Test
    fun theStripThresholdsAre150And220() {
        // w < 150 and h < 220
        assertPick(DETAILED, 149, 219)
        assertPick(DETAILED, 149, 220) // out of the strip rule, tall, so detailed through the aspect
        // h < 150 and w < 220
        assertPick(COMPACT, 219, 149)
        assertPick(STANDARD, 220, 149)
        assertPick(MEDIUM, 150, 150)
    }

    @Test
    fun theAspectEdgesOfTheStripAre1Point2() {
        // aspect = 120 / 100 = 1.2 is not above 1.2
        assertPick(COMPACT, 100, 120)
        assertPick(DETAILED, 100, 121)
    }

    @Test
    fun theMediumAspectEdgesAre0Point8And1Point2() {
        assertPick(MEDIUM, 200, 160) // 0.8
        assertPick(STANDARD, 200, 159)
        assertPick(MEDIUM, 200, 240) // 1.2
        assertPick(DETAILED, 200, 241)
    }

    @Test
    fun theMediumLimitIs250() {
        assertPick(MEDIUM, 249, 249)
        // a square from 250 up is not medium any more, and not clearly wide or tall either
        assertPick(DETAILED, 250, 250)
        assertPick(DETAILED, 249, 250)
    }
}
