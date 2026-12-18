package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Test

class CompareArgsTest {
    @Test
    fun cleanExtras() {
        val a = CompareArgs.parse("compare", intArrayOf(4, 2, 9), "counter", "week")
        assertEquals(listOf(4, 2, 9), a.idxs)
        assertEquals("counter", a.type)
        assertEquals("week", a.range)
    }

    @Test
    fun badIdxsAreDroppedAndDeduped() {
        assertEquals(listOf(3, 5), CompareArgs.parse("compare", intArrayOf(0, 3, -1, 3, 5, 5, Int.MIN_VALUE), "temp", "day").idxs)
    }

    @Test
    fun capsAtEight() {
        val a = CompareArgs.parse("compare", IntArray(12) { it + 1 }, "temp", "day")
        assertEquals(PaletteSlots.MAX_COMPARE, a.idxs.size)
        assertEquals((1..8).toList(), a.idxs)
        // duplicates do not use up the cap
        assertEquals(8, CompareArgs.parse("compare", intArrayOf(1, 1, 2, 2, 3, 4, 5, 6, 7, 8, 9), "temp", "day").idxs.size)
    }

    @Test
    fun garbageGivesAnEmptySelectionAndDefaults() {
        val none = CompareArgs.parse(null, null, null, null)
        assertEquals(emptyList<Int>(), none.idxs)
        assertEquals("temp", none.type)
        assertEquals("day", none.range)
        assertEquals(emptyList<Int>(), CompareArgs.parse("compare", intArrayOf(), " ", "").idxs)
        assertEquals(emptyList<Int>(), CompareArgs.parse("compare", intArrayOf(0, -4), "temp", "day").idxs)
        assertEquals(emptyList<Int>(), CompareArgs.parse("graph", intArrayOf(1, 2), "temp", "day").idxs)
        assertEquals(emptyList<Int>(), CompareArgs.parse("COMPARE", intArrayOf(1, 2), "temp", "day").idxs)
        assertEquals("temp", CompareArgs.parse("compare", null, "", "x").type)
    }
}
