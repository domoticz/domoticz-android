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
}
