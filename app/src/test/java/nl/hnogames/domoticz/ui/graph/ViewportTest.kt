package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewportTest {
    private val d0 = 1_780_000_000_000L
    private val day = 24 * 3_600_000L
    private val d1 = d0 + day
    private fun full() = Viewport(d0, d1)

    @Test
    fun startsOnTheWholeData() {
        val v = full()
        assertEquals(d0, v.start)
        assertEquals(d1, v.end)
        assertFalse(v.isZoomed)
    }

    @Test
    fun pinchKeepsTheFocusTimeInPlace() {
        for (focusFraction in listOf(0.1, 0.25, 0.5, 0.9)) {
            val v = full()
            val focus = d0 + (focusFraction * day).toLong()
            val z = v.pinch(focus, 4.0)
            assertEquals(day / 4, z.span)
            assertTrue(z.isZoomed)
            val before = (focus - v.start).toDouble() / v.span
            val after = (focus - z.start).toDouble() / z.span
            assertEquals(before, after, 1e-6)
        }
    }

    @Test
    fun pinchTwiceStaysOnTheFocus() {
        val focus = d0 + day / 3
        val z = full().pinch(focus, 2.0).pinch(focus, 3.0)
        assertEquals(day / 6, z.span)
        assertEquals(1.0 / 3, (focus - z.start).toDouble() / z.span, 1e-6)
    }

    @Test
    fun pinchOutAndInClampToTheData() {
        val z = full().pinch(d0 + day / 2, 0.25)
        assertEquals(d0, z.start)
        assertEquals(d1, z.end)
        val zoomed = full().pinch(d0 + day / 2, 8.0)
        val out = zoomed.pinch(zoomed.start + zoomed.span / 2, 0.01)
        assertEquals(d0, out.start)
        assertEquals(d1, out.end)
        assertFalse(out.isZoomed)
    }

    @Test
    fun zoomingOutAtAnEdgeSlidesTheWindowBackInside() {
        val z = full().pinch(d0 + 1000, 10.0).pinch(d0 + 1000, 0.5)
        assertTrue(z.start >= d0 && z.end <= d1)
        assertEquals(day / 5, z.span)
    }

    @Test
    fun minimumSpan() {
        val z = full().pinch(d0 + day / 2, 1e9)
        assertEquals(Viewport.DEFAULT_MIN_SPAN, z.span)
        val tiny = Viewport(d0, d0 + 60_000L).pinch(d0 + 30_000L, 100.0)
        assertEquals(60_000L, tiny.span) // data shorter than the minimum: the data span rules
        val custom = Viewport(d0, d1, minSpan = 3_600_000L).pinch(d0 + day / 2, 1e9)
        assertEquals(3_600_000L, custom.span)
    }

    @Test
    fun panClampsAtBothEnds() {
        val z = full().pinch(d0 + day / 2, 4.0)
        val late = z.panBy(10 * day)
        assertEquals(d1, late.end)
        assertEquals(z.span, late.span)
        val early = z.panBy(-10 * day)
        assertEquals(d0, early.start)
        assertEquals(z.span, early.span)
        val mid = z.panBy(1000)
        assertEquals(z.start + 1000, mid.start)
        assertEquals(full().start, full().panBy(5 * day).start) // unzoomed: nothing to pan
    }

    @Test
    fun draggingRightShowsEarlierTimes() {
        val z = full().pinch(d0 + day / 2, 4.0)
        val dragged = z.panByPixels(100.0, 1000.0)
        assertEquals(z.start - z.span / 10, dragged.start)
        assertEquals(z.span, dragged.span)
        assertEquals(z.start, z.panByPixels(100.0, 0.0).start)
    }

    @Test
    fun resetGivesTheWholeDataBack() {
        val z = full().pinch(d0 + day / 2, 8.0).panBy(day / 20)
        assertTrue(z.isZoomed)
        val r = z.reset()
        assertEquals(d0, r.start)
        assertEquals(d1, r.end)
        assertFalse(r.isZoomed)
    }

    @Test
    fun badScaleChangesNothing() {
        val z = full().pinch(d0 + day / 2, 2.0)
        for (s in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val p = z.pinch(d0 + day / 2, s)
            assertEquals(z.start, p.start)
            assertEquals(z.end, p.end)
        }
    }

    @Test
    fun newDataKeepsAFittingWindowAndClampsOtherwise() {
        val z = full().pinch(d0 + day / 2, 4.0)
        val same = z.withData(d0, d1 + day)
        assertEquals(z.start, same.start)
        assertEquals(z.end, same.end)
        val shifted = z.withData(d1, d1 + day)
        assertEquals(d1, shifted.start)
        assertTrue(shifted.end <= d1 + day)
    }

    @Test
    fun withDataOnAnUnzoomedViewFollowsTheNewData() {
        val v = full().withData(d0, d1 + day)
        assertFalse(v.isZoomed)
        assertEquals(d0, v.start)
        assertEquals(d1 + day, v.end)
        val moved = full().withData(d0 + day, d1 + 2 * day)
        assertEquals(d0 + day, moved.start)
        assertEquals(d1 + 2 * day, moved.end)
    }
}
