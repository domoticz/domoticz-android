package nl.hnogames.domoticz.ui.device.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidHistorySourceTest {
    @Test
    fun noListOrAnEmptyListIsEmpty() {
        assertEquals(Outcome.Empty, AndroidHistorySource.outcomeOf<String>(null))
        assertEquals(Outcome.Empty, AndroidHistorySource.outcomeOf(emptyList<String>()))
    }

    @Test
    fun rowsStayRows() {
        assertEquals(Outcome.Rows(listOf("a")), AndroidHistorySource.outcomeOf(listOf("a")))
    }

    @Test
    fun anAnswerAfterAServerSwitchFails() {
        val rows = Outcome.Rows(listOf(1))
        assertSame(rows, AndroidHistorySource.sameServer("a", "a", rows))
        assertTrue(AndroidHistorySource.sameServer("a", "b", rows) is Outcome.Failed)
        assertTrue(AndroidHistorySource.sameServer("a", "b", Outcome.Empty) is Outcome.Failed)
    }
}
