package nl.hnogames.domoticz.ui.triggers.routine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutineEditorRowsTest {
    private fun card(error: String? = null, vararg rows: String?) =
        EditorCard(1, "c", error = error, rows = rows.map { EditorRow("r", error = it) })

    @Test
    fun theFirstWrongRowIsFound() {
        assertNull(listOf(card(null, null), card()).firstWrong())
        assertEquals(1 to 1, listOf(card(null, null), card(null, null, "x"), card("y")).firstWrong())
        assertEquals(0 to null, listOf(card("y", "x")).firstWrong())
    }
}
