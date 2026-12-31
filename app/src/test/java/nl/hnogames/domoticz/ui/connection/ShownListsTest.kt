package nl.hnogames.domoticz.ui.connection

import com.android.volley.ParseError
import com.android.volley.TimeoutError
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
        lists.shown("a", 3, false, "s") { 100L }
        lists.shown("b", 3, true, "s") { 200L }
        assertEquals(100L, lists.ageInView())
        view = "b"
        assertEquals(200L, lists.ageInView())
        view = "c"
        assertNull(lists.ageInView())
    }

    @Test
    fun anEmptyListIsNoList() {
        lists.shown("a", 3, true, "s") { 100L }
        lists.shown("a", 0, true, "s") { 200L }
        assertFalse(lists.has("a"))
        assertNull(lists.ageInView())
    }

    @Test
    fun aKeptListIsLoadedAgainOnceUntilTheServerFillsIt() {
        lists.shown("a", 1, true, "s") { 100L }
        assertFalse(lists.takeStale())
        lists.kept("a")
        assertTrue(lists.takeStale())
        // the new load shows the cache first and fails again
        lists.shown("a", 1, false, "s") { 100L }
        lists.kept("a")
        assertFalse(lists.takeStale())
        lists.shown("a", 1, true, "s") { 300L }
        lists.kept("a")
        assertTrue(lists.takeStale())
    }

    @Test
    fun aLoadWhichStartsAnywayIsNotStartedTwice() {
        lists.shown("a", 1, true, "s") { 100L }
        lists.kept("a")
        lists.reloading()
        assertFalse(lists.takeStale())
    }

    @Test
    fun aListStaysOnceAsNewAndThenAsKeptBefore() {
        lists.shown("a", 1, true, "s") { 100L }
        assertFalse(lists.staleInView())
        assertEquals(ShownLists.Failure.KEPT, lists.failed("a", TimeoutError(), true, true, "s"))
        assertTrue(lists.staleInView())
        lists.shown("a", 1, false, "s") { 100L }
        assertEquals(ShownLists.Failure.KEPT_BEFORE, lists.failed("a", TimeoutError(), true, true, "s"))
        assertEquals(ShownLists.Failure.TELL, lists.failed("a", ParseError(), true, true, "s"))
        assertFalse(lists.has("a"))
        assertFalse(lists.staleInView())
    }

    @Test
    fun aListOfAnotherServerDoesNotStay() {
        lists.shown("a", 1, true, "s") { 100L }
        assertEquals(ShownLists.Failure.TELL, lists.failed("a", TimeoutError(), true, true, "t"))
        assertFalse(lists.has("a"))
    }

    @Test
    fun changesAreTold() {
        var told = 0
        lists.onChange = { told++ }
        lists.shown("a", 1, true, "s") { 100L }
        lists.kept("a")
        lists.gone("a")
        lists.gone("a")
        assertEquals(3, told)
    }
}
