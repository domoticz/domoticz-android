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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLayoutSpecTest {
    private fun spec(
        bucket: WidgetBucket,
        kind: WidgetButtonKind = WidgetButtonKind.ON_OFF,
        needsApp: Boolean = false,
        level: Int? = null,
        hasNotice: Boolean = false
    ) = WidgetLayoutSpec.spec(bucket, kind, needsApp, level, hasNotice)

    @Test
    fun noBucketHasATogglePill() {
        assertEquals(setOf("NONE", "BLIND_ROW", "BLIND_OPEN_CLOSE"), WidgetControls.values().map { it.name }.toSet())
    }

    @Test
    fun theBlindRowIsOnTallPanelLargeAndXlForABlindThatCanBeSent() {
        val withRow = setOf(TALL, PANEL, LARGE, XL)
        for (bucket in WidgetBucket.values()) for (kind in WidgetButtonKind.values()) for (needsApp in listOf(false, true)) {
            val expected = bucket in withRow && kind == WidgetButtonKind.BLIND_STOP && !needsApp
            assertEquals("$bucket $kind $needsApp", expected, spec(bucket, kind, needsApp).showBlindRow)
        }
    }

    @Test
    fun wideHasOpenAndCloseOnlyForABlindThatCanBeSent() {
        for (kind in WidgetButtonKind.values()) for (needsApp in listOf(false, true)) {
            val s = spec(WIDE, kind, needsApp)
            val expected = kind == WidgetButtonKind.BLIND_STOP && !needsApp
            assertEquals("$kind $needsApp", expected, s.showBlindOpenClose)
            assertEquals("$kind $needsApp", false, s.showBlindRow)
            assertEquals(if (expected) WidgetControls.BLIND_OPEN_CLOSE else WidgetControls.NONE, s.controls)
        }
        for (bucket in WidgetBucket.values()) if (bucket != WIDE) {
            assertEquals(bucket.name, false, spec(bucket, WidgetButtonKind.BLIND_STOP).showBlindOpenClose)
        }
    }

    @Test
    fun theNoticeIsADotInSmallNarrowRowAndWideAndALineElsewhere() {
        for (bucket in WidgetBucket.values()) {
            val dot = bucket == SMALL || bucket == NARROW || bucket == ROW || bucket == WIDE
            assertEquals(bucket.name, if (dot) WidgetNoticeMode.DOT else WidgetNoticeMode.LINE, spec(bucket).notice)
        }
    }

    @Test
    fun extrasLinesPerBucket() {
        assertEquals(0, spec(SMALL).extrasMaxLines)
        assertEquals(0, spec(ROW).extrasMaxLines)
        assertEquals(1, spec(NARROW).extrasMaxLines)
        assertEquals(1, spec(WIDE).extrasMaxLines)
        assertEquals(1, spec(SQUARE).extrasMaxLines)
        assertEquals(4, spec(TALL).extrasMaxLines)
        assertEquals(4, spec(PANEL).extrasMaxLines)
        // with the blind row the right column of PANEL has room for two
        assertEquals(2, spec(PANEL, WidgetButtonKind.BLIND_STOP).extrasMaxLines)
        assertEquals(4, spec(PANEL, WidgetButtonKind.BLIND_STOP, needsApp = true).extrasMaxLines)
        assertEquals(4, spec(TALL, WidgetButtonKind.BLIND_STOP).extrasMaxLines)
        assertEquals(6, spec(LARGE).extrasMaxLines)
        assertEquals(WidgetLayoutSpec.ALL_EXTRAS, spec(XL).extrasMaxLines)
    }

    @Test
    fun squareDropsTheExtrasWhenTheNoticeIsShown() {
        assertEquals(1, spec(SQUARE).extrasMaxLines)
        assertEquals(1, spec(SQUARE, hasNotice = false).extrasMaxLines)
        assertEquals(0, spec(SQUARE, hasNotice = true).extrasMaxLines)
        // every other bucket keeps its extras next to the notice
        for (bucket in WidgetBucket.values()) if (bucket != SQUARE) {
            assertEquals(bucket.name, spec(bucket).extrasMaxLines, spec(bucket, hasNotice = true).extrasMaxLines)
        }
        assertTrue(WidgetLayoutSpec.splitColumns(listOf("a"), spec(SQUARE, hasNotice = true).extrasMaxLines, 1)[0].isEmpty())
    }

    @Test
    fun onlySquareJoinsTheExtrasInOneLine() {
        for (bucket in WidgetBucket.values()) assertEquals(bucket.name, bucket != SQUARE, spec(bucket).extrasStacked)
    }

    @Test
    fun extrasUseTwoColumnsInLargeAndXlOnly() {
        for (bucket in WidgetBucket.values()) {
            assertEquals(bucket.name, if (bucket == LARGE || bucket == XL) 2 else 1, spec(bucket).extrasColumns)
        }
    }

    @Test
    fun lastUpdateFromSquareUp() {
        for (bucket in WidgetBucket.values()) {
            val expected = bucket !in setOf(SMALL, NARROW, ROW, WIDE)
            assertEquals(bucket.name, expected, spec(bucket).showLastUpdate)
        }
    }

    @Test
    fun theLevelBarNeedsALevelAndIsNotInSmallRowAndWide() {
        for (bucket in WidgetBucket.values()) {
            val has = bucket !in setOf(SMALL, ROW, WIDE)
            assertEquals(bucket.name, has, spec(bucket, level = 40).showLevelBar)
            assertFalse(bucket.name, spec(bucket, level = null).showLevelBar)
        }
        assertTrue(spec(LARGE, level = 0).showLevelBar)
    }

    @Test
    fun theValueIsAlwaysStrongAndTheNameFromRowUp() {
        for (bucket in WidgetBucket.values()) {
            val e = WidgetLayoutSpec.emphasis(bucket)
            assertTrue(bucket.name, e.status)
            assertEquals(bucket.name, bucket != SMALL && bucket != NARROW, e.title)
        }
    }

    @Test
    fun splitColumnsWithOneColumnIsTheCappedList() {
        assertEquals(listOf(listOf("a", "b")), WidgetLayoutSpec.splitColumns(listOf("a", "b", "c"), 2, 1))
    }

    @Test
    fun splitColumnsFillsTheFirstColumnFirst() {
        assertEquals(listOf(listOf("a", "b"), listOf("c", "d")), WidgetLayoutSpec.splitColumns(listOf("a", "b", "c", "d"), 6, 2))
        // an odd count: the first column gets the extra one
        assertEquals(listOf(listOf("a", "b"), listOf("c")), WidgetLayoutSpec.splitColumns(listOf("a", "b", "c"), 6, 2))
        assertEquals(listOf(listOf("a"), emptyList<String>()), WidgetLayoutSpec.splitColumns(listOf("a"), 6, 2))
    }

    @Test
    fun splitColumnsCapsBeforeSplitting() {
        val extras = (1..9).map { "e$it" }
        assertEquals(listOf(listOf("e1", "e2", "e3"), listOf("e4", "e5")), WidgetLayoutSpec.splitColumns(extras, 5, 2))
        assertEquals(listOf(listOf("e1", "e2", "e3", "e4", "e5"), listOf("e6", "e7", "e8", "e9")),
            WidgetLayoutSpec.splitColumns(extras, WidgetLayoutSpec.ALL_EXTRAS, 2))
    }

    @Test
    fun splitColumnsOfNothing() {
        assertEquals(listOf(emptyList<String>()), WidgetLayoutSpec.splitColumns(emptyList(), 4, 1))
        assertEquals(listOf(emptyList<String>(), emptyList<String>()), WidgetLayoutSpec.splitColumns(emptyList(), 4, 2))
        assertEquals(listOf(emptyList<String>(), emptyList<String>()), WidgetLayoutSpec.splitColumns(listOf("a"), 0, 2))
    }
}
