package nl.hnogames.domoticz.ui.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShownListsTest {
    private var view = "a"
    private val lists = ShownLists<String> { it == view }

    @Test
    fun theAgeIsThatOfTheListInView() {
        lists.shown("a", 3, false) { 100L }
        lists.shown("b", 3, true) { 200L }
        assertEquals(100L, lists.ageInView())
        view = "b"
        assertEquals(200L, lists.ageInView())
        view = "c"
        assertNull(lists.ageInView())
    }

    @Test
    fun anEmptyListIsNoList() {
        lists.shown("a", 3, true) { 100L }
        lists.shown("a", 0, true) { 200L }
        assertFalse(lists.has("a"))
        assertNull(lists.ageInView())
    }

    @Test
    fun aKeptListIsLoadedAgainOnceUntilTheServerFillsIt() {
        lists.shown("a", 1, true) { 100L }
        assertFalse(lists.takeStale())
        lists.kept("a")
        assertTrue(lists.takeStale())
        // the new load shows the cache first and fails again
        lists.shown("a", 1, false) { 100L }
        lists.kept("a")
        assertFalse(lists.takeStale())
        lists.shown("a", 1, true) { 300L }
        lists.kept("a")
        assertTrue(lists.takeStale())
    }

    @Test
    fun aLoadWhichStartsAnywayIsNotStartedTwice() {
        lists.shown("a", 1, true) { 100L }
        lists.kept("a")
        lists.reloading()
        assertFalse(lists.takeStale())
    }

    @Test
    fun changesAreTold() {
        var told = 0
        lists.onChange = { told++ }
        lists.shown("a", 1, true) { 100L }
        lists.kept("a")
        lists.gone("a")
        lists.gone("a")
        assertEquals(3, told)
    }
}
