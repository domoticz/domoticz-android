package nl.hnogames.domoticz.ui.message

import androidx.core.util.Consumer
import nl.hnogames.domoticz.containers.NotificationInfo
import nl.hnogames.domoticz.utils.NotificationHistoryRules
import nl.hnogames.domoticzapi.Containers.UserVariableInfo
import org.json.JSONObject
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
    fun theNewestAreKept() {
        val merged = NotificationHistoryRules.merge(listOf(note(1), note(2), note(3)), listOf(note(4)), 3)
        assertEquals(listOf("t2", "t3", "t4"), texts(merged))
    }

    @Test
    fun twoAlikePushesOfOneSecondBothComeBack() {
        val merged = NotificationHistoryRules.merge(listOf(note(1), note(1)), listOf(note(1)), 100)
        assertEquals(listOf("t1", "t1", "t1"), texts(merged))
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

    /** One Undo of a variable which holds [value] on the server. */
    private inner class Page(var value: String?, val written: Boolean? = true) : VariableUndo.Page {
        val change = VariableChange("s", 1, "v", "2", "old", "new")
        val slot = UndoSlot()
        var there = true
        var reads = true
        val did = ArrayList<String>()

        override fun alive() = there
        override fun server() = "s"
        override fun read(idx: Int, found: Consumer<UserVariableInfo?>) = found.accept(
            if (!reads) null else UserVariableInfo(
                JSONObject().put("idx", "1").put("Name", "v").put("Type", "2").put("Value", value)
                    .put("LastUpdate", "")
            ),
        )

        override fun write(value: String, variable: UserVariableInfo, done: Consumer<Boolean>) {
            did += "write $value"
            written?.let { done.accept(it) }
        }

        override fun done() {
            did += "done"
        }

        override fun refused() {
            did += "refused"
        }

        fun undo() = apply { VariableUndo.run(change, slot, this) }
        fun offeredAgain() = slot.peek() == change.copy(failed = true)
    }

    @Test
    fun aFailedUndoIsOfferedAgain() {
        val unread = Page("new").apply { reads = false }.undo()
        assertTrue(unread.offeredAgain())
        assertTrue(unread.did.isEmpty())

        val unwritten = Page("new", written = false).undo()
        assertEquals(listOf("write old"), unwritten.did)
        assertTrue(unwritten.offeredAgain())

        val left = Page("new").apply { there = false }.undo()
        assertTrue(left.did.isEmpty())
        assertTrue(left.offeredAgain())

        val good = Page("new").undo()
        assertNull(good.slot.peek())
    }

    @Test
    fun aValueWhichIsBackAlreadyNeedsNoWriteAndAnotherOneIsRefused() {
        // the write of the first try got no answer and did arrive
        assertEquals(listOf("done"), Page("old").undo().did)
        assertEquals(listOf("refused"), Page("other").undo().did)
    }

    @Test
    fun aFailureDoesNotReplaceANewerOffer() {
        val slot = UndoSlot()
        var told = 0
        slot.onRestored = Runnable { told++ }
        slot.put("newer")
        slot.restore("failed")
        assertEquals("newer", slot.peek())
        assertEquals(0, told)
        slot.drop()
        slot.restore("failed")
        assertEquals("failed", slot.peek())
        assertEquals(1, told)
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
