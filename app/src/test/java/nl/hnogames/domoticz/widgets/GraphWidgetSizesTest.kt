package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class GraphWidgetSizesTest {
    @Test fun largestAreaOfTheReportedSizes() {
        val sizes = listOf(WidgetDp(110f, 250f), WidgetDp(250f, 110f), WidgetDp(300f, 120f))
        assertEquals(WidgetDp(300f, 120f), GraphWidgetSizes.pick(sizes, 1, 2, 3, 4, false))
    }

    @Test fun unusableReportedSizesAreSkipped() {
        val sizes = listOf(WidgetDp(0f, 100f), WidgetDp(Float.NaN, 100f), WidgetDp(200f, 90f))
        assertEquals(WidgetDp(200f, 90f), GraphWidgetSizes.pick(sizes, 1, 2, 3, 4, true))
    }

    @Test fun withoutSizesPortraitUsesMinWidthAndMaxHeight() =
        assertEquals(WidgetDp(110f, 250f), GraphWidgetSizes.pick(null, 110, 250, 80, 250, false))

    @Test fun withoutSizesLandscapeUsesMaxWidthAndMinHeight() =
        assertEquals(WidgetDp(250f, 80f), GraphWidgetSizes.pick(emptyList(), 110, 250, 80, 250, true))

    @Test fun nothingReportedGivesTheTargetSize() {
        assertEquals(GraphWidgetSizes.DEFAULT, GraphWidgetSizes.pick(null, 0, 0, 0, 0, false))
        assertEquals(WidgetDp(250f, 110f), GraphWidgetSizes.DEFAULT)
    }
}
