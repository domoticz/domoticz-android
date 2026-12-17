package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLayoutSpecTest {
    private fun controls(layout: WidgetBucket, kind: WidgetButtonKind, needsApp: Boolean = false, width: Int = 200) =
        WidgetLayoutSpec.controls(layout, kind, needsApp, width)

    @Test
    fun onStateUsesTheTintedContainerAndPill() {
        assertEquals(WidgetTone.ON, WidgetTone.of(true))
        assertEquals(WidgetTone.OFF, WidgetTone.of(false))
        assertNotEquals(WidgetTone.ON.container, WidgetTone.OFF.container)
        assertNotEquals(WidgetTone.ON.pill, WidgetTone.OFF.pill)
        assertEquals(R.drawable.widget_icon_background_on, WidgetTone.ON.container)
        assertEquals(R.color.widget_on_primary_container, WidgetTone.ON.iconColor)
        assertEquals(R.color.widget_on_surface_variant, WidgetTone.OFF.iconColor)
    }

    @Test
    fun tinyHasNoButtons() {
        for (kind in WidgetButtonKind.values()) assertEquals(WidgetControls.NONE, controls(WidgetBucket.SMALL, kind))
    }

    @Test
    fun toggleablesGetOnePillFromCompactUp() {
        for (layout in listOf(WidgetBucket.ROW, WidgetBucket.SQUARE, WidgetBucket.WIDE, WidgetBucket.TALL, WidgetBucket.LARGE)) {
            assertEquals(WidgetControls.TOGGLE, controls(layout, WidgetButtonKind.ON_OFF))
            assertEquals(WidgetControls.TOGGLE, controls(layout, WidgetButtonKind.SINGLE))
            assertEquals(WidgetControls.NONE, controls(layout, WidgetButtonKind.NONE))
        }
    }

    @Test
    fun aProtectedDeviceWithoutPasscodeHasNoButtons() {
        for (layout in WidgetBucket.values()) assertEquals(WidgetControls.NONE, controls(layout, WidgetButtonKind.ON_OFF, needsApp = true))
        assertEquals(WidgetControls.NONE, controls(WidgetBucket.TALL, WidgetButtonKind.BLIND_STOP, needsApp = true, width = 200))
    }

    @Test
    fun blindsGetTheRowOnlyWhereThreeButtonsFit() {
        assertEquals(WidgetControls.BLIND_ROW, controls(WidgetBucket.TALL, WidgetButtonKind.BLIND_STOP, width = WidgetLayoutSpec.BLIND_ROW_MIN_WIDTH_DP))
        assertEquals(WidgetControls.STOP, controls(WidgetBucket.TALL, WidgetButtonKind.BLIND_STOP, width = WidgetLayoutSpec.BLIND_ROW_MIN_WIDTH_DP - 1))
        for (layout in listOf(WidgetBucket.ROW, WidgetBucket.SQUARE, WidgetBucket.WIDE)) {
            assertEquals(WidgetControls.STOP, controls(layout, WidgetButtonKind.BLIND_STOP, width = 300))
        }
        assertEquals(WidgetControls.BLIND_ROW, controls(WidgetBucket.LARGE, WidgetButtonKind.BLIND_STOP, width = 300))
        assertEquals(WidgetControls.NONE, controls(WidgetBucket.SMALL, WidgetButtonKind.BLIND_STOP, width = 300))
    }

    @Test
    fun noticeIsADotInTinyAndCompactAndALineElsewhere() {
        assertEquals(WidgetNoticeMode.DOT, WidgetLayoutSpec.noticeMode(WidgetBucket.SMALL))
        assertEquals(WidgetNoticeMode.DOT, WidgetLayoutSpec.noticeMode(WidgetBucket.ROW))
        for (layout in listOf(WidgetBucket.SQUARE, WidgetBucket.WIDE, WidgetBucket.TALL)) {
            assertEquals(WidgetNoticeMode.LINE, WidgetLayoutSpec.noticeMode(layout))
        }
    }

    @Test
    fun dotBucketsLightTheDotOnlyForANoticeOrFooter() {
        for (layout in listOf(WidgetBucket.SMALL, WidgetBucket.ROW)) {
            assertEquals(WidgetLines(null, null, false), WidgetLayoutSpec.lines(layout, null, null, "Battery 80%"))
            assertEquals(WidgetLines(null, null, true), WidgetLayoutSpec.lines(layout, "Couldn't reach server", null, null))
            assertEquals(WidgetLines(null, null, true), WidgetLayoutSpec.lines(layout, null, "Offline, last update 10:00", null))
        }
    }

    @Test
    fun oneLineBucketsShowTheWarningElseTheData() {
        for (layout in listOf(WidgetBucket.SQUARE, WidgetBucket.WIDE)) {
            assertEquals(
                WidgetLines("Couldn't reach server • Offline", null, false),
                WidgetLayoutSpec.lines(layout, "Couldn't reach server", "Offline", "Battery 80%")
            )
            assertEquals(WidgetLines(null, "Battery 80%", false), WidgetLayoutSpec.lines(layout, null, null, "Battery 80%"))
            assertEquals(WidgetLines(null, null, false), WidgetLayoutSpec.lines(layout, null, null, ""))
        }
    }

    @Test
    fun detailedShowsBoth() {
        val lines = WidgetLayoutSpec.lines(WidgetBucket.TALL, null, "Updated 10:00", "Battery 80%")
        assertEquals("Updated 10:00", lines.notice)
        assertEquals("Battery 80%", lines.extra)
        assertFalse(lines.dot)
        assertNull(WidgetLayoutSpec.lines(WidgetBucket.TALL, null, null, null).notice)
        assertTrue(WidgetLayoutSpec.lines(WidgetBucket.TALL, "x", null, null).notice == "x")
    }
}
