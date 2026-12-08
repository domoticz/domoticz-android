package nl.hnogames.domoticz.ads

import org.junit.Assert.assertEquals
import org.junit.Test

class AdSpanSizeLookupTest {
    @Test
    fun shownAd_takesFullRow() = assertEquals(3, AdSpanSizeLookup.spanSize(1, 3, 10, isAdItem = true, adShown = true))

    @Test
    fun hiddenAd_takesOneCell() = assertEquals(1, AdSpanSizeLookup.spanSize(1, 3, 10, isAdItem = true, adShown = false))

    @Test
    fun normalItem_takesOneCell() = assertEquals(1, AdSpanSizeLookup.spanSize(2, 3, 10, isAdItem = false, adShown = true))

    @Test
    fun outOfRange_takesOneCell() {
        assertEquals(1, AdSpanSizeLookup.spanSize(-1, 3, 10, isAdItem = true, adShown = true))
        assertEquals(1, AdSpanSizeLookup.spanSize(10, 3, 10, isAdItem = true, adShown = true))
    }
}
