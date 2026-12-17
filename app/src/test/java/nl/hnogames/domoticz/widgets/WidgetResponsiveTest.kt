package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.widgets.WidgetBucket.LARGE
import nl.hnogames.domoticz.widgets.WidgetBucket.NARROW
import nl.hnogames.domoticz.widgets.WidgetBucket.PANEL
import nl.hnogames.domoticz.widgets.WidgetBucket.ROW
import nl.hnogames.domoticz.widgets.WidgetBucket.SMALL
import nl.hnogames.domoticz.widgets.WidgetBucket.SQUARE
import nl.hnogames.domoticz.widgets.WidgetBucket.TALL
import nl.hnogames.domoticz.widgets.WidgetBucket.WIDE
import nl.hnogames.domoticz.widgets.WidgetBucket.XL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetResponsiveTest {
    private fun bucket(w: Float, h: Float) = WidgetResponsive.entryFor(w, h).bucket

    private val sweep = (0..600 step 5).map { it.toFloat() }

    @Test
    fun everyBucketHasAnEntryAndTheSizesAreDistinct() {
        val entries = WidgetResponsive.entries()
        assertEquals(WidgetBucket.values().toSet(), entries.map { it.bucket }.toSet())
        assertEquals(entries.size, entries.map { it.widthDp to it.heightDp }.toSet().size)
        // RemoteViews(Map) takes at most 16 sizes
        assertTrue(entries.size in 1..16)
    }

    @Test
    fun theChosenEntryDominatesEveryEntryThatFits() {
        val tol = WidgetResponsive.FIT_TOLERANCE_DP
        for (w in sweep) for (h in sweep) {
            val chosen = WidgetResponsive.entryFor(w, h)
            for (e in WidgetResponsive.entries()) {
                if (e.widthDp <= w + tol && e.heightDp <= h + tol) {
                    assertTrue("${w}x$h chose ${chosen.bucket} but ${e.bucket} fits larger",
                        chosen.widthDp >= e.widthDp && chosen.heightDp >= e.heightDp)
                }
            }
        }
    }

    @Test
    fun growingNeverGivesASmallerEntry() {
        for (w in sweep) for (h in sweep) {
            val a = WidgetResponsive.entryFor(w, h)
            val b = WidgetResponsive.entryFor(w + 5f, h)
            val c = WidgetResponsive.entryFor(w, h + 5f)
            for (g in listOf(b, c)) assertTrue("${w}x$h", g.widthDp >= a.widthDp && g.heightDp >= a.heightDp)
        }
    }

    @Test
    fun spotChecks() {
        val table = listOf(
            Triple(80f, 110f, SMALL), Triple(176f, 110f, ROW), Triple(368f, 110f, WIDE), Triple(80f, 250f, NARROW),
            Triple(155f, 185f, SQUARE), Triple(176f, 390f, TALL), Triple(240f, 185f, PANEL), Triple(400f, 185f, PANEL),
            Triple(320f, 280f, LARGE), Triple(320f, 390f, XL)
        )
        for ((w, h, expected) in table) assertEquals("${w}x$h", expected, bucket(w, h))
    }

    @Test
    fun theMinimumSizeOf110IsNotOnABoundary() {
        for (e in WidgetResponsive.entries()) {
            assertNotEquals(110f, e.widthDp)
            assertNotEquals(110f, e.heightDp)
        }
    }

    @Test
    fun anEntryFitsWithinTheToleranceButNotBeyond() {
        assertEquals(ROW, bucket(100f - WidgetResponsive.FIT_TOLERANCE_DP, 40f))
        assertEquals(SMALL, bucket(100f - WidgetResponsive.FIT_TOLERANCE_DP - 0.1f, 40f))
        assertEquals(SQUARE, bucket(100f, 140f - WidgetResponsive.FIT_TOLERANCE_DP))
        assertNotEquals(SQUARE, bucket(100f, 140f - WidgetResponsive.FIT_TOLERANCE_DP - 0.1f))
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
        assertEquals(SQUARE, portrait.bucket)
        assertEquals(ROW, landscape.bucket)
        assertNotEquals(portrait, landscape)
    }
}
