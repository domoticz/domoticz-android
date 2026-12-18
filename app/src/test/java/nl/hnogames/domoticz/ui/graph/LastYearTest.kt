package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.graph.GraphFixtures.row
import nl.hnogames.domoticz.ui.graph.GraphFixtures.utc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LastYearTest {
    @Test
    fun theWindowIsOneYearBeforeTheFirstAndLastRow() {
        val rows = listOf(row("2026-12-18", "v" to "1"), row("2026-01-05", "v" to "1"), row("2026-06-01", "v" to "1"))
        assertEquals("2025-01-05T2025-12-18", LastYear.window(rows))
        assertEquals("2025-01-05T2025-12-18", LastYear.window(utc(2026, 1, 5), utc(2026, 12, 18, 13, 45)))
    }

    @Test
    fun dayRowsAndBadRowsGiveAWindowToo() {
        val rows = listOf(row("2026-03-10 23:55", "te" to "1"), row("nope", "te" to "1"), row(null, "te" to "1"), row("2026-03-10 00:00", "te" to "1"))
        assertEquals("2025-03-10T2025-03-10", LastYear.window(rows))
        assertNull(LastYear.window(emptyList()))
        assertNull(LastYear.window(listOf(row("nope"))))
    }

    @Test
    fun feb29BecomesFeb28() {
        assertEquals("2023-02-28T2023-03-01", LastYear.window(utc(2024, 2, 29), utc(2024, 3, 1)))
        assertEquals("2027-02-28T2027-02-28", LastYear.window(utc(2028, 2, 29), utc(2028, 2, 29, 12)))
        assertEquals("2025-02-28T2025-03-01", LastYear.window(utc(2026, 2, 28), utc(2026, 3, 1)))
        assertEquals("0999-12-31T0999-12-31", LastYear.window(utc(1000, 12, 31), utc(1000, 12, 31)))
    }

    @Test
    fun offeredForLongerRangesAndCustomRangesOfTwoDays() {
        assertFalse(LastYear.offered(GraphRange.DAY))
        assertTrue(LastYear.offered(GraphRange.WEEK))
        assertTrue(LastYear.offered(GraphRange.MONTH))
        assertTrue(LastYear.offered(GraphRange.YEAR))
        assertFalse(LastYear.offered(null))
        assertFalse(LastYear.offered(null, 86_400_000L))
        assertFalse(LastYear.offered(null, 2 * 86_400_000L - 1))
        assertTrue(LastYear.offered(null, 2 * 86_400_000L))
        assertTrue(LastYear.offered(null, 400 * 86_400_000L))
        assertFalse(LastYear.offered(GraphRange.MONTH, 3_600_000L)) // the custom span rules when there is one
        assertFalse(LastYear.offered(GraphRange.DAY, 3_600_000L))
    }

    @Test
    fun shiftIsOneCalendarYear() {
        assertEquals(utc(2026, 3, 10, 12, 30), LastYear.shift(utc(2025, 3, 10, 12, 30)))
        assertEquals(utc(2025, 2, 28), LastYear.shift(utc(2024, 2, 29)))
        assertEquals(utc(2025, 3, 1), LastYear.shift(utc(2024, 3, 1)))
    }

    @Test
    fun shiftedSeriesStaysStrictlyAscendingAcrossALeapDay() {
        val t = longArrayOf(utc(2024, 2, 27), utc(2024, 2, 28), utc(2024, 2, 29), utc(2024, 3, 1))
        val s = ChartSeries("temp", "°C", AxisHint.LEFT, SeriesStyle.AREA, t, doubleArrayOf(1.0, 2.0, 3.0, 4.0), doubleArrayOf(0.0, 1.0, 2.0, 3.0), doubleArrayOf(2.0, 3.0, 4.0, 5.0), TotalPolicy.NONE)
        val r = LastYear.shifted(s)
        assertEquals("temp_ly", r.id)
        assertEquals(listOf(utc(2025, 2, 27), utc(2025, 2, 28), utc(2025, 3, 1)), r.t.toList())
        assertEquals(listOf(1.0, 2.0, 4.0), r.v.toList()) // the leap day is the one dropped
        assertEquals(listOf(0.0, 1.0, 3.0), r.lo!!.toList())
        assertEquals(listOf(2.0, 3.0, 5.0), r.hi!!.toList())
        assertEquals("°C", r.unit)
        assertEquals("other", LastYear.shifted(s, "other").id)
    }
}
