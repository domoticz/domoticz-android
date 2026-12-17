package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.widgets.WidgetSizing.Layout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetResponsiveTest {
    private fun layout(w: Float, h: Float) = WidgetResponsive.entryFor(w, h).layout

    @Test
    fun everyBucketHasAnEntryAndTheSizesAreDistinct() {
        val entries = WidgetResponsive.entries()
        assertEquals(Layout.values().toSet(), entries.map { it.layout }.toSet())
        assertEquals(entries.size, entries.map { it.widthDp to it.heightDp }.toSet().size)
        // RemoteViews(Map) takes between 1 and 16 sizes
        assertTrue(entries.size in 1..16)
    }

    @Test
    fun typicalLauncherSizesPickTheBucketOfTheFallbackPicker() {
        // 1x1, 2x1, 2x2 and 1x2 as launchers report them (dp)
        assertEquals(Layout.TINY, layout(57f, 72f))
        assertEquals(Layout.COMPACT, layout(130f, 57f))
        assertEquals(Layout.MEDIUM, layout(146f, 146f))
        assertEquals(Layout.DETAILED, layout(57f, 150f))
        assertEquals(Layout.DETAILED, layout(150f, 230f))
        // 4x2: clearly horizontal
        assertEquals(Layout.STANDARD, layout(270f, 130f))
        assertEquals(WidgetSizing.layoutFor(57, 72), layout(57f, 72f))
        assertEquals(WidgetSizing.layoutFor(130, 57), layout(130f, 57f))
        assertEquals(WidgetSizing.layoutFor(270, 130), layout(270f, 130f))
    }

    @Test
    fun aSpaceSmallerThanEveryEntryUsesTheSmallest() {
        assertEquals(Layout.TINY, layout(30f, 30f))
    }

    @Test
    fun theWideDetailedEntryIsWideEnoughForTheBlindRow() {
        val wide = WidgetResponsive.entries().filter { it.layout == Layout.DETAILED }.maxByOrNull { it.widthDp }!!
        assertTrue(wide.widthDp >= WidgetLayoutSpec.BLIND_ROW_MIN_WIDTH_DP)
        val narrow = WidgetResponsive.entries().filter { it.layout == Layout.DETAILED }.minByOrNull { it.widthDp }!!
        assertTrue(narrow.widthDp < WidgetLayoutSpec.BLIND_ROW_MIN_WIDTH_DP)
    }
}
