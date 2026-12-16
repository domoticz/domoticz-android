package nl.hnogames.domoticz.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavSelectionMigrationTest {
    @Test
    fun nothingStoredStaysNull() {
        assertNull(NavSelectionMigration.addEntry(null, "Energy"))
    }

    @Test
    fun titleIsAdded() {
        assertEquals(setOf("Dashboard", "Plans", "Energy"), NavSelectionMigration.addEntry(setOf("Dashboard", "Plans"), "Energy"))
    }

    @Test
    fun addingTwiceChangesNothing() {
        val once = NavSelectionMigration.addEntry(setOf("Dashboard"), "Energy")!!
        assertNull(NavSelectionMigration.addEntry(once, "Energy"))
    }

    @Test
    fun emptySelectionIsUnchanged() {
        assertNull(NavSelectionMigration.addEntry(emptySet(), "Energy"))
    }
}
