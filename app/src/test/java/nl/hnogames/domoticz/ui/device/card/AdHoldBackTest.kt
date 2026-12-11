package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AdHoldBackTest {
    private fun hold() = AdHoldBack<String> { it == "ad" }

    @Test
    fun holdsTheAdUntilItIsLoaded() {
        val h = hold()
        val list = arrayListOf("a", "ad", "b")
        val held = h.hold(list, true) { false }
        assertEquals(listOf("a", "b"), held)
        assertEquals("ad", h.pending)
        assertEquals(listOf("a", "ad", "b"), list)
    }

    @Test
    fun keepsTheListWhenLoadedInactiveOrWithoutAd() {
        val h = hold()
        val list = arrayListOf("a", "ad")
        assertSame(list, h.hold(list, true) { true })
        assertSame(list, h.hold(list, false) { error("not asked") })
        val none = arrayListOf("a")
        assertSame(none, h.hold(none, true) { error("not asked") })
        assertNull(h.pending)
    }

    @Test
    fun arrivedGivesTheAdOnce() {
        val h = hold()
        h.hold(arrayListOf("a", "ad"), true) { false }
        assertEquals("ad", h.arrived())
        assertNull(h.arrived())
    }

    @Test
    fun aDragDefersTheInsertUntilItEnds() {
        val h = hold()
        h.hold(arrayListOf("a", "ad"), true) { false }
        h.dragStarted()
        assertNull(h.arrived())
        assertTrue(h.dragActive)
        assertEquals("ad", h.dragEnded())
        assertNull(h.dragEnded())
    }

    @Test
    fun aDragEndWithoutAnArrivalInsertsNothing() {
        val h = hold()
        h.hold(arrayListOf("a", "ad"), true) { false }
        h.dragStarted()
        assertNull(h.dragEnded())
        assertEquals("ad", h.pending)
    }

    @Test
    fun releaseGivesTheHeldAd() {
        val h = hold()
        h.hold(arrayListOf("a", "ad"), true) { false }
        assertEquals("ad", h.release())
        assertNull(h.pending)
    }

    @Test
    fun restoreAdPutsALostAdAtIndexOne() {
        val result = arrayListOf("a", "b")
        assertTrue(AdHoldBack.restoreAd(result, listOf("a", "ad", "b")) { it == "ad" })
        assertEquals(listOf("a", "ad", "b"), result)
    }

    @Test
    fun restoreAdIntoAnEmptyOrShortResult() {
        val empty = arrayListOf<String>()
        assertTrue(AdHoldBack.restoreAd(empty, listOf("ad")) { it == "ad" })
        assertEquals(listOf("ad"), empty)
    }

    @Test
    fun restoreAdLeavesAResultWithTheAdOrDataWithout() {
        val has = arrayListOf("a", "ad")
        assertFalse(AdHoldBack.restoreAd(has, listOf("a", "ad")) { it == "ad" })
        val no = arrayListOf("a")
        assertFalse(AdHoldBack.restoreAd(no, listOf("a", "b")) { it == "ad" })
        assertFalse(AdHoldBack.restoreAd(no, null) { it == "ad" })
        assertEquals(listOf("a"), no)
    }
}
