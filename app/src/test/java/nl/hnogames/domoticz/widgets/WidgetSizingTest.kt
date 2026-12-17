package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.widgets.WidgetSizing.Layout
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetSizingTest {
    private fun layout(w: Int, h: Int) = WidgetSizing.layoutFor(w, h)

    @Test
    fun tinyBelow110InBothDimensions() {
        assertEquals(Layout.TINY, layout(109, 109))
        assertEquals(Layout.TINY, layout(40, 109))
        // 110 in one dimension is no longer 1x1
        assertEquals(Layout.COMPACT, layout(110, 109))
        assertEquals(Layout.COMPACT, layout(109, 110))
    }

    @Test
    fun smallBucketSplitsOnAspectRatio() {
        // width < 150 && height < 220 (vertical) or height < 150 && width < 220 (horizontal)
        assertEquals(Layout.DETAILED, layout(149, 219)) // 1.47: vertical
        assertEquals(Layout.COMPACT, layout(219, 149))
        assertEquals(Layout.COMPACT, layout(149, 149)) // square counts as horizontal here
    }

    @Test
    fun smallBucketBoundaries150And220() {
        // width 150 leaves the first small rule, and height 149 / width 219 stays in the second
        assertEquals(Layout.COMPACT, layout(219, 149))
        // width 220 leaves the second rule; 220x149 is clearly horizontal
        assertEquals(Layout.STANDARD, layout(220, 149))
        // height 150 leaves the second rule, 149x220 leaves the first
        assertEquals(Layout.DETAILED, layout(149, 220))
        assertEquals(Layout.DETAILED, layout(150, 219))
    }

    @Test
    fun mediumNeedsNearlySquareAndUnder250() {
        assertEquals(Layout.MEDIUM, layout(200, 200))
        assertEquals(Layout.MEDIUM, layout(249, 249))
        assertEquals(Layout.DETAILED, layout(250, 250))
    }

    @Test
    fun aspectRatioEdgesOf0Point8And1Point2AreStillMedium() {
        assertEquals(Layout.MEDIUM, layout(200, 160)) // 0.8
        assertEquals(Layout.MEDIUM, layout(200, 240)) // 1.2
        assertEquals(Layout.STANDARD, layout(200, 159)) // below 0.8
        assertEquals(Layout.DETAILED, layout(200, 241)) // above 1.2
    }

    @Test
    fun largeWidgetsFollowOrientation() {
        assertEquals(Layout.STANDARD, layout(400, 150))
        assertEquals(Layout.DETAILED, layout(200, 400))
        assertEquals(Layout.DETAILED, layout(300, 300)) // square but large
    }

    @Test
    fun unknownHeightCountsAsSquare() {
        assertEquals(1.0f, WidgetSizing.aspectRatio(100, 0), 0f)
        assertEquals(Layout.TINY, layout(100, 0))
    }
}
