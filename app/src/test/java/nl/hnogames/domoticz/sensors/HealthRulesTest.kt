package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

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
        val last = night(now.minusSeconds(3600))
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

    private fun sleep(from: String, to: String, vararg stages: SleepStage) =
        SleepSession(at(from), at(to), stages.toList())

    private fun stage(phase: SleepPhase, from: String, to: String) = SleepStage(phase, at(from), at(to))

    @Test
    fun aNapDoesNotReplaceTheNight() {
        val night = sleep("2026-06-09T22:00:00Z", "2026-06-10T06:00:00Z")
        val nap = sleep("2026-06-10T13:00:00Z", "2026-06-10T13:30:00Z")
        assertSame(night, HealthRules.lastSleep(listOf(nap, night), at("2026-06-10T18:00:00Z")))
        // a shorter night after it is the last one, though the longer one is less than a day older
        val next = sleep("2026-06-11T01:00:00Z", "2026-06-11T05:00:00Z")
        assertSame(next, HealthRules.lastSleep(listOf(next, nap, night), at("2026-06-11T05:30:00Z")))
        // with no night the newest nap
        assertSame(nap, HealthRules.lastSleep(listOf(nap), at("2026-06-10T18:00:00Z")))
    }

    @Test
    fun ofOverlappingSessionsTheOneWithStagesCounts() {
        val plain = sleep("2026-06-09T21:00:00Z", "2026-06-10T07:00:00Z")
        val staged = sleep(
            "2026-06-09T22:00:00Z", "2026-06-10T06:00:00Z",
            stage(SleepPhase.DEEP, "2026-06-09T22:00:00Z", "2026-06-10T01:00:00Z"),
        )
        val awake = sleep(
            "2026-06-09T22:00:00Z", "2026-06-10T06:30:00Z",
            stage(SleepPhase.AWAKE, "2026-06-09T22:00:00Z", "2026-06-09T22:10:00Z"),
        )
        val now = at("2026-06-10T12:00:00Z")
        assertSame(staged, HealthRules.lastSleep(listOf(plain, awake, staged), now))
        assertSame(awake, HealthRules.lastSleep(listOf(plain, awake), now))
        assertNull(HealthRules.lastSleep(listOf(sleep("2026-06-10T07:00:00Z", "2026-06-10T07:00:00Z")), now))
    }

    private fun written(app: String, from: String, to: String, vararg stages: SleepStage) =
        SleepSession(at(from), at(to), stages.toList(), app)

    private fun deep(from: String, to: String) = stage(SleepPhase.DEEP, from, to)

    private fun last(now: String, vararg sessions: SleepSession) = HealthRules.lastSleep(sessions.toList(), at(now))

    private val noon = "2026-06-10T12:00:00Z"

    @Test
    fun aLittleMoreDetailDoesNotDropTheNight() {
        val night = written("phone", "2026-06-09T23:00:00Z", "2026-06-10T07:00:00Z")
        val watch = written(
            "watch", "2026-06-10T05:30:00Z", "2026-06-10T07:00:00Z",
            deep("2026-06-10T05:30:00Z", "2026-06-10T07:00:00Z"),
        )
        assertSame(night, last(noon, night, watch))
        val doze = written(
            "watch", "2026-06-09T22:30:00Z", "2026-06-09T23:05:00Z",
            deep("2026-06-09T22:30:00Z", "2026-06-09T23:05:00Z"),
        )
        assertSame(night, last(noon, doze, night))
        // half of the less detailed one is enough
        val half = written(
            "watch", "2026-06-10T03:00:00Z", "2026-06-10T07:00:00Z",
            deep("2026-06-10T03:00:00Z", "2026-06-10T07:00:00Z"),
        )
        assertSame(half, last(noon, night, half))
    }

    @Test
    fun aSplitNightIsOneNightAndTheGapIsNoSleep() {
        val first = written("watch", "2026-06-09T23:00:00Z", "2026-06-10T03:00:00Z")
        val second = written("watch", "2026-06-10T04:00:00Z", "2026-06-10T07:00:00Z")
        val sums = HealthRules.sums(last(noon, second, first)!!)
        assertEquals(420L, sums.duration)
        assertNull(sums.awake)
        assertEquals(first.start to second.end, sums.fellAsleep to sums.wokeUp)
        // two hours apart are two sleeps, and so are those of two apps
        val late = written("watch", "2026-06-10T05:00:00Z", "2026-06-10T08:00:00Z")
        assertSame(first, last(noon, first, written("watch", "2026-06-10T05:00:00Z", "2026-06-10T07:00:00Z")))
        assertSame(late, last(noon, first, late))
        assertSame(first, last(noon, first, written("phone", "2026-06-10T04:00:00Z", "2026-06-10T06:00:00Z")))
    }

    @Test
    fun noMinuteCountsTwice() {
        val growing = written(
            "watch", "2026-06-09T23:00:00Z", "2026-06-10T03:00:00Z",
            deep("2026-06-09T23:00:00Z", "2026-06-10T01:00:00Z"),
        )
        val grown = written(
            "watch", "2026-06-09T23:00:00Z", "2026-06-10T07:00:00Z",
            deep("2026-06-09T23:00:00Z", "2026-06-10T02:00:00Z"),
        )
        val sums = HealthRules.sums(last(noon, grown, growing)!!)
        assertEquals(480L, sums.duration)
        assertEquals(180L, sums.deep)
        val other = written("phone", "2026-06-09T23:00:00Z", "2026-06-10T06:00:00Z")
        assertEquals(480L, HealthRules.sums(last(noon, other, written("watch", "2026-06-09T23:00:00Z", "2026-06-10T07:00:00Z"))!!).duration)
    }

    @Test
    fun threeAppsWhichRecordOneNight() {
        val phone = written("phone", "2026-06-09T22:50:00Z", "2026-06-10T07:10:00Z")
        val ring = written(
            "ring", "2026-06-09T23:00:00Z", "2026-06-10T07:00:00Z",
            stage(SleepPhase.AWAKE, "2026-06-10T01:00:00Z", "2026-06-10T01:10:00Z"),
        )
        // in two parts, neither of which alone covers half of the others
        val first = written(
            "watch", "2026-06-09T23:00:00Z", "2026-06-10T02:30:00Z",
            deep("2026-06-09T23:00:00Z", "2026-06-10T00:00:00Z"),
        )
        val second = written(
            "watch", "2026-06-10T03:00:00Z", "2026-06-10T06:30:00Z",
            deep("2026-06-10T03:00:00Z", "2026-06-10T04:00:00Z"),
        )
        val sums = HealthRules.sums(last(noon, phone, second, ring, first)!!)
        assertEquals(420L, sums.duration)
        assertEquals(120L, sums.deep)
    }

    @Test
    fun aShiftWorkersLaterSleepWins() {
        val day = written("watch", "2026-06-09T09:00:00Z", "2026-06-09T17:00:00Z")
        val night = written("watch", "2026-06-09T23:00:00Z", "2026-06-10T06:30:00Z")
        assertSame(night, last(noon, day, night))
        // while it is still being written: of less than three hours it does not yet replace the day sleep
        val begun = written("watch", "2026-06-09T23:00:00Z", "2026-06-10T01:00:00Z")
        assertSame(day, last("2026-06-10T01:30:00Z", day, begun))
        val longer = written("watch", "2026-06-09T23:00:00Z", "2026-06-10T02:00:00Z")
        assertSame(longer, last("2026-06-10T02:30:00Z", day, longer))
    }

    @Test
    fun aNightWithTheClockGoingForward() {
        val night = SleepSession(
            at("2026-03-28T22:00:00Z"), at("2026-03-29T05:00:00Z"),
            startOffset = ZoneOffset.ofHours(1), endOffset = ZoneOffset.ofHours(2),
        )
        val sums = HealthRules.sums(last("2026-03-29T10:00:00Z", night)!!)
        assertEquals(420L, sums.duration)
        assertEquals(ZoneOffset.ofHours(1) to ZoneOffset.ofHours(2), sums.fellAsleepOffset to sums.wokeUpOffset)
    }

    @Test
    fun timeAwakeIsNoSleep() {
        val sums = HealthRules.sums(
            sleep(
                "2026-06-09T22:00:00Z", "2026-06-10T06:00:00Z",
                stage(SleepPhase.AWAKE, "2026-06-09T22:00:00Z", "2026-06-09T22:20:00Z"),
                stage(SleepPhase.LIGHT, "2026-06-09T22:20:00Z", "2026-06-10T05:45:00Z"),
                stage(SleepPhase.AWAKE, "2026-06-10T05:45:00Z", "2026-06-10T06:10:00Z"),
            ),
        )
        assertEquals(listOf(445L, 0L, 445L, 0L, 35L), values(sums))
        assertEquals(at("2026-06-09T22:20:00Z"), sums.fellAsleep)
        assertEquals(at("2026-06-10T05:45:00Z"), sums.wokeUp)
        val plain = HealthRules.sums(sleep("2026-06-09T22:00:00Z", "2026-06-10T06:00:00Z"))
        assertEquals(at("2026-06-09T22:00:00Z"), plain.fellAsleep)
        assertEquals(at("2026-06-10T06:00:00Z"), plain.wokeUp)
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
        assertEquals(listOf(475L, 45L, 90L, 0L, 5L), values(sums))
    }

    @Test
    fun aPhaseWhichASessionDoesNotTellIsNotZero() {
        assertEquals(listOf(480L, null, null, null, null), values(HealthRules.sums(session())))
        assertEquals(listOf(480L, null, null, null, null), values(HealthRules.sums(session(SleepPhase.OTHER to 400))))
        assertEquals(listOf(460L, null, null, null, 20L), values(HealthRules.sums(session(SleepPhase.AWAKE to 20))))
    }

    @Test
    fun partsOfOneAppWithAndWithoutStagesAreOneNight() {
        val staged = written(
            "watch", "2026-06-09T23:00:00Z", "2026-06-10T03:00:00Z",
            deep("2026-06-09T23:00:00Z", "2026-06-10T01:00:00Z"),
        )
        val bare = written("watch", "2026-06-10T03:30:00Z", "2026-06-10T07:00:00Z")
        val sums = HealthRules.sums(last(noon, bare, staged)!!)
        // time awake of a part only would look like that of the whole night
        assertEquals(listOf(450L, null, null, null, null), values(sums))
        assertEquals(staged.start to bare.end, sums.fellAsleep to sums.wokeUp)
        // a short part without stages after a long one with them
        val long = written(
            "watch", "2026-06-09T23:00:00Z", "2026-06-10T05:00:00Z",
            deep("2026-06-09T23:00:00Z", "2026-06-10T05:00:00Z"),
        )
        val tail = written("watch", "2026-06-10T05:30:00Z", "2026-06-10T07:00:00Z")
        val both = HealthRules.sums(last(noon, long, tail)!!)
        assertEquals(450L, both.duration)
        assertNull(both.deep)
        assertEquals(tail.end, both.wokeUp)
    }

    @Test
    fun aNightWhichMayStillGrowIsSettling() {
        val night = sleep("2026-06-09T23:00:00Z", "2026-06-10T07:00:00Z")
        fun settling(now: String) = HealthRules.settling(listOf(night), at(now))
        assertTrue(settling("2026-06-10T07:29:00Z"))
        assertFalse(settling("2026-06-10T07:30:00Z"))
        // what does not count holds nothing back
        assertFalse(HealthRules.settling(listOf(sleep("2026-06-09T07:00:00Z", "2026-06-10T07:00:00Z")), at("2026-06-10T07:10:00Z")))
        assertFalse(HealthRules.settling(emptyList(), at(noon)))
    }

    @Test
    fun aPartBetweenTwoStagedOnesFillsTheirGap() {
        fun part(from: String, to: String) = written("watch", from, to, deep(from, to))
        val first = part("2026-06-09T23:00:00Z", "2026-06-10T01:00:00Z")
        val between = written("watch", "2026-06-10T01:10:00Z", "2026-06-10T02:30:00Z")
        val second = part("2026-06-10T02:40:00Z", "2026-06-10T07:00:00Z")
        val sums = HealthRules.sums(last(noon, second, between, first)!!)
        assertEquals(460L, sums.duration)
        assertNull(sums.deep)
    }

    @Test
    fun sleepNeverTakesLongerThanFromFallingAsleepToWakingUp() {
        val late = sleep(
            "2026-06-09T23:00:00Z", "2026-06-10T07:00:00Z",
            stage(SleepPhase.LIGHT, "2026-06-09T23:20:00Z", "2026-06-10T07:00:00Z"),
        )
        val one = sleep(
            "2026-06-09T23:00:00Z", "2026-06-10T07:00:00Z",
            stage(SleepPhase.REM, "2026-06-10T02:00:00Z", "2026-06-10T03:00:00Z"),
        )
        for (night in listOf(late, one)) {
            val sums = HealthRules.sums(night)
            assertEquals(480L, sums.duration)
            assertEquals(night.start to night.end, sums.fellAsleep to sums.wokeUp)
        }
        // time awake which does not begin with the session is within the night
        val later = HealthRules.sums(
            sleep(
                "2026-06-09T23:00:00Z", "2026-06-10T07:00:00Z",
                stage(SleepPhase.AWAKE, "2026-06-09T23:10:00Z", "2026-06-09T23:20:00Z"),
            ),
        )
        assertEquals(at("2026-06-09T23:00:00Z"), later.fellAsleep)
    }

    @Test
    fun aSessionOfMoreThanSixteenHoursIsNoSleep() {
        val long = sleep("2026-06-09T13:00:00Z", "2026-06-10T07:00:00Z")
        val most = sleep("2026-06-09T15:00:00Z", "2026-06-10T07:00:00Z")
        assertNull(last(noon, long))
        assertSame(most, last(noon, most))
    }

    @Test
    fun whileASleepHasJustEndedThereIsNone() {
        val before = written("watch", "2026-06-08T23:00:00Z", "2026-06-09T07:00:00Z")
        val tonight = written("watch", "2026-06-09T23:00:00Z", "2026-06-10T07:00:00Z")
        assertNull(last("2026-06-10T07:29:00Z", before, tonight))
        assertSame(tonight, last("2026-06-10T07:30:00Z", before, tonight))
    }

    @Test
    fun aDozeReplacesANightOnlyADayLater() {
        val early = written("watch", "2026-06-09T23:00:00Z", "2026-06-10T05:00:00Z")
        val doze = written("watch", "2026-06-10T22:00:00Z", "2026-06-10T23:00:00Z")
        assertSame(early, last("2026-06-11T00:00:00Z", early, doze))
        val later = written("watch", "2026-06-11T05:00:00Z", "2026-06-11T06:00:00Z")
        assertSame(later, last("2026-06-11T07:00:00Z", early, later))
    }

    @Test
    fun noValueIsShownAsText() {
        assertEquals("HealthRecord", HealthRecord(now, 71.5).toString())
        assertEquals("SleepSession", night(now).toString())
        assertEquals("SleepSums", HealthRules.sums(night(now)).toString())
    }
}
