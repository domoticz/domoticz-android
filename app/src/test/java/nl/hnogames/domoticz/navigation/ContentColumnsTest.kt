package nl.hnogames.domoticz.navigation

import nl.hnogames.domoticz.ui.energy.EnergyAdapter
import org.junit.Assert.assertEquals
import org.junit.Test

class ContentColumnsTest {
    @Test fun theContentIsTheWindowWithoutThePane() {
        assertEquals(800, ContentColumns.contentWidthDp(800, 0))
        assertEquals(720, ContentColumns.contentWidthDp(800, 80))
        assertEquals(0, ContentColumns.contentWidthDp(60, 80))
    }

    @Test fun thePaneIncludesTheStartSideInset() {
        assertEquals(80, ContentColumns.paneWidthDp(160, 0, 2f, true))
        assertEquals(128, ContentColumns.paneWidthDp(160, 96, 2f, true))
        // a screen width that already leaves the inset out must not lose it twice
        assertEquals(80, ContentColumns.paneWidthDp(160, 96, 2f, false))
    }

    @Test fun withoutAPaneTheColumnsFollowTabletAndOrientation() {
        for (width in listOf(320, 1200)) {
            assertEquals(2, ContentColumns.staggered(isTablet = false, portrait = true, contentDp = width, hasPane = false))
            assertEquals(3, ContentColumns.staggered(isTablet = false, portrait = false, contentDp = width, hasPane = false))
            assertEquals(3, ContentColumns.staggered(isTablet = true, portrait = true, contentDp = width, hasPane = false))
            assertEquals(4, ContentColumns.staggered(isTablet = true, portrait = false, contentDp = width, hasPane = false))
        }
    }

    @Test fun theEnergyPageHasTwoColumnsFrom600dp() {
        assertEquals(1, EnergyAdapter.spanCount(ContentColumns.contentWidthDp(679, 80)))
        assertEquals(2, EnergyAdapter.spanCount(ContentColumns.contentWidthDp(680, 80)))
    }

    @Test fun nextToAPaneOnlyWhatFits() {
        fun tablet(width: Int) = ContentColumns.staggered(isTablet = true, portrait = false, contentDp = width, hasPane = true)
        assertEquals(2, tablet(360))
        assertEquals(3, tablet(520))
        assertEquals(4, tablet(680))
        assertEquals(4, tablet(880))
        assertEquals(2, tablet(100))
        // never more than without a pane
        assertEquals(2, ContentColumns.staggered(isTablet = false, portrait = true, contentDp = 880, hasPane = true))
    }
}
