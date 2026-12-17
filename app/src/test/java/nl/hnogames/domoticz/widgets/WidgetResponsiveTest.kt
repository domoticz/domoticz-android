package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.widgets.WidgetBucket.LARGE
import nl.hnogames.domoticz.widgets.WidgetBucket.ROW
import nl.hnogames.domoticz.widgets.WidgetBucket.SMALL
import nl.hnogames.domoticz.widgets.WidgetBucket.SQUARE
import nl.hnogames.domoticz.widgets.WidgetBucket.TALL
import nl.hnogames.domoticz.widgets.WidgetBucket.WIDE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetResponsiveTest {
    private fun bucket(w: Float, h: Float) = WidgetResponsive.entryFor(w, h).bucket

    @Test
    fun everyBucketHasAnEntryAndTheSizesAreDistinct() {
        val entries = WidgetResponsive.entries()
        assertEquals(WidgetBucket.values().toSet(), entries.map { it.bucket }.toSet())
        assertEquals(entries.size, entries.map { it.widthDp to it.heightDp }.toSet().size)
        // RemoteViews(Map) takes at most 16 sizes; the design allows 8
        assertTrue(entries.size in 1..8)
    }

    @Test
    fun spotChecks() {
        val table = listOf(
            Triple(80f, 100f, SMALL), Triple(130f, 100f, ROW), Triple(200f, 100f, WIDE), Triple(350f, 90f, WIDE),
            Triple(80f, 190f, TALL), Triple(150f, 280f, TALL), Triple(140f, 150f, SQUARE),
            Triple(280f, 190f, LARGE), Triple(220f, 300f, LARGE)
        )
        for ((w, h, expected) in table) assertEquals("${w}x$h", expected, bucket(w, h))
    }

    @Test
    fun anEntryFitsWithinTheToleranceButNotBeyond() {
        assertEquals(ROW, bucket(110f - WidgetResponsive.FIT_TOLERANCE_DP, 40f))
        assertEquals(SMALL, bucket(110f - WidgetResponsive.FIT_TOLERANCE_DP - 0.1f, 40f))
        assertEquals(SQUARE, bucket(110f, 110f - WidgetResponsive.FIT_TOLERANCE_DP))
        assertNotEquals(SQUARE, bucket(110f, 110f - WidgetResponsive.FIT_TOLERANCE_DP - 0.1f))
    }

    @Test
    fun aSpaceSmallerThanEveryEntryUsesTheSmallest() {
        assertEquals(SMALL, bucket(30f, 30f))
        assertEquals(SMALL, bucket(0f, 0f))
        assertEquals(WidgetResponsive.entries().first(), WidgetResponsive.entryFor(30f, 30f))
    }

    @Test
    fun portraitAndLandscapeOfOneWidgetCanDiffer() {
        // a 2x2 widget: minWidth x maxHeight in portrait, maxWidth x minHeight in landscape
        val portrait = WidgetResponsive.entryFor(110f, 220f)
        val landscape = WidgetResponsive.entryFor(220f, 110f)
        assertEquals(TALL, portrait.bucket)
        assertEquals(WIDE, landscape.bucket)
        assertNotEquals(portrait, landscape)
    }
}
