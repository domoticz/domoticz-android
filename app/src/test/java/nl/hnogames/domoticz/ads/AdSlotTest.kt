package nl.hnogames.domoticz.ads

import nl.hnogames.domoticz.ads.AdSlot.ADS_IDX
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AdSlotTest {
    private fun with(list: ArrayList<Int>?, showAds: Boolean = true) =
        AdSlot.withAd(list, showAds, { AdSlot.isAd(it) }, { ADS_IDX })

    @Test
    fun adsIdx_isStable() {
        assertEquals(-9998, ADS_IDX)
        assertTrue(AdSlot.isAd(ADS_IDX))
        assertFalse(AdSlot.isAd(1))
    }

    @Test
    fun nullAndEmpty_areUnchanged() {
        assertNull(with(null))
        val empty = ArrayList<Int>()
        assertSame(empty, with(empty))
        assertTrue(empty.isEmpty())
    }

    @Test
    fun premium_returnsSameList() {
        val list = arrayListOf(1, 2, 3)
        assertSame(list, with(list, showAds = false))
        assertEquals(listOf(1, 2, 3), list)
    }

    @Test
    fun oneItem_adIsAppended() {
        assertEquals(listOf(1, ADS_IDX), with(arrayListOf(1)))
    }

    @Test
    fun onlyAdItem_returnsJustTheAd() {
        assertEquals(listOf(ADS_IDX), with(arrayListOf(ADS_IDX)))
    }

    @Test
    fun nullElement_returnsOriginalList() {
        val list = arrayListOf<String?>("a", null, "b")
        val result = AdSlot.withAd(list, true, { it!!.isEmpty() }, { "ad" })
        assertSame(list, result)
    }

    @Test
    fun nItems_adAtIndexOne() {
        assertEquals(listOf(1, ADS_IDX, 2, 3, 4), with(arrayListOf(1, 2, 3, 4)))
    }

    @Test
    fun existingAd_isNotDuplicated() {
        val result = with(arrayListOf(1, 2, ADS_IDX, 3))!!
        assertEquals(listOf(1, ADS_IDX, 2, 3), result)
        assertEquals(1, result.count { AdSlot.isAd(it) })
        // applying it again is stable
        assertEquals(result, with(result))
    }

    @Test
    fun originalListIsNotModified() {
        val list = arrayListOf(1, 2)
        with(list)
        assertEquals(listOf(1, 2), list)
    }

    @Test
    fun afterSort_adIsAtIndexOne() {
        val sorted = arrayListOf(3, 1, 2)
        assertEquals(listOf(3, ADS_IDX, 1, 2), AdSlot.reinsertAfterSort(sorted, ADS_IDX))
    }

    @Test
    fun afterSort_noAdOrEmptyInsertsNothing() {
        assertEquals(listOf(3, 1), AdSlot.reinsertAfterSort(arrayListOf(3, 1), null))
        assertTrue(AdSlot.reinsertAfterSort(ArrayList<Int>(), ADS_IDX).isEmpty())
    }

    @Test
    fun afterSort_oneItemAppendsAd() {
        assertEquals(listOf(5, ADS_IDX), AdSlot.reinsertAfterSort(arrayListOf(5), ADS_IDX))
    }

    @Test
    fun sortIds_excludeAd() {
        assertEquals(listOf("3", "1", "2"), AdSlot.sortIds(listOf(3, ADS_IDX, 1, 2)) { it })
    }
}
