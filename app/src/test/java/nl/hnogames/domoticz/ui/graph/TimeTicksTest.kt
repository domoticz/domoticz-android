package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.graph.GraphFixtures.utc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import java.util.TimeZone

class TimeTicksTest {
    private fun at(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneOffset.UTC)

    @Test
    fun stepsRunFromFiveMinutesToOneYear() {
        assertEquals(5 * 60_000L, TimeTicks.STEPS.first().approxMs)
        assertEquals(TickUnit.YEAR, TimeTicks.STEPS.last().unit)
        assertEquals(TimeTicks.STEPS.sortedBy { it.approxMs }.map { it.approxMs }, TimeTicks.STEPS.map { it.approxMs })
    }

    @Test
    fun aDayGivesHours() {
        val t0 = utc(2026, 3, 10, 0, 0)
        val a = TimeTicks.ticks(t0, t0 + 24 * 3_600_000L, 360.0, 60.0)
        assertEquals(TickUnit.HOUR, a.step.unit)
        assertEquals(6, a.step.count)
        assertEquals("Hm", a.skeleton)
        assertTrue(a.ticks.isNotEmpty())
        for (t in a.ticks) assertEquals(0, at(t).minute)
        assertEquals(listOf(0, 6, 12, 18, 0), a.ticks.map { at(it).hour })
        assertEquals("hm", TimeTicks.ticks(t0, t0 + 24 * 3_600_000L, 360.0, 60.0, is24h = false).skeleton)
    }

    @Test
    fun aWeekGivesDays() {
        val t0 = utc(2026, 3, 9, 10, 17)
        val a = TimeTicks.ticks(t0, t0 + 7 * 86_400_000L, 700.0, 100.0)
        assertEquals(TickUnit.DAY, a.step.unit)
        assertEquals("dMMM", a.skeleton)
        for (t in a.ticks) assertEquals(0L, t % 86_400_000L)
        assertEquals(7, a.ticks.size)
    }

    @Test
    fun aMonthGivesMondays() {
        val t0 = utc(2026, 3, 1)
        val a = TimeTicks.ticks(t0, utc(2026, 3, 31), 360.0, 60.0)
        assertEquals(TickUnit.WEEK, a.step.unit)
        for (t in a.ticks) assertEquals(DayOfWeek.MONDAY, at(t).dayOfWeek)
        assertEquals(utc(2026, 3, 2), a.ticks.first())
    }

    @Test
    fun aYearGivesMonthStarts() {
        val a = TimeTicks.ticks(utc(2025, 12, 18), utc(2026, 12, 18), 1200.0, 100.0)
        assertEquals(TickUnit.MONTH, a.step.unit)
        assertEquals(1, a.step.count)
        assertEquals("MMMyy", a.skeleton) // the range crosses a year
        assertEquals(12, a.ticks.size)
        assertEquals(utc(2026, 1, 1), a.ticks.first())
        assertEquals(utc(2026, 12, 1), a.ticks.last())
        for (t in a.ticks) assertEquals(1, at(t).dayOfMonth)
        assertEquals("MMM", TimeTicks.ticks(utc(2026, 1, 1), utc(2026, 12, 31), 1200.0, 100.0).skeleton)
    }

    @Test
    fun aLongRangeGivesQuartersHalvesAndYears() {
        val q = TimeTicks.ticks(utc(2024, 1, 1), utc(2026, 1, 1), 400.0, 100.0)
        assertEquals(TickUnit.MONTH, q.step.unit)
        assertEquals(6, q.step.count)
        assertEquals(listOf(1, 7, 1, 7, 1), q.ticks.map { at(it).monthValue })
        val three = TimeStep(TickUnit.MONTH, 3, 0)
        assertEquals(listOf(1, 4, 7, 10), TimeTicks.alignedTicks(utc(2026, 1, 1), utc(2026, 12, 31), three).map { at(it).monthValue })
        val y = TimeTicks.ticks(utc(2020, 6, 1), utc(2026, 6, 1), 600.0, 200.0)
        assertEquals(TickUnit.YEAR, y.step.unit)
        assertEquals("yyyy", y.skeleton)
        assertEquals(listOf(2021, 2022, 2023, 2024, 2025, 2026), y.ticks.map { at(it).year })
    }

    @Test
    fun aHalfHourZoomGivesFiveOrTenMinutes() {
        val t0 = utc(2026, 3, 10, 10, 3)
        val a = TimeTicks.ticks(t0, t0 + 30 * 60_000L, 360.0, 60.0)
        assertEquals(TickUnit.MINUTE, a.step.unit)
        assertTrue(a.step.count == 5 || a.step.count == 10)
        for (t in a.ticks) assertEquals(0L, t % (a.step.count * 60_000L))
        assertEquals(utc(2026, 3, 10, 10, 5), a.ticks.first())
    }

    @Test
    fun januaryThirtyFirstPlusAMonthClamps() {
        assertEquals(utc(2026, 2, 28, 12, 0), TimeTicks.addMonths(utc(2026, 1, 31, 12, 0), 1))
        assertEquals(utc(2024, 2, 29), TimeTicks.addMonths(utc(2024, 1, 31), 1))
        assertEquals(utc(2026, 2, 28), TimeTicks.addMonths(utc(2025, 12, 31), 2))
        assertEquals(utc(2025, 12, 31), TimeTicks.addMonths(utc(2026, 1, 31), -1))
    }

    @Test
    fun leapYearsKeepFebruary29() {
        val a = TimeTicks.alignedTicks(utc(2024, 2, 27), utc(2024, 3, 2), TimeStep(TickUnit.DAY, 1, 86_400_000L))
        assertEquals(listOf(27, 28, 29, 1, 2), a.map { at(it).dayOfMonth })
        val m = TimeTicks.alignedTicks(utc(2024, 1, 15), utc(2024, 4, 15), TimeStep(TickUnit.MONTH, 1, 0))
        assertEquals(listOf(utc(2024, 2, 1), utc(2024, 3, 1), utc(2024, 4, 1)), m.toList())
        assertEquals(29 * 86_400_000L, m[1] - m[0])
        val y = TimeTicks.alignedTicks(utc(2023, 6, 1), utc(2025, 6, 1), TimeStep(TickUnit.YEAR, 1, 0))
        assertEquals(366 * 86_400_000L, y[1] - y[0])
    }

    @Test
    fun ticksStayInsideTheRange() {
        var t0 = utc(2026, 1, 1, 3, 7)
        for (span in listOf(30 * 60_000L, 3_600_000L, 86_400_000L, 7 * 86_400_000L, 31 * 86_400_000L, 365 * 86_400_000L, 3000L * 86_400_000L)) {
            for (width in listOf(200.0, 360.0, 1080.0)) {
                val a = TimeTicks.ticks(t0, t0 + span, width, 70.0)
                for (t in a.ticks) assertTrue("$span $width", t >= t0 && t <= t0 + span)
                for (i in 1 until a.ticks.size) assertTrue(a.ticks[i] > a.ticks[i - 1])
            }
            t0 += 12_345_678L
        }
    }

    @Test
    fun aBoundaryTickIsKept() {
        val t0 = utc(2026, 3, 10, 6)
        val a = TimeTicks.alignedTicks(t0, utc(2026, 3, 10, 12), TimeStep(TickUnit.HOUR, 6, 0))
        assertEquals(listOf(t0, utc(2026, 3, 10, 12)), a.toList())
    }

    @Test
    fun anEmptyRangeGivesNoTicks() {
        assertEquals(0, TimeTicks.ticks(100L, 100L, 360.0, 60.0).ticks.size)
        assertEquals(0, TimeTicks.ticks(100L, 50L, 360.0, 60.0).ticks.size)
        assertEquals(0, TimeTicks.ticks(0L, 1000L, 0.0, 60.0).ticks.size)
    }

    @Test
    fun oneCachedFormatterPerLocaleAndSkeletonInUtc() {
        var calls = 0
        val f = TimeFormatters { l, s -> calls++; TimeFormatters.fallbackPattern(l, s) }
        val a = f.formatter(Locale.US, "Hm")
        assertSame(a, f.formatter(Locale.US, "Hm"))
        assertNotSame(a, f.formatter(Locale.GERMANY, "Hm"))
        assertNotSame(a, f.formatter(Locale.US, "dMMM"))
        assertEquals(3, calls)
        assertEquals(ZoneOffset.UTC, a.zone)
    }

    @Test
    fun formattingIgnoresTheDefaultTimeZone() {
        val saved = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Auckland"))
            val f = TimeFormatters()
            assertEquals("23:30", f.format(utc(2026, 3, 10, 23, 30), Locale.US, "Hm"))
            assertEquals("10 Mar", f.format(utc(2026, 3, 10, 23, 30), Locale.US, "dMMM"))
            assertEquals("Mar 26", f.format(utc(2026, 3, 10), Locale.US, "MMMyy"))
        } finally {
            TimeZone.setDefault(saved)
        }
    }

    @Test
    fun hourLabelsOverMoreThanADayCarryTheDate() {
        val t0 = utc(2026, 3, 10)
        val a = TimeTicks.ticks(t0, t0 + 48 * 3_600_000L, 600.0, 50.0)
        assertEquals(TickUnit.HOUR, a.step.unit)
        assertEquals("dMMMHm", a.skeleton)
        assertEquals("dMMMhm", TimeTicks.ticks(t0, t0 + 48 * 3_600_000L, 600.0, 50.0, is24h = false).skeleton)
        assertEquals("10 Mar 12:00", TimeFormatters().format(utc(2026, 3, 10, 12), Locale.US, a.skeleton))
    }

    @Test
    fun aBadInjectedPatternFallsBackToTheDefault() {
        val f = TimeFormatters { _, _ -> "HH:mm 'unclosed" }
        assertEquals("23:30", f.format(utc(2026, 3, 10, 23, 30), Locale.US, "Hm"))
    }
}
