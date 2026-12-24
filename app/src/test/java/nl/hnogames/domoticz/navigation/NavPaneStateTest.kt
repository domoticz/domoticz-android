package nl.hnogames.domoticz.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavPaneStateTest {
    private val rail = NavPaneState(remembered = false)
    private val sidebar = NavPaneState(remembered = true)
    private val temporary = NavPaneState(remembered = false, temporary = true)

    @Test fun expandedWhenRememberedOrTemporary() {
        assertFalse(rail.expanded)
        assertTrue(sidebar.expanded)
        assertTrue(temporary.expanded)
    }

    @Test fun toggleChangesTheSavedChoice() {
        assertEquals(sidebar, rail.toggle())
        assertEquals(rail, sidebar.toggle())
        assertEquals(rail, temporary.toggle())
    }

    @Test fun theAccountListIsTemporary() {
        assertEquals(temporary, rail.openAccounts())
        assertEquals(temporary, temporary.openAccounts())
        assertEquals(sidebar, sidebar.openAccounts())
    }

    @Test fun aPickOrBackClosesOnlyATemporarySidebar() {
        assertEquals(rail, temporary.onPicked())
        assertEquals(sidebar, sidebar.onPicked())
        assertEquals(rail, rail.onPicked())
        assertEquals(rail, temporary.onBack())
        assertNull(sidebar.onBack())
        assertNull(rail.onBack())
    }
}
