package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.containers.NFCInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TriggerListEditTest {
    private fun nfc(id: String, name: String = id) = NFCInfo().apply { this.id = id; this.name = name }
    private val a = nfc("a")
    private val b = nfc("b")
    private val c = nfc("c")
    private val acc = TriggerAccess.nfc
    private fun ids(l: List<NFCInfo>) = l.map { it.id }

    @Test fun removeReturnsListDtoAndIndex() {
        val r = TriggerListEdit.remove(listOf(a, b, c), TriggerKey("b"), acc)
        assertEquals(listOf("a", "c"), ids(r.list))
        assertSame(b, r.dto)
        assertEquals(1, r.index)
    }

    @Test fun removeUnknownKeyChangesNothing() {
        val l = listOf(a, b)
        val r = TriggerListEdit.remove(l, TriggerKey("zzz"), acc)
        assertSame(l, r.list)
        assertNull(r.dto)
        assertEquals(-1, r.index)
    }

    @Test fun removeUsesOccurrenceForDuplicateIds() {
        val d1 = nfc("x", "first")
        val d2 = nfc("x", "second")
        val r = TriggerListEdit.remove(listOf(d1, d2), TriggerKey("x", 1), acc)
        assertSame(d2, r.dto)
        assertEquals(listOf("first"), r.list.map { it.name })
    }

    @Test fun restoreAtIndex() {
        val r = TriggerListEdit.remove(listOf(a, b, c), TriggerKey("b"), acc)
        assertEquals(listOf("a", "b", "c"), ids(TriggerListEdit.restore(r.list, r.dto!!, r.index)))
    }

    @Test fun restoreTwiceDoesNotDuplicate() {
        val r = TriggerListEdit.remove(listOf(a, b, c), TriggerKey("b"), acc)
        val once = TriggerListEdit.restore(r.list, r.dto!!, r.index)
        val twice = TriggerListEdit.restore(once, r.dto!!, r.index)
        assertEquals(listOf("a", "b", "c"), ids(twice))
    }

    @Test fun restoreWhenAlreadyPresentAsCopyDoesNotDuplicate() {
        // a fresh load gives equal but not identical objects
        val copy = nfc("b")
        assertEquals(listOf("a", "b"), ids(TriggerListEdit.restore(listOf(a, copy), nfc("b"), 0)))
    }

    @Test fun undoOfOneOfTwoIdenticalEntriesIsNotLost() {
        val twin1 = nfc("x", "same")
        val twin2 = nfc("x", "same")
        val r = TriggerListEdit.remove(listOf(a, twin1, twin2), TriggerKey("x", 0), acc)
        assertEquals(2, r.copies)
        val once = TriggerListEdit.restore(r.list, r.dto!!, r.index, r.copies)
        assertEquals(listOf("a", "x", "x"), ids(once))
        // a second undo still changes nothing
        assertEquals(listOf("a", "x", "x"), ids(TriggerListEdit.restore(once, r.dto!!, r.index, r.copies)))
    }

    @Test fun restoreClampsIndex() {
        assertEquals(listOf("a", "b", "z"), ids(TriggerListEdit.restore(listOf(a, b), nfc("z"), 99)))
        assertEquals(listOf("z", "a", "b"), ids(TriggerListEdit.restore(listOf(a, b), nfc("z"), -5)))
        assertEquals(listOf("z"), ids(TriggerListEdit.restore(emptyList(), nfc("z"), 3)))
    }
}
