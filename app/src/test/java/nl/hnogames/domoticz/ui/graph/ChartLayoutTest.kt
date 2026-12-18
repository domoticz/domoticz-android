package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartLayoutTest {
    private fun layout(primary: Float?, secondary: Float?, rtl: Boolean = false, w: Float = 400f, h: Float = 200f) =
        ChartLayout.compute(w, h, 8f, 4f, 8f, 4f, 4f, primary, secondary, 10f, 12f, rtl)

    @Test
    fun oneAxisLeavesNoRightGutter() {
        val l = layout(30f, null)
        assertEquals(8f + 30f + 4f, l.plot.left, 0.001f)
        assertEquals(400f - 8f - 4f, l.plot.right, 0.001f) // only the gap of an empty side
        assertNull(l.secondary)
        assertNotNull(l.primary)
        assertTrue(l.primary!!.physicalLeft)
        assertEquals(l.plot.left - 4f, l.primary!!.anchorX, 0.001f)
    }

    @Test
    fun twoAxesTakeBothGutters() {
        val l = layout(30f, 20f)
        assertEquals(42f, l.plot.left, 0.001f)
        assertEquals(400f - 8f - 24f, l.plot.right, 0.001f)
        assertFalse(l.secondary!!.physicalLeft)
        assertEquals(l.plot.right + 4f, l.secondary!!.anchorX, 0.001f)
    }

    @Test
    fun rtlMirrorsTheValueGuttersOnly() {
        val ltr = layout(30f, null)
        val rtl = layout(30f, null, rtl = true)
        assertFalse(rtl.primary!!.physicalLeft)
        assertEquals(ltr.plot.width, rtl.plot.width, 0.001f)
        assertEquals(400f - 8f - 34f, rtl.plot.right, 0.001f)
        assertEquals(12f, rtl.plot.left, 0.001f)
        // the time axis is not mirrored: same place, full plot width left to right
        assertEquals(ltr.timeTop, rtl.timeTop, 0.001f)
        val two = layout(30f, 20f, rtl = true)
        assertTrue(two.secondary!!.physicalLeft)
        assertEquals(8f + 24f, two.plot.left, 0.001f)
    }

    @Test
    fun timeAxisIsAtTheBottom() {
        val l = layout(30f, null)
        assertEquals(200f - 4f, l.timeBottom, 0.001f)
        assertEquals(l.timeBottom - 12f, l.timeTop, 0.001f)
        assertEquals(l.timeTop - 4f, l.plot.bottom, 0.001f)
        assertEquals(4f + 5f, l.plot.top, 0.001f)
    }

    @Test
    fun noAxisAtAllStillHasAPlot() {
        val l = layout(null, null)
        assertTrue(l.hasPlot)
        assertNull(l.primary)
        assertEquals(12f, l.plot.left, 0.001f)
    }

    @Test
    fun aTinyViewHasNoPlot() {
        val l = layout(30f, 30f, w = 70f, h = 40f)
        assertFalse(l.hasPlot)
        assertEquals(0f, l.plot.width, 0.001f)
        assertEquals(0f, l.plot.height, 0.001f)
    }

    @Test
    fun aUnitCaptionTakesRoomAbovePlot() {
        val without = layout(30f, null)
        val with = ChartLayout.compute(400f, 200f, 8f, 4f, 8f, 4f, 4f, 30f, null, 10f, 12f, false, 10f)
        assertEquals(4f + 5f, without.plot.top, 0.001f)
        assertEquals(4f + 10f + 4f, with.plot.top, 0.001f)
        assertEquals(without.plot.bottom, with.plot.bottom, 0.001f)
    }

    @Test
    fun aSmallCaptionKeepsTheHalfLabelRoom() {
        val l = ChartLayout.compute(400f, 200f, 8f, 4f, 8f, 4f, 4f, 30f, null, 20f, 12f, false, 2f)
        assertEquals(4f + 10f, l.plot.top, 0.001f)
    }

    @Test
    fun theGutterDoesNotDependOnTheUnit() {
        // the caption height is all a unit adds; the widths in, and so the plot sides out, are the same
        val a = ChartLayout.compute(400f, 200f, 8f, 4f, 8f, 4f, 4f, 30f, 20f, 10f, 12f, false, 10f)
        val b = ChartLayout.compute(400f, 200f, 8f, 4f, 8f, 4f, 4f, 30f, 20f, 10f, 12f, false, 0f)
        assertEquals(b.plot.left, a.plot.left, 0.001f)
        assertEquals(b.plot.right, a.plot.right, 0.001f)
        assertEquals(b.primary, a.primary)
    }
}
