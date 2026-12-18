package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompareSelectionTest {
    @Test
    fun anchorIsFirstAndAlwaysIn() {
        assertEquals(listOf(5, 2, 3), CompareSelection.normalize(listOf(2, 5, 3), 5))
        assertEquals(listOf(5), CompareSelection.normalize(emptyList(), 5))
        assertEquals(listOf(2, 3), CompareSelection.normalize(listOf(2, 3, 2, 0, -1), null))
    }

    @Test
    fun toggleAddsAtTheEndAndRemoves() {
        val added = CompareSelection.toggle(listOf(5), 7, 5)
        assertEquals(listOf(5, 7), added.selection)
        assertFalse(added.refused)
        val removed = CompareSelection.toggle(listOf(5, 7, 9), 7, 5)
        assertEquals(listOf(5, 9), removed.selection)
        assertFalse(removed.refused)
    }

    @Test
    fun theAnchorCannotBeRemoved() {
        val r = CompareSelection.toggle(listOf(5, 7), 5, 5)
        assertEquals(listOf(5, 7), r.selection)
        assertFalse(r.refused)
        // without an anchor every device can go, also the last
        assertEquals(emptyList<Int>(), CompareSelection.toggle(listOf(5), 5, null).selection)
    }

    @Test
    fun theNinthDeviceIsRefused() {
        val eight = (1..8).toList()
        val r = CompareSelection.toggle(eight, 9, 1)
        assertTrue(r.refused)
        assertEquals(eight, r.selection)
        // removing one makes room again
        val freed = CompareSelection.toggle(eight, 8, 1)
        assertEquals((1..7).toList(), freed.selection)
        assertEquals((1..7).toList() + 9, CompareSelection.toggle(freed.selection, 9, 1).selection)
    }

    @Test
    fun anchorCountsInTheLimit() {
        val seven = listOf(2, 3, 4, 5, 6, 7, 8)
        // the anchor is added in front: 8 in all, so no 9th
        assertEquals(listOf(1) + seven, CompareSelection.normalize(seven, 1))
        assertTrue(CompareSelection.toggle(seven, 9, 1).refused)
    }

    @Test
    fun anOverlongOrDirtyListIsCapped() {
        assertEquals((1..8).toList(), CompareSelection.normalize((1..12).toList(), null))
        assertEquals(listOf(3), CompareSelection.toggle(listOf(3), 0, null).selection)
        assertEquals(listOf(3), CompareSelection.toggle(listOf(3), -5, null).selection)
    }
}
