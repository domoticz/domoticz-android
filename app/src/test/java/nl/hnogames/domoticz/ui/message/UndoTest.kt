package nl.hnogames.domoticz.ui.message

import nl.hnogames.domoticz.containers.NotificationInfo
import nl.hnogames.domoticz.utils.NotificationHistoryRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class UndoTest {
    private fun note(at: Long, text: String = "t$at") = NotificationInfo(0, "title", text, 0, Date(at))

    private fun texts(list: List<NotificationInfo>) = list.map { it.text }

    @Test
    fun aClearedHistoryComesBackBesideWhatArrivedSince() {
        val merged = NotificationHistoryRules.merge(listOf(note(1), note(2)), listOf(note(3)), 100)
        assertEquals(listOf("t1", "t2", "t3"), texts(merged))
        assertEquals(listOf("t1"), texts(NotificationHistoryRules.merge(listOf(note(1)), null, 100)))
        assertTrue(NotificationHistoryRules.merge(null, null, 100).isEmpty())
    }

    @Test
    fun nothingIsDoubleAndTheNewestAreKept() {
        val merged = NotificationHistoryRules.merge(listOf(note(1), note(2), note(3)), listOf(note(3), note(4)), 3)
        assertEquals(listOf("t2", "t3", "t4"), texts(merged))
    }

    @Test
    fun anOfferIsTakenOnceAndEnds() {
        var now = 0L
        val slot = UndoSlot { now }
        assertNull(slot.peek())
        val first = Any()
        slot.put(first)
        now += 4_000
        assertEquals(MessageRules.WITH_ACTION - 4_000, slot.left())
        assertTrue(slot.take(first))
        assertFalse(slot.take(first))

        val second = Any()
        slot.put(second)
        assertFalse(slot.take(first))
        now += MessageRules.WITH_ACTION
        assertNull(slot.peek())
        // the bar which is still up
        assertTrue(slot.take(second))
    }

    @Test
    fun anOldValueOnlyGoesBackOverTheOneWrittenHere() {
        val change = VariableChange("s", 1, "v", "2", "old", "new")
        assertTrue(change.restorable("s", "v", "2", "new"))
        assertFalse(change.restorable("s", "v", "2", "other"))
        assertFalse(change.restorable("s", "v", "2", "old"))
        assertFalse(change.restorable("other", "v", "2", "new"))
        assertFalse(change.restorable(null, "v", "2", "new"))
        assertFalse(change.restorable("s", "w", "2", "new"))
        assertFalse(change.restorable("s", "v", "0", "new"))
        assertEquals("VariableChange", change.toString())
    }
}
