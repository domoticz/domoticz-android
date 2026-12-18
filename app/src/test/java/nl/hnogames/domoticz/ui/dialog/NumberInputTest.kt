package nl.hnogames.domoticz.ui.dialog

import nl.hnogames.domoticz.ui.dialog.NumberInput.Reason
import nl.hnogames.domoticz.ui.dialog.NumberInput.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NumberInputTest {
    private val r = 5..3600

    @Test fun parsesTrimmedSignedNumbers() {
        assertEquals(42, NumberInput.parse(" 42 "))
        assertEquals(-7, NumberInput.parse("-7"))
        assertEquals(0, NumberInput.parse("0"))
        assertEquals(Int.MAX_VALUE, NumberInput.parse("2147483647"))
        assertEquals(Int.MIN_VALUE, NumberInput.parse("-2147483648"))
    }

    @Test fun rejectsGarbage() {
        for (s in listOf(null, "", "   ", "-", " - ", "+5", "5-", "--5", "1 2", "1.5", "1,5", "abc", "5a", "٥"))
            assertNull("'$s'", NumberInput.parse(s))
    }

    @Test fun rejectsOverflow() {
        assertNull(NumberInput.parse("2147483648"))
        assertNull(NumberInput.parse("-2147483649"))
        assertNull(NumberInput.parse("99999999999999999999"))
    }

    @Test fun rangeEdges() {
        assertEquals(Result.Error(Reason.TOO_LOW), NumberInput.validate("4", r))
        assertEquals(Result.Ok(5), NumberInput.validate("5", r))
        assertEquals(Result.Ok(3600), NumberInput.validate("3600", r))
        assertEquals(Result.Error(Reason.TOO_HIGH), NumberInput.validate("3601", r))
    }

    @Test fun invalidText() {
        assertEquals(Result.Error(Reason.INVALID), NumberInput.validate("", r))
        assertEquals(Result.Error(Reason.INVALID), NumberInput.validate("-", r))
        assertEquals(Result.Error(Reason.INVALID), NumberInput.validate("x", r))
        assertEquals(Result.Error(Reason.INVALID), NumberInput.validate("99999999999", r))
    }

    @Test fun reservedBeatsRange() {
        assertEquals(Result.Error(Reason.RESERVED), NumberInput.validate("-1", -50..150, reserved = setOf(-1)))
        assertEquals(Result.Ok(-2), NumberInput.validate("-2", -50..150, reserved = setOf(-1)))
        assertEquals(Result.Error(Reason.RESERVED), NumberInput.validate("-1", 0..60, reserved = setOf(-1)))
    }

    @Test fun otherValueBounds() {
        assertEquals(Result.Error(Reason.NOT_BELOW), NumberInput.validate("30", -50..150, mustBeBelow = 30))
        assertEquals(Result.Ok(29), NumberInput.validate("29", -50..150, mustBeBelow = 30))
        assertEquals(Result.Error(Reason.NOT_ABOVE), NumberInput.validate("10", -50..150, mustBeAbove = 10))
        assertEquals(Result.Ok(11), NumberInput.validate("11", -50..150, mustBeAbove = 10))
    }
}
