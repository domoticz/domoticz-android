package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceSpanSizeLookupTest {
    private fun span(
        position: Int,
        headerCount: Int = 1,
        itemCount: Int = 10,
        spanCount: Int = 2,
        isAd: Boolean = false,
        adShown: Boolean = false,
        tileSpan: Int = 1,
        listMode: Boolean = false,
    ) = DeviceSpanSizeLookup.spanSize(position, headerCount, itemCount, spanCount, isAd, adShown, tileSpan, listMode)

    @Test
    fun theHeaderTakesTheFullRow() {
        assertEquals(2, span(0))
        assertEquals(3, span(0, spanCount = 3, listMode = true))
    }

    @Test
    fun withoutAHeaderPositionZeroIsAnItem() {
        assertEquals(1, span(0, headerCount = 0))
        assertEquals(2, span(0, headerCount = 0, tileSpan = 2))
    }

    @Test
    fun aShownAdTakesTheFullRowAndAHiddenOneOneCell() {
        assertEquals(3, span(2, spanCount = 3, isAd = true, adShown = true))
        assertEquals(1, span(2, spanCount = 3, isAd = true, adShown = false))
        // the ad stays one cell in list mode when hidden and full when shown
        assertEquals(2, span(2, isAd = true, adShown = true, listMode = true))
    }

    @Test
    fun aCardIsAsWideAsItsTileSpanButNotWiderThanTheRow() {
        assertEquals(1, span(3, tileSpan = 1))
        assertEquals(2, span(3, tileSpan = 2))
        assertEquals(2, span(3, spanCount = 3, tileSpan = 2))
        assertEquals(1, span(3, spanCount = 1, tileSpan = 2))
    }

    @Test
    fun listModeGivesEveryCardOneCell() {
        assertEquals(1, span(3, tileSpan = 2, listMode = true))
        assertEquals(1, span(3, spanCount = 2, tileSpan = 2, listMode = true))
    }

    @Test
    fun aMissingItemTakesOneCell() {
        assertEquals(1, span(11, itemCount = 10, tileSpan = 2))
        assertEquals(1, span(5, tileSpan = 0))
    }

    @Test
    fun thePositionCountsTheHeader() {
        // position 1 is item 0 behind one header; item 9 is the last one
        assertEquals(2, span(1, itemCount = 10, isAd = true, adShown = true))
        assertEquals(1, span(10, itemCount = 10))
        assertEquals(1, span(11, itemCount = 10))
    }
}
