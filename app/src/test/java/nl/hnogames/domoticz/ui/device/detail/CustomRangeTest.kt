package nl.hnogames.domoticz.ui.device.detail

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomRangeTest {
    private val day = 24 * 60 * 60 * 1000L

    @Test
    fun regexMatchesTheShapeOnly() {
        assertTrue(CustomRange.REGEX.matches("2024-05-01T2024-05-03"))
        assertFalse(CustomRange.REGEX.matches("2024-05-01"))
        assertFalse(CustomRange.REGEX.matches("2024-05-01T2024-05-03 "))
        assertFalse(CustomRange.REGEX.matches("day"))
    }

    @Test
    fun parseReadsDays() {
        assertEquals(LocalDate.of(2024, 5, 1) to LocalDate.of(2024, 5, 3), CustomRange.parse("2024-05-01T2024-05-03"))
        assertNotNull(CustomRange.parse("2024-05-01T2024-05-01"))
    }

    @Test
    fun parseRejectsImpossibleDatesAndBackwardsPeriods() {
        assertNull(CustomRange.parse("2024-02-30T2024-03-03"))
        assertNull(CustomRange.parse("2024-05-01T2024-13-03"))
        assertNull(CustomRange.parse("2024-05-04T2024-05-03"))
        assertNull(CustomRange.parse(null))
        assertNull(CustomRange.parse("garbage"))
    }

    @Test
    fun formatUsesUtc() {
        val start = LocalDate.of(2024, 5, 1).toEpochDay() * day
        val end = LocalDate.of(2024, 5, 3).toEpochDay() * day
        assertEquals("2024-05-01T2024-05-03", CustomRange.format(start, end))
        assertEquals("2024-04-30T2024-05-03", CustomRange.format(start - 1, end + day - 1))
    }

    @Test
    fun spanAndSemantics() {
        assertEquals(2 * day, CustomRange.spanMs("2024-05-01T2024-05-03"))
        assertEquals(0L, CustomRange.spanMs("nope"))
        assertEquals(GraphRange.MONTH, CustomRange.semantics("2024-05-01T2024-05-01"))
        assertEquals(GraphRange.MONTH, CustomRange.semantics("2024-01-01T2024-04-02")) // 92 days
        assertEquals(GraphRange.YEAR, CustomRange.semantics("2024-01-01T2024-04-03")) // 93 days
        assertEquals(GraphRange.MONTH, CustomRange.semantics("bad"))
    }
}
