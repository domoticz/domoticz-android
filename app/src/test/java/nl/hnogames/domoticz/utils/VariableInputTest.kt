package nl.hnogames.domoticz.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VariableInputTest {

    @Test
    fun eachTypeTakesItsOwnValues() {
        listOf("0" to "12", "1" to "1.5", "2" to "", "3" to "31/12/2026", "4" to "23:59").forEach { (type, input) ->
            assertTrue("$type $input", VariableInput.isValid(input, type))
        }
        listOf("0" to "1.5", "0" to "", "1" to "x", "3" to "today", "4" to "noon").forEach { (type, input) ->
            assertFalse("$type $input", VariableInput.isValid(input, type))
        }
    }

    @Test
    fun aDateAndATimeAreReadInFull() {
        listOf("99/99/2026", "31/04/2026", "29/02/2026", "1/1/2026x", "0/1/2026", "31-12-2026").forEach {
            assertFalse(it, VariableInput.isValid(it, "3"))
        }
        listOf("1/2/2026", "29/02/2028", "01/01/99").forEach { assertTrue(it, VariableInput.isValid(it, "3")) }
        listOf("25:99", "24:00", "12:60", "12:30:00", "12:3x", "1230").forEach {
            assertFalse(it, VariableInput.isValid(it, "4"))
        }
        listOf("0:00", "7:5", "23:59").forEach { assertTrue(it, VariableInput.isValid(it, "4")) }
    }
}
