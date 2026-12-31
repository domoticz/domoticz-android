package nl.hnogames.domoticz.ui.device.range

import nl.hnogames.domoticz.ui.device.history.WriteOutcome
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RangeEditorViewModelTest {
    private val green = 0xFF66BB6A.toInt()

    private class Fakes {
        var fetched: FetchOutcome = FetchOutcome.Found(FreshDevice("Garden", "north", """{"temp":[{"from":0,"to":10,"color":"#66bb6a"}],"hum":[{"from":1,"to":2,"color":"#000000"}]}"""))
        var written: WriteOutcome = WriteOutcome.Ok
        val calls = ArrayList<String>()
        var pendingFetch: ((FetchOutcome) -> Unit)? = null
        var defer = false

        val fetch = RangeFetch { idx, cb ->
            calls.add("fetch $idx")
            if (defer) pendingFetch = cb else cb(fetched)
        }
        val writer = RangeWriter { idx, name, description, color, cb ->
            calls.add("write $idx|$name|$description|$color")
            cb(written)
        }
    }

    private fun model(f: Fakes, format: RangeFormat = RangeFormat.Keyed("temp")) =
        RangeEditorViewModel(f.fetch, f.writer).also {
            it.start(7, "Garden", format, listOf(RangeStop(0.0, 10.0, green)), 5.0)
        }

    private fun edited(f: Fakes): RangeEditorViewModel = model(f).also { it.add() }

    @Test
    fun startsOnceAndKeepsTheRows() {
        val f = Fakes()
        val m = model(f)
        m.add()
        m.start(7, "Other", RangeFormat.Flat, emptyList(), null)
        assertEquals(2, m.rows.size)
        assertEquals("Garden", m.title)
        assertEquals(RangeFormat.Keyed("temp"), m.format)
    }

    @Test
    fun saveIsOffUnlessValidChangedAndIdle() {
        val f = Fakes()
        val m = model(f)
        assertFalse(m.canSave) // unchanged
        m.add()
        assertTrue(m.canSave)
        m.update(1, m.rows[1].copy(toText = "abc"))
        assertFalse(m.canSave) // invalid
        m.update(1, m.rows[1].copy(toText = "30"))
        assertTrue(m.canSave)
        m.save() // nothing came back yet? the fakes answer at once
        assertFalse(m.canSave) // saved
    }

    @Test
    fun savesFetchMergeWriteInThatOrder() {
        val f = Fakes()
        val m = edited(f)
        m.update(1, m.rows[1].copy(fromText = "10", toText = "20"))
        m.save()
        assertEquals(2, f.calls.size)
        assertEquals("fetch 7", f.calls[0])
        assertTrue(f.calls[1], f.calls[1].startsWith("write 7|Garden|north|"))
        // the merge is made on the fresh Color: the other key survives, the temp ranges are the edited ones
        val sent = JSONObject(f.calls[1].substringAfter("|north|"))
        assertEquals(2, sent.getJSONArray("temp").length())
        assertEquals(20, sent.getJSONArray("temp").getJSONObject(1).getInt("to"))
        assertEquals("#000000", sent.getJSONArray("hum").getJSONObject(0).getString("color"))
        assertTrue(m.saved)
        assertFalse(m.busy)
        assertNull(m.error)
    }

    @Test
    fun busyWhileFetching() {
        val f = Fakes()
        f.defer = true
        val m = edited(f)
        var changes = 0
        m.onChange = { changes++ }
        m.save()
        assertTrue(m.busy)
        assertFalse(m.canSave)
        m.save() // a second press does nothing
        m.add() // nor does an edit
        assertEquals(1, f.calls.size)
        assertEquals(2, m.rows.size)
        f.pendingFetch!!.invoke(f.fetched)
        assertFalse(m.busy)
        assertTrue(m.saved)
        assertTrue(changes >= 2)
    }

    @Test
    fun aBlankFreshNameWritesNothing() {
        val f = Fakes()
        f.fetched = FetchOutcome.Found(FreshDevice("", "north", """{"temp":[]}"""))
        val m = edited(f)
        m.save()
        assertEquals(listOf("fetch 7"), f.calls)
        assertEquals(SaveError.CantEdit, m.error)
        assertFalse(m.saved)
        assertFalse(m.busy)
    }

    @Test
    fun aRefusedMergeWritesNothing() {
        val f = Fakes()
        f.fetched = FetchOutcome.Found(FreshDevice("Lamp", "", """{"b":91,"m":3,"r":254}"""))
        val m = edited(f)
        m.save()
        assertEquals(listOf("fetch 7"), f.calls)
        assertEquals(SaveError.CantEdit, m.error)
        assertFalse(m.saved)
        assertFalse(m.busy)
        assertTrue(m.canSave) // the sheet stays open and can try again
    }

    @Test
    fun aFlatDeviceMergesAsAFlatArray() {
        val f = Fakes()
        f.fetched = FetchOutcome.Found(FreshDevice("Meter", "d", ""))
        val m = model(f, RangeFormat.Flat).also { it.add() }
        m.save()
        assertTrue(f.calls[1], f.calls[1].startsWith("write 7|Meter|d|["))
        // a flat format over a keyed Color is refused
        val g = Fakes()
        val keyed = model(g, RangeFormat.Flat).also { it.add() }
        keyed.save()
        assertEquals(SaveError.CantEdit, keyed.error)
    }

    @Test
    fun forbiddenAndErrAreNotAdmin() {
        for (outcome in listOf(WriteOutcome.Failed(RuntimeException("403"), true), WriteOutcome.Refused(""), WriteOutcome.Refused("no"))) {
            val f = Fakes()
            f.written = outcome
            val m = edited(f)
            m.save()
            assertEquals("$outcome", SaveError.NotAdmin, m.error)
            assertFalse(m.saved)
            assertFalse(m.busy)
        }
    }

    @Test
    fun otherFailuresCarryTheirError() {
        val boom = RuntimeException("timeout")
        val f = Fakes()
        f.written = WriteOutcome.Failed(boom)
        val m = edited(f)
        m.save()
        assertEquals(SaveError.Other(boom), m.error)
        // an edit clears the error
        m.add()
        assertNull(m.error)
    }

    @Test
    fun aFailedOrMissingFetchWritesNothing() {
        val boom = RuntimeException("server changed")
        val f = Fakes()
        f.fetched = FetchOutcome.Failed(boom)
        val m = edited(f)
        m.save()
        assertEquals(SaveError.Other(boom), m.error)
        assertEquals(listOf("fetch 7"), f.calls)

        val g = Fakes()
        g.fetched = FetchOutcome.Missing
        val n = edited(g)
        n.save()
        assertEquals(SaveError.Other(null), n.error)
        assertEquals(listOf("fetch 7"), g.calls)
    }

    @Test
    fun clearingAllRowsSavesAnEmptyColor() {
        val f = Fakes()
        f.fetched = FetchOutcome.Found(FreshDevice("Garden", "", """{"temp":[{"from":0,"to":10}]}"""))
        val m = model(f)
        m.clear()
        assertTrue(m.rows.isEmpty())
        assertTrue(m.canSave)
        m.save()
        assertEquals("write 7|Garden||", f.calls[1])
        assertTrue(m.saved)
    }

    @Test
    fun dirtyFollowsTheRows() {
        val m = model(Fakes())
        assertFalse(m.dirty)
        m.add()
        assertTrue(m.dirty)
        m.remove(1)
        assertFalse(m.dirty)
    }

    @Test
    fun undoDuringASaveIsHeld() {
        val f = Fakes()
        f.defer = true
        val m = edited(f)
        m.update(1, m.rows[1].copy(fromText = "10", toText = "20"))
        m.remove(0)
        val removed = m.undo.peek() as RangeEditorViewModel.Removed
        m.save()
        assertTrue(m.undo.take(removed))
        m.restore(removed)
        assertEquals(removed, m.undo.peek())
        f.pendingFetch!!(FetchOutcome.Failed(null))
        assertEquals(removed, m.undo.peek())
    }

    @Test
    fun aRemovedRowGoesBackToItsPlace() {
        val m = edited(Fakes())
        m.add()
        val before = m.rows
        m.remove(1)
        m.restore(m.undo.peek() as RangeEditorViewModel.Removed)
        assertEquals(before, m.rows)
    }

    @Test
    fun onlyASaveWhichWorkedEndsUndo() {
        val f = Fakes()
        val m = model(f)
        m.add()
        m.update(1, RangeRow("20", "30", green))
        m.remove(0)
        f.written = WriteOutcome.Failed(null)
        m.save()
        assertTrue(m.undo.peek() is RangeEditorViewModel.Removed)
        f.written = WriteOutcome.Ok
        m.save()
        assertTrue(m.saved)
        assertEquals(null, m.undo.peek())
    }

    @Test
    fun removingAllLeavesNoRowToPutBack() {
        val m = edited(Fakes())
        m.remove(0)
        m.clear()
        assertEquals(null, m.undo.peek())
    }

    @Test
    fun theDrawableRowsLeaveOutTheIncompleteOnes() {
        val rows = listOf(RangeRow("0", "5", green), RangeRow("", "5", green), RangeRow("3", "3", green), RangeRow("5f", "9", green), RangeRow("5,5", "9", green))
        assertEquals(listOf(RangeStop(0.0, 5.0, green), RangeStop(5.5, 9.0, green)), RangeValidator.drawable(rows))
    }
}
