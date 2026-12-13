package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.ui.device.UiText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class LogGroupingTest {
    private fun clock(now: String, zone: String = "UTC") =
        Clock.fixed(LocalDateTime.parse(now).atZone(ZoneId.of(zone)).toInstant(), ZoneId.of(zone))

    private fun e(date: String, zone: String = "UTC", tag: String = date) = LogEntry(
        LocalDateTime.parse(date.replace(' ', 'T')).atZone(ZoneId.of(zone)).toInstant().toEpochMilli(), date, UiText.Raw(tag), null, null
    )

    private fun bad(tag: String) = LogEntry(null, "??", UiText.Raw(tag), null, null)
    private fun tags(l: List<LogEntry>) = l.map { (it.title as UiText.Raw).text }

    @Test
    fun todayAndYesterdayAcrossMidnight() {
        val c = clock("2024-03-05T00:10:00")
        val g = LogGrouping.group(listOf(e("2024-03-04 23:50:00"), e("2024-03-05 00:05:00"), e("2024-03-03 10:00:00")), c)
        assertEquals(listOf(DayBucket.Today, DayBucket.Yesterday, DayBucket.Date(LocalDate.of(2024, 3, 3))), g.map { it.first })
    }

    @Test
    fun newestFirstAndStableForEqualTimes() {
        val c = clock("2024-03-05T12:00:00")
        val g = LogGrouping.group(listOf(e("2024-03-05 08:00:00", tag = "a"), e("2024-03-05 09:00:00", tag = "b"), e("2024-03-05 08:00:00", tag = "c")), c)
        assertEquals(listOf("b", "a", "c"), tags(g.single().second))
    }

    @Test
    fun yearBoundary() {
        val c = clock("2025-01-01T10:00:00")
        val g = LogGrouping.group(listOf(e("2024-12-31 23:59:59"), e("2024-12-30 12:00:00")), c)
        assertEquals(listOf(DayBucket.Yesterday, DayBucket.Date(LocalDate.of(2024, 12, 30))), g.map { it.first })
        assertEquals("EEEdMMM", LogGrouping.skeleton(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 6, 1)))
        assertEquals("dMMMyyyy", LogGrouping.skeleton(LocalDate.of(2024, 12, 30), LocalDate.of(2025, 1, 1)))
    }

    @Test
    fun dstDayOf23Hours() {
        val zone = "Europe/Amsterdam"
        val c = clock("2024-03-31T12:00:00", zone)
        val g = LogGrouping.group(listOf(e("2024-03-30T23:30:00".replace('T', ' '), zone), e("2024-03-31 03:30:00", zone), e("2024-03-31 01:30:00", zone)), c)
        assertEquals(listOf(DayBucket.Today, DayBucket.Yesterday), g.map { it.first })
        assertEquals(2, g[0].second.size)
        assertEquals(1, g[1].second.size)
    }

    @Test
    fun unparseableRowsComeLastUnderUnknown() {
        val c = clock("2024-03-05T12:00:00")
        val g = LogGrouping.group(listOf(bad("x"), e("2024-03-05 08:00:00"), bad("y")), c)
        assertEquals(listOf(DayBucket.Today, DayBucket.Unknown), g.map { it.first })
        assertEquals(listOf("x", "y"), tags(g[1].second))
        assertEquals(emptyList<Any>(), LogGrouping.group(emptyList(), c))
    }
}
