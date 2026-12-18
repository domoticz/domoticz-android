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

    @Test fun chartViewWithoutFooterAtFontScale1() {
        // 250x110: width 250-16; height 110-16 - 16*1.17 (18.72) - 4
        val v = RenderBudget.chartView(250f, 110f, 1f, false)!!
        assertEquals(234f, v.widthDp, 1e-3f)
        assertEquals(71.28f, v.heightDp, 1e-2f)
    }

    @Test fun chartViewFooterTakesItsLineOnlyWhenVisible() {
        val without = RenderBudget.chartView(250f, 110f, 1f, false)!!
        val with = RenderBudget.chartView(250f, 110f, 1f, true)!!
        // 11sp * 1.17 = 12.87dp
        assertEquals(12.87f, without.heightDp - with.heightDp, 1e-2f)
        assertEquals(58.41f, with.heightDp, 1e-2f)
        assertEquals(without.widthDp, with.widthDp, 0f)
    }

    @Test fun chartViewLinesGrowWithFontScale() {
        val v = RenderBudget.chartView(250f, 110f, 1.3f, true)!!
        // 110-16-4 = 90; title 16*1.3*1.17 = 24.336; footer 11*1.3*1.17 = 16.731
        assertEquals(48.933f, v.heightDp, 1e-2f)
    }

    @Test fun chartViewNullWhenNothingIsLeft() {
        assertNull(RenderBudget.chartView(250f, 40f, 1f, true))
        assertNull(RenderBudget.chartView(16f, 110f, 1f, false))
        assertNull(RenderBudget.chartView(Float.NaN, 110f, 1f, false))
    }

    @Test fun textScaleIsOneForABitmapAtViewSize() {
        assertEquals(1f, RenderBudget.textScale(468, 143, 468f, 143f), 1e-6f)
    }

    @Test fun textScaleFollowsTheHeightWhenTheBitmapIsTallerThanTheView() {
        // bitmap 468x132 into a 468x106 view (a footer the old estimate missed): fitCenter shrinks by 106/132, so text must grow
        assertEquals(132f / 106f, RenderBudget.textScale(468, 132, 468f, 106f), 1e-5f)
    }

    @Test fun textScaleFollowsTheWidthWhenWidthLimited() {
        assertEquals(2f, RenderBudget.textScale(200, 50, 100f, 100f), 1e-6f)
    }

    @Test fun textScaleBadInputGivesOne() {
        assertEquals(1f, RenderBudget.textScale(0, 10, 468f, 100f), 0f)
        assertEquals(1f, RenderBudget.textScale(100, 0, 468f, 100f), 0f)
        assertEquals(1f, RenderBudget.textScale(100, 10, Float.NaN, 100f), 0f)
        assertEquals(1f, RenderBudget.textScale(100, 10, 100f, 0f), 0f)
    }

    @Test fun retriesKeepTheOnScreenTextSize() {
        // 250x110 widget, font 1.0, no footer, density 2: view 234x71.28dp = 468x142.56px
        val v = RenderBudget.chartView(250f, 110f, 1f, false)!!
        val viewW = v.widthDp * 2f
        val viewH = v.heightDp * 2f
        // the bitmap has the view's width and floors the height, the sizes are floored
        val expected = mapOf(1f to Pair(468, 142), 0.7f to Pair(327, 99), 0.5f to Pair(234, 71), 0.3f to Pair(140, 42))
        for ((scale, wh) in expected) {
            val s = RenderBudget.size(v.widthDp, v.heightDp, 2f, 1080, 2400, scale)!!
            assertEquals(wh.first, s.width)
            assertEquals(wh.second, s.height)
            val k = RenderBudget.textScale(s.width, s.height, viewW, viewH)
            // a retry at this scale is stretched back up, so its text is drawn at that fraction of its size
            assertEquals(scale, k, 0.01f)
        }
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
