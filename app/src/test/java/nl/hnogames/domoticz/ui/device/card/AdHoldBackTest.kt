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

    /** Moves [from] to [to] and checks that replaying the reported adjacent moves on a copy gives the same list. */
    private fun moveAd(list: MutableList<String>, from: Int, to: Int): List<List<Int>> {
        val original = ArrayList(list)
        val moves = AdHoldBack.moveKeepingAd(list, from, to) { it == "ad" }.map { it.toList() }
        assertEquals(list, replay(original, moves))
        return moves
    }

    private fun replay(original: List<String>, moves: List<List<Int>>): List<String> {
        val copy = ArrayList(original)
        moves.forEach { java.util.Collections.swap(copy, it[0], it[1]) }
        return copy
    }

    @Test
    fun moveKeepingAdSkipsTheAdWhenDraggedAcrossIt() {
        val list = arrayListOf("a", "ad", "b", "c")
        moveAd(list, 0, 3)
        assertEquals(listOf("b", "ad", "c", "a"), list)
        val back = arrayListOf("a", "ad", "b", "c")
        moveAd(back, 3, 0)
        assertEquals(listOf("c", "ad", "a", "b"), back)
    }

    @Test
    fun moveKeepingAdSkipsTheAdInALongerList() {
        val last = arrayListOf("a", "ad", "b", "c", "d")
        moveAd(last, 4, 0)
        assertEquals(listOf("d", "ad", "a", "b", "c"), last)
        val middle = arrayListOf("a", "ad", "b", "c", "d")
        moveAd(middle, 2, 0)
        assertEquals(listOf("b", "ad", "a", "c", "d"), middle)
    }

    @Test
    fun moveKeepingAdMovesPlainlyWithoutCrossing() {
        val list = arrayListOf("a", "ad", "b", "c")
        assertEquals(listOf(listOf(2, 3)), moveAd(list, 2, 3))
        assertEquals(listOf("a", "ad", "c", "b"), list)
    }

    @Test
    fun moveKeepingAdWithoutAnAdIsAPlainMove() {
        val none = arrayListOf("a", "b", "c")
        moveAd(none, 2, 0)
        assertEquals(listOf("c", "a", "b"), none)
    }

    @Test
    fun moveKeepingAdWithTheAdFirst() {
        val list = arrayListOf("ad", "a", "b", "c")
        moveAd(list, 3, 1)
        assertEquals(listOf("ad", "c", "a", "b"), list)
    }

    @Test
    fun moveKeepingAdOntoTheAdSlotIsANetNoOp() {
        // Index 1 -> 0 swaps with the ad at 0, then the ad is walked back: the list ends unchanged (two moves).
        val list = arrayListOf("ad", "a", "b", "c")
        val moves = moveAd(list, 1, 0)
        assertEquals(listOf("ad", "a", "b", "c"), list)
        assertEquals(2, moves.size)
    }
}
