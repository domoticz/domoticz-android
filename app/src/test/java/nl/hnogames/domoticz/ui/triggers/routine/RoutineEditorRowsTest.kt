package nl.hnogames.domoticz.ui.triggers.routine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutineEditorRowsTest {
    private fun card(error: String? = null, vararg rows: String?) =
        EditorCard(1, "c", error = error, rows = rows.map { EditorRow(null, "r", error = it) })

    @Test
    fun aMoveOfOneCardIsToldAsAMove() {
        val old = listOf(1L, 2L, 3L, 4L)
        assertEquals(1 to 2, singleMove(old, listOf(1L, 3L, 2L, 4L)))
        assertEquals(0 to 3, singleMove(old, listOf(2L, 3L, 4L, 1L)))
        assertEquals(3 to 1, singleMove(old, listOf(1L, 4L, 2L, 3L)))
        for (other in listOf(old, listOf(1L, 2L, 3L), listOf(2L, 1L, 4L, 3L), listOf(1L, 2L, 3L, 5L))) {
            assertNull(singleMove(old, other))
        }
    }

    @Test
    fun aRowThatOnlyChangedItsKeyIsBoundAgain() {
        fun drawn(key: Int) = EditorCard(2, rows = listOf(EditorRow(key, "Tag", "Scan"))).drawn
        assertNotEquals(drawn(1), drawn(2))
    }

    @Test
    fun onlyWhatADragHeldBackIsDrawnAfterIt() {
        val hold = DragHold()
        assertEquals(emptyList<Int>(), hold.bindNow(true, emptyList()))
        assertFalse(hold.release())
        assertEquals(emptyList<Int>(), hold.bindNow(true, listOf(1)))
        assertEquals(emptyList<Int>(), hold.bindNow(true, emptyList()))
        assertTrue(hold.release())
        assertFalse(hold.release())
        assertEquals(listOf(2), hold.bindNow(false, listOf(2)))
    }

    @Test
    fun theFirstWrongRowIsFound() {
        assertNull(listOf(card(null, null), card()).firstWrong())
        assertEquals(1 to 1, listOf(card(null, null), card(null, null, "x"), card("y")).firstWrong())
        assertEquals(0 to null, listOf(card("y", "x")).firstWrong())
    }
}
