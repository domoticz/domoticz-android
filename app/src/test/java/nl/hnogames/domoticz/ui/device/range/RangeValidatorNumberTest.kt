package nl.hnogames.domoticz.ui.device.range

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RangeValidatorNumberTest {
    @Test
    fun plainNumbersParse() {
        assertEquals(5.0, RangeValidator.parseNumber("5")!!, 0.0)
        assertEquals(-12.5, RangeValidator.parseNumber(" -12,5 ")!!, 0.0)
        assertEquals(0.5, RangeValidator.parseNumber(".5")!!, 0.0)
        assertEquals(1500.0, RangeValidator.parseNumber("1.5e3")!!, 0.0)
        assertEquals(0.02, RangeValidator.parseNumber("2E-2")!!, 0.0)
    }

    @Test
    fun suffixesHexAndSpecialValuesAreRejected() {
        for (bad in listOf("5f", "5F", "5d", "5D", "0x1p3", "0x10", "NaN", "Infinity", "-Infinity", "", " ", "1e999", "5.", "+5", "1 2", "--1", "1,2,3", "1e")) {
            assertNull(bad, RangeValidator.parseNumber(bad))
        }
        assertNull(RangeValidator.parseNumber(null))
    }
}
