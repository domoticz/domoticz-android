package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

class HealthRulesTest {
    private val amsterdam = ZoneId.of("Europe/Amsterdam")

    private fun at(text: String) = Instant.parse(text)

    private fun start(now: String, zone: ZoneId = amsterdam) = HealthRules.dayStart(at(now), zone)

    @Test
    fun aDayStartsAtLocalMidnight() {
        assertEquals(at("2026-01-14T23:00:00Z"), start("2026-01-14T23:00:00Z"))
        assertEquals(at("2026-01-13T23:00:00Z"), start("2026-01-14T22:59:59Z"))
    }

    @Test
    fun theDayTheClockGoesForwardIsAnHourShort() {
        val day = start("2026-03-29T12:00:00Z")
        assertEquals(at("2026-03-28T23:00:00Z"), day)
        assertEquals(Duration.ofHours(23), Duration.between(day, start("2026-03-30T12:00:00Z")))
    }

    @Test
    fun theDayTheClockGoesBackIsAnHourLong() {
        val day = start("2026-10-25T12:00:00Z")
        assertEquals(at("2026-10-24T22:00:00Z"), day)
        assertEquals(Duration.ofHours(25), Duration.between(day, start("2026-10-26T12:00:00Z")))
    }

    @Test
    fun aDayWithoutMidnightStartsWhenTheClockGoesOn() {
        // in Havana the clock goes from 00:00 to 01:00
        assertEquals(at("2026-03-08T05:00:00Z"), start("2026-03-08T12:00:00Z", ZoneId.of("America/Havana")))
    }

    @Test
    fun anotherTimeZoneHasAnotherStartOfTheDay() {
        val now = "2026-06-10T23:30:00Z"
        assertEquals(at("2026-06-10T22:00:00Z"), start(now))
        assertEquals(at("2026-06-10T04:00:00Z"), start(now, ZoneId.of("America/New_York")))
    }

    private val now = at("2026-06-10T12:00:00Z")
    private val limit = now.minus(Duration.ofDays(30))

    @Test
    fun aTimeInTheFutureDoesNotCount() {
        val real = HealthRecord(now.minusSeconds(60), 80.0)
        val ahead = HealthRecord(now.plus(Duration.ofDays(365)), 1.0)
        assertSame(real, HealthRules.newest(listOf(ahead, real), now))
        assertNull(HealthRules.newest(listOf(ahead), now))
        // a clock which is a little ahead is no wrong one
        val slightly = HealthRecord(now.plus(Duration.ofMinutes(5)), 81.0)
        assertSame(slightly, HealthRules.newest(listOf(real, slightly), now))
        assertNull(HealthRules.newest(listOf(HealthRecord(now.plus(Duration.ofMinutes(6)), 1.0)), now))
        val night = SleepSession(now.minus(Duration.ofHours(10)), now.minus(Duration.ofHours(2)))
        val future = SleepSession(now.plus(Duration.ofDays(1)), now.plus(Duration.ofDays(1)).plusSeconds(3600))
        assertSame(night, HealthRules.lastSleep(listOf(future, night), now))
    }

    @Test
    fun theNewestReadingOfTheLastThirtyDaysCounts() {
        val newest = HealthRecord(now.minusSeconds(60), 2.0)
        assertSame(newest, HealthRules.newest(listOf(HealthRecord(limit, 1.0), newest, HealthRecord(limit, 3.0)), now))
        val oldest = HealthRecord(limit, 1.0)
        assertSame(oldest, HealthRules.newest(listOf(oldest), now))
        assertNull(HealthRules.newest(listOf(HealthRecord(limit.minusSeconds(1), 1.0)), now))
        assertNull(HealthRules.newest(emptyList(), now))
    }

    private fun night(end: Instant) = SleepSession(end.minus(Duration.ofHours(8)), end)

    @Test
    fun theSessionWhichEndedLastIsTheLastSleep() {
        val last = night(now.minusSeconds(60))
        assertSame(last, HealthRules.lastSleep(listOf(night(limit), last), now))
        assertNull(HealthRules.lastSleep(listOf(night(limit.minusSeconds(1))), now))
    }

    private fun session(vararg stages: Pair<SleepPhase, Long>): SleepSession {
        val start = at("2026-06-09T22:00:00Z")
        var from = start
        val made = stages.map { (phase, minutes) ->
            SleepStage(phase, from, from.plus(Duration.ofMinutes(minutes))).also { from = it.end }
        }
        return SleepSession(start, start.plus(Duration.ofHours(8)), made)
    }

    private fun values(sums: SleepSums) = listOf(sums.duration, sums.deep, sums.light, sums.rem, sums.awake)

    @Test
    fun stagesAreAddedUpPerPhase() {
        val sums = HealthRules.sums(
            session(
                SleepPhase.LIGHT to 60, SleepPhase.DEEP to 45, SleepPhase.AWAKE to 5, SleepPhase.LIGHT to 30,
                SleepPhase.OTHER to 10,
            ),
        )
        assertEquals(listOf(480L, 45L, 90L, 0L, 5L), values(sums))
    }

    @Test
    fun aPhaseWhichASessionDoesNotTellIsNotZero() {
        assertEquals(listOf(480L, null, null, null, null), values(HealthRules.sums(session())))
        assertEquals(listOf(480L, null, null, null, null), values(HealthRules.sums(session(SleepPhase.OTHER to 400))))
        assertEquals(listOf(480L, null, null, null, 20L), values(HealthRules.sums(session(SleepPhase.AWAKE to 20))))
    }

    @Test
    fun noValueIsShownAsText() {
        assertEquals("HealthRecord", HealthRecord(now, 71.5).toString())
        assertEquals("SleepSession", night(now).toString())
        assertEquals("SleepSums", HealthRules.sums(night(now)).toString())
    }
}
