package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderBudgetTest {
    private fun bytes(s: RenderBudget.Size) = s.width.toLong() * s.height * 4

    @Test fun smallWidgetIsDpTimesDensity() {
        val s = RenderBudget.size(250f, 110f, 2f, 1080, 2400)!!
        assertEquals(500, s.width)
        assertEquals(220, s.height)
    }

    @Test fun textScaleKeepsTextSizeAfterRetryDownscale() {
        val view = (250f - 16f) * 2f
        for (scale in floatArrayOf(1f, 0.7f, 0.5f, 0.3f)) {
            val s = RenderBudget.size(250f - 16f, 110f, 2f, 1080, 2400, scale)!!
            val k = RenderBudget.textScale(s.width, view)
            // text px in the bitmap times the view/bitmap stretch = the text px at full size
            assertEquals(11f * 2f * 1.3f, 11f * 2f * 1.3f * k * (view / s.width), 1e-3f)
        }
        assertEquals(1f, RenderBudget.textScale(468, 468f), 0f)
        assertEquals(0.5f, RenderBudget.textScale(234, 468f), 1e-6f)
        assertEquals(1f, RenderBudget.textScale(0, 468f), 0f)
        assertEquals(1f, RenderBudget.textScale(100, Float.NaN), 0f)
    }

    @Test fun invalidSizesGiveNull() {
        assertNull(RenderBudget.size(0f, 100f, 2f))
        assertNull(RenderBudget.size(100f, -1f, 2f))
        assertNull(RenderBudget.size(100f, 100f, 0f))
        assertNull(RenderBudget.size(Float.NaN, 100f, 2f))
        assertNull(RenderBudget.size(100f, Float.POSITIVE_INFINITY, 2f))
        assertNull(RenderBudget.size(100f, 100f, 2f, scale = 0f))
    }

    @Test fun neverOverTheSideCapNorTheByteCap() {
        val s = RenderBudget.size(5000f, 3000f, 3f)!!
        assertTrue(s.width <= ChartRenderer.MAX_RENDER_SIDE && s.height <= ChartRenderer.MAX_RENDER_SIDE)
        assertTrue(bytes(s) <= RenderBudget.MAX_BYTES)
    }

    @Test fun byteCapKeepsTheAspectRatio() {
        val s = RenderBudget.size(1000f, 500f, 3f, 3000, 3000)!!
        assertTrue(bytes(s) <= RenderBudget.MAX_BYTES)
        assertEquals(2.0, s.width.toDouble() / s.height, 0.02)
    }

    @Test fun screenBoundsTheLongerSide() {
        val s = RenderBudget.size(2000f, 100f, 1f, 800, 480)!!
        assertEquals(800, s.width)
    }

    @Test fun retryScaleIsSmallerAndNeverBigger() {
        val first = RenderBudget.size(300f, 150f, 3f, 1080, 2400)!!
        val half = RenderBudget.size(300f, 150f, 3f, 1080, 2400, 0.5f)!!
        assertTrue(half.width < first.width && half.height < first.height)
        val bigger = RenderBudget.size(300f, 150f, 3f, 1080, 2400, 4f)!!
        assertEquals(first.width, bigger.width)
    }

    @Test fun tinySizeIsAtLeastOnePixel() {
        val s = RenderBudget.size(0.1f, 0.1f, 1f)
        assertNotNull(s)
        assertEquals(1, s!!.width)
        assertEquals(1, s.height)
    }
}
