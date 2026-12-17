package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLayoutSpecTest {
    private val large = setOf(WidgetBucket.LARGE, WidgetBucket.PANEL, WidgetBucket.XL)

    private fun spec(
        bucket: WidgetBucket,
        kind: WidgetButtonKind = WidgetButtonKind.ON_OFF,
        needsApp: Boolean = false,
        level: Int? = null
    ) = WidgetLayoutSpec.spec(bucket, kind, needsApp, level)

    @Test
    fun noBucketHasATogglePill() {
        assertEquals(setOf("NONE", "BLIND_ROW"), WidgetControls.values().map { it.name }.toSet())
        for (bucket in WidgetBucket.values()) for (kind in WidgetButtonKind.values()) for (needsApp in listOf(false, true)) {
            val controls = spec(bucket, kind, needsApp).controls
            assertTrue("$bucket $kind", controls == WidgetControls.NONE || controls == WidgetControls.BLIND_ROW)
        }
    }

    @Test
    fun theBlindRowIsOnlyOnLargeForABlindThatCanBeSent() {
        for (bucket in WidgetBucket.values()) for (kind in WidgetButtonKind.values()) for (needsApp in listOf(false, true)) {
            val expected = bucket in large && kind == WidgetButtonKind.BLIND_STOP && !needsApp
            assertEquals("$bucket $kind $needsApp", expected, spec(bucket, kind, needsApp).showBlindRow)
        }
    }

    @Test
    fun theNoticeIsADotOnlyInSmallAndRow() {
        for (bucket in WidgetBucket.values()) {
            val dot = bucket == WidgetBucket.SMALL || bucket == WidgetBucket.ROW
            assertEquals(bucket.name, if (dot) WidgetNoticeMode.DOT else WidgetNoticeMode.LINE, spec(bucket).notice)
        }
    }

    @Test
    fun noticeAndExtrasAreBothShownFromWideUp() {
        for (bucket in listOf(WidgetBucket.WIDE, WidgetBucket.TALL, WidgetBucket.SQUARE, WidgetBucket.LARGE, WidgetBucket.NARROW, WidgetBucket.PANEL, WidgetBucket.XL)) {
            val s = spec(bucket)
            assertEquals(bucket.name, WidgetNoticeMode.LINE, s.notice)
            assertTrue(bucket.name, s.extrasMaxLines > 0)
        }
        assertEquals(0, spec(WidgetBucket.SMALL).extrasMaxLines)
        assertEquals(0, spec(WidgetBucket.ROW).extrasMaxLines)
    }

    @Test
    fun extrasLinesAndStacking() {
        assertEquals(3, spec(WidgetBucket.WIDE).extrasMaxLines)
        assertEquals(2, spec(WidgetBucket.SQUARE).extrasMaxLines)
        assertEquals(4, spec(WidgetBucket.LARGE).extrasMaxLines)
        assertEquals(WidgetLayoutSpec.ALL_EXTRAS, spec(WidgetBucket.TALL).extrasMaxLines)
        assertTrue(spec(WidgetBucket.WIDE).extrasStacked)
        assertTrue(spec(WidgetBucket.TALL).extrasStacked)
        assertFalse(spec(WidgetBucket.SQUARE).extrasStacked)
    }

    @Test
    fun lastUpdateOnTallAndLargeOnly() {
        for (bucket in WidgetBucket.values()) {
            assertEquals(bucket.name, bucket in large || bucket == WidgetBucket.TALL || bucket == WidgetBucket.NARROW, spec(bucket).showLastUpdate)
        }
    }

    @Test
    fun theLevelBarIsOnLargeWhenThereIsALevel() {
        for (bucket in WidgetBucket.values()) {
            assertEquals(bucket.name, bucket in large, spec(bucket, level = 40).showLevelBar)
            assertFalse(bucket.name, spec(bucket, level = null).showLevelBar)
        }
        assertTrue(spec(WidgetBucket.LARGE, level = 0).showLevelBar)
    }

    @Test
    fun valueFirstBucketsEmphasiseTheStatus() {
        assertEquals(WidgetEmphasis(title = false, status = true), WidgetLayoutSpec.emphasis(WidgetBucket.SMALL))
        assertEquals(WidgetEmphasis(title = false, status = true), WidgetLayoutSpec.emphasis(WidgetBucket.TALL))
        assertEquals(WidgetEmphasis(title = true, status = false), WidgetLayoutSpec.emphasis(WidgetBucket.ROW))
        assertEquals(WidgetEmphasis(title = true, status = false), WidgetLayoutSpec.emphasis(WidgetBucket.WIDE))
        assertEquals(WidgetEmphasis(title = true, status = true), WidgetLayoutSpec.emphasis(WidgetBucket.SQUARE))
        assertEquals(WidgetEmphasis(title = true, status = true), WidgetLayoutSpec.emphasis(WidgetBucket.LARGE))
    }
}
