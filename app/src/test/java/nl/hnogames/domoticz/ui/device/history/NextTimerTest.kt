package nl.hnogames.domoticz.ui.device.history

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class NextTimerTest {
    private fun clock(now: String) = Clock.fixed(LocalDateTime.parse(now).atZone(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC"))

    private fun spec(
        type: Int = 2, time: String? = "07:30", days: Int = 0x80, mDay: Int = 0, month: Int = 0, occurrence: Int = 0,
        date: String? = null, active: Boolean = true
    ) = TimerSpec(type, time, days, mDay, month, occurrence, 0, 0, null, false, date, active)

    private fun at(s: String, t: TimerSpec) = NextFire.At(LocalDateTime.parse(s), t)

    @Test
    fun laterTodayAndAlreadyPassed() {
        val t = spec(time = "18:00")
        assertEquals(at("2024-03-05T18:00", t), NextTimer.next(listOf(t), clock("2024-03-05T12:00:00")))
        assertEquals(at("2024-03-06T18:00", t), NextTimer.next(listOf(t), clock("2024-03-05T18:00:00")))
        assertEquals(at("2024-03-06T18:00", t), NextTimer.next(listOf(t), clock("2024-03-05T20:00:00")))
    }

    @Test
    fun earliestOfSeveral() {
        val a = spec(time = "18:00")
        val b = spec(time = "13:00")
        assertEquals(at("2024-03-05T13:00", b), NextTimer.next(listOf(a, b), clock("2024-03-05T12:00:00")))
    }

    @Test
    fun weekdayMask() {
        val monday = spec(days = 0x01)
        // 2024-03-05 is a Tuesday
        assertEquals(at("2024-03-11T07:30", monday), NextTimer.next(listOf(monday), clock("2024-03-05T12:00:00")))
        val working = spec(days = 0x100)
        assertEquals(at("2024-03-11T07:30", working), NextTimer.next(listOf(working), clock("2024-03-08T12:00:00")))
        val weekend = spec(days = 0x200)
        assertEquals(at("2024-03-09T07:30", weekend), NextTimer.next(listOf(weekend), clock("2024-03-05T12:00:00")))
        val none = spec(days = 0)
        assertEquals(NextFire.None, NextTimer.next(listOf(none), clock("2024-03-05T12:00:00")))
    }

    @Test
    fun oddAndEvenDaysAtMonthEnd() {
        val odd = spec(type = 6)
        val even = spec(type = 7)
        // 31 is odd and 1 is odd again: the next odd day after the 31st is the 1st
        assertEquals(at("2024-04-01T07:30", odd), NextTimer.next(listOf(odd), clock("2024-03-31T12:00:00")))
        assertEquals(at("2024-04-02T07:30", even), NextTimer.next(listOf(even), clock("2024-03-31T12:00:00")))
    }

    @Test
    fun oddAndEvenWeeksUseIsoWeekNumbers() {
        // 2024-03-05 is in ISO week 10 (even); the next odd week starts Monday 2024-03-11
        val odd = spec(type = 8)
        val even = spec(type = 9)
        assertEquals(at("2024-03-11T07:30", odd), NextTimer.next(listOf(odd), clock("2024-03-05T12:00:00")))
        assertEquals(at("2024-03-06T07:30", even), NextTimer.next(listOf(even), clock("2024-03-05T12:00:00")))
        // 2021-01-01 belongs to ISO week 53 of 2020 (odd)
        assertEquals(at("2021-01-01T07:30", odd), NextTimer.next(listOf(odd), clock("2021-01-01T06:00:00")))
    }

    @Test
    fun oddAndEvenWeeksAlsoNeedTheDayMask() {
        // 2024-03-05 is a Tuesday in even week 10; odd week 11 starts Monday 2024-03-11
        val evenMonday = spec(type = 9, days = 0x01)
        assertEquals(at("2024-03-18T07:30", evenMonday), NextTimer.next(listOf(evenMonday), clock("2024-03-05T12:00:00")))
        val oddFriday = spec(type = 8, days = 0x10)
        assertEquals(at("2024-03-15T07:30", oddFriday), NextTimer.next(listOf(oddFriday), clock("2024-03-05T12:00:00")))
    }

    @Test
    fun theDateOnlyCountsForFixedTimers() {
        val daily = spec(type = 2, date = "2024-03-20")
        assertEquals(at("2024-03-05T18:00", daily.copy(time = "18:00")), NextTimer.next(listOf(daily.copy(time = "18:00")), clock("2024-03-05T12:00:00")))
        val oddDays = spec(type = 6, date = "2024-03-20")
        assertEquals(at("2024-03-05T07:30", oddDays), NextTimer.next(listOf(oddDays), clock("2024-03-05T06:00:00")))
        // a fixed timer without a date never fires
        assertEquals(NextFire.None, NextTimer.next(listOf(spec(type = 5)), clock("2024-03-05T12:00:00")))
    }

    @Test
    fun monthlyOnDay31SkipsShortMonths() {
        val t = spec(type = 10, mDay = 31)
        assertEquals(at("2024-05-31T07:30", t), NextTimer.next(listOf(t), clock("2024-04-02T12:00:00")))
    }

    @Test
    fun monthlyByWeekday() {
        val lastFriday = spec(type = 11, occurrence = 5, days = 0x10)
        assertEquals(at("2024-03-29T07:30", lastFriday), NextTimer.next(listOf(lastFriday), clock("2024-03-05T12:00:00")))
        assertEquals(at("2024-04-26T07:30", lastFriday), NextTimer.next(listOf(lastFriday), clock("2024-03-29T12:00:00")))
        val secondTuesday = spec(type = 11, occurrence = 2, days = 0x02)
        assertEquals(at("2024-03-12T07:30", secondTuesday), NextTimer.next(listOf(secondTuesday), clock("2024-03-05T12:00:00")))
    }

    @Test
    fun yearly() {
        val feb29 = spec(type = 12, month = 2, mDay = 29)
        assertEquals(at("2024-02-29T07:30", feb29), NextTimer.next(listOf(feb29), clock("2024-01-10T12:00:00")))
        // after the leap day the next one is years away
        assertEquals(at("2028-02-29T07:30", feb29), NextTimer.next(listOf(feb29), clock("2024-03-10T12:00:00")))
        // 2100 is not a leap year: 2096 to 2104 is the longest gap
        assertEquals(at("2104-02-29T07:30", feb29), NextTimer.next(listOf(feb29), clock("2096-03-10T12:00:00")))
        val yw = spec(type = 13, month = 3, occurrence = 1, days = 0x01)
        assertEquals(at("2025-03-03T07:30", yw), NextTimer.next(listOf(yw), clock("2024-03-10T12:00:00")))
    }

    @Test
    fun fixedDates() {
        val future = spec(type = 5, date = "2024-03-20")
        assertEquals(at("2024-03-20T07:30", future), NextTimer.next(listOf(future), clock("2024-03-05T12:00:00")))
        val us = spec(type = 5, date = "03-20-2024")
        assertEquals(at("2024-03-20T07:30", us), NextTimer.next(listOf(us), clock("2024-03-05T12:00:00")))
        val slash = spec(type = 5, date = "2024/03/20")
        assertEquals(at("2024-03-20T07:30", slash), NextTimer.next(listOf(slash), clock("2024-03-05T12:00:00")))
        val past = spec(type = 5, date = "2024-03-01")
        assertEquals(NextFire.None, NextTimer.next(listOf(past), clock("2024-03-05T12:00:00")))
    }

    @Test
    fun inactiveAndEmpty() {
        val off = spec(active = false)
        assertEquals(NextFire.None, NextTimer.next(listOf(off), clock("2024-03-05T12:00:00")))
        assertEquals(NextFire.None, NextTimer.next(emptyList(), clock("2024-03-05T12:00:00")))
    }

    @Test
    fun sunTimersAreRelativeAndCountFromToday() {
        val sun = spec(type = 0, time = "00:30")
        assertEquals(NextFire.SunRelative(LocalDate.of(2024, 3, 5), sun), NextTimer.next(listOf(sun), clock("2024-03-05T23:00:00")))
        val monday = spec(type = 3, days = 0x01)
        assertEquals(NextFire.SunRelative(LocalDate.of(2024, 3, 11), monday), NextTimer.next(listOf(monday), clock("2024-03-05T12:00:00")))
    }

    @Test
    fun clockWinsTheTieOnTheSameDateButNotAnEarlierDate() {
        val sun = spec(type = 1)
        val clockTimer = spec(time = "23:00")
        assertEquals(at("2024-03-05T23:00", clockTimer), NextTimer.next(listOf(sun, clockTimer), clock("2024-03-05T12:00:00")))
        // the clock timer has passed today: the sun timer of today comes first
        assertEquals(NextFire.SunRelative(LocalDate.of(2024, 3, 5), sun), NextTimer.next(listOf(sun, clockTimer), clock("2024-03-05T23:30:00")))
    }

    @Test
    fun summaryCounts() {
        val a = spec(time = "18:00")
        val b = spec(active = false)
        val s = NextTimer.summary(listOf(a, b), clock("2024-03-05T12:00:00"))
        assertEquals(2, s.count)
        assertEquals(1, s.activeCount)
        assertEquals(at("2024-03-05T18:00", a), s.next)
    }
}
