package nl.hnogames.domoticz.preference

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PrefChoiceTest {
    private val entries = listOf("Dashboard", "Scenes", "Switches")

    @Test fun checkedIndicesFollowTheStoredSet() {
        assertArrayEquals(intArrayOf(0, 2), PrefChoice.checkedIndices(setOf("Switches", "Dashboard"), entries))
        assertArrayEquals(intArrayOf(), PrefChoice.checkedIndices(emptySet(), entries))
        assertArrayEquals(intArrayOf(), PrefChoice.checkedIndices(null, entries))
        assertArrayEquals(intArrayOf(1), PrefChoice.checkedIndices(setOf("Scenes", "Gone"), entries))
    }

    @Test fun mergeStoresTheCheckedTitles() {
        assertEquals(setOf("Scenes", "Switches"), PrefChoice.merge(setOf("Dashboard"), entries, intArrayOf(1, 2)))
        assertEquals(emptySet<String>(), PrefChoice.merge(null, entries, intArrayOf()))
    }

    @Test fun mergeKeepsStoredValuesThatAreNoEntries() {
        assertEquals(setOf("Gone", "Scenes"), PrefChoice.merge(setOf("Gone", "Dashboard"), entries, intArrayOf(1)))
    }

    @Test fun mergeIgnoresOutOfRangeIndices() {
        assertEquals(setOf("Dashboard"), PrefChoice.merge(null, entries, intArrayOf(0, 3, -1)))
    }
}
