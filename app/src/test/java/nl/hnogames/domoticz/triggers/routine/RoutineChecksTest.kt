package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.ui.sun.SunTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

class RoutineChecksTest {
    private val zone = ZoneId.of("Europe/Amsterdam")

    /** 2027-01-01 is a Friday. */
    private fun at(text: String): Instant = LocalDateTime.parse(text).atZone(zone).toInstant()

    private fun window(start: Int, end: Int) = RoutineCheck.TimeWindow(start * 60, end * 60)
    private fun days(vararg d: Int) = RoutineCheck.Weekdays(d.toSet())
    private fun sensor(min: Double? = 10.0, max: Double? = 20.0, maxAge: Int = 7200) =
        RoutineCheck.SensorRange(7, "Room", "Temp", min, max, maxAge)

    /** Sunrise 07:00, sunset 19:00. */
    private val sun = SunTimes(sunrise = 7 * 60, sunset = 19 * 60)

    private fun reasons(checks: List<RoutineCheck>, time: String, facts: CheckFacts = sunAt(time)) =
        RoutineChecks.evaluate(checks, at(time), zone, facts, Locale.ENGLISH).blocks.map { it.reason }

    /** The server's clock agrees with the phone's. */
    private fun sunAt(time: String, times: SunTimes = sun) =
        CheckFacts(SunReading(times, LocalDateTime.ofInstant(at(time), zone), at(time)))

    private fun passes(check: RoutineCheck, time: String, facts: CheckFacts = sunAt(time)) =
        reasons(listOf(check), time, facts).isEmpty()

    private fun reading(value: Double?, time: String? = "2027-01-01T11:00", name: String? = "Room") =
        CheckFacts(sensors = mapOf(SensorKey(7, "Temp") to SensorReading(value, time?.let(::at), name)))

    private fun sensorReasons(check: RoutineCheck.SensorRange, facts: CheckFacts) =
        reasons(listOf(check), "2027-01-01T12:00", facts)

    @Test fun noChecksPass() {
        val result = RoutineChecks.evaluate(emptyList(), at("2027-01-01T12:00"), zone, CheckFacts(), Locale.ENGLISH)
        assertTrue(result.passed)
        assertFalse(result.unreadable)
    }

    @Test fun windowIsStartInclusiveEndExclusive() {
        assertFalse(passes(window(8, 10), "2027-01-01T07:59:59"))
        assertTrue(passes(window(8, 10), "2027-01-01T08:00"))
        assertTrue(passes(window(8, 10), "2027-01-01T09:59:59"))
        assertEquals(listOf(CheckReason.OUTSIDE_TIME), reasons(listOf(window(8, 10)), "2027-01-01T10:00"))
    }

    @Test fun windowMayCrossMidnight() {
        assertTrue(passes(window(22, 6), "2027-01-01T22:00"))
        assertTrue(passes(window(22, 6), "2027-01-01T23:59"))
        assertTrue(passes(window(22, 6), "2027-01-02T00:00"))
        assertTrue(passes(window(22, 6), "2027-01-02T05:59"))
        assertFalse(passes(window(22, 6), "2027-01-02T06:00"))
        assertFalse(passes(window(22, 6), "2027-01-01T21:59"))
    }

    @Test fun emptyOrOutOfRangeWindowIsInvalid() {
        for (w in listOf(window(8, 8), RoutineCheck.TimeWindow(-1, 60), RoutineCheck.TimeWindow(0, 1440))) {
            val result = RoutineChecks.evaluate(listOf(w), at("2027-01-01T08:00"), zone, CheckFacts(), Locale.ENGLISH)
            assertEquals(listOf(CheckReason.INVALID), result.blocks.map { it.reason })
            assertTrue(result.unreadable)
        }
    }

    @Test fun windowUsesTheGivenZone() {
        val noonUtc = LocalDateTime.parse("2027-01-01T12:00").toInstant(ZoneOffset.UTC)
        assertTrue(RoutineChecks.evaluate(listOf(window(13, 14)), noonUtc, zone, CheckFacts(), Locale.ENGLISH).passed)
        assertFalse(RoutineChecks.evaluate(listOf(window(13, 14)), noonUtc, ZoneOffset.UTC, CheckFacts(), Locale.ENGLISH).passed)
    }

    @Test fun springForwardSkipsTheHour() {
        // 2027-03-28: 01:59 is followed by 03:00
        val before = Instant.parse("2027-03-28T00:59:00Z")
        val after = Instant.parse("2027-03-28T01:00:00Z")
        fun ok(w: RoutineCheck, t: Instant) = RoutineChecks.evaluate(listOf(w), t, zone, CheckFacts(), Locale.ENGLISH).passed
        assertTrue(ok(window(1, 2), before))
        assertFalse(ok(window(1, 2), after))
        assertFalse(ok(window(2, 3), before))
        assertFalse(ok(window(2, 3), after))
        assertTrue(ok(window(3, 4), after))
    }

    @Test fun fallBackRepeatsTheHour() {
        // 2027-10-31: 02:00..02:59 happens twice
        for (t in listOf("2027-10-31T00:30:00Z", "2027-10-31T01:30:00Z")) {
            assertTrue(RoutineChecks.evaluate(listOf(window(2, 3)), Instant.parse(t), zone, CheckFacts(), Locale.ENGLISH).passed)
        }
    }

    @Test fun sensorAgeIsElapsedTimeAcrossDaylightSaving() {
        val check = sensor(maxAge = 3600)
        fun run(read: String, now: String) = RoutineChecks.evaluate(
            listOf(check), Instant.parse(now), zone,
            CheckFacts(sensors = mapOf(SensorKey(7, "Temp") to SensorReading(15.0, Instant.parse(read), "Room"))), Locale.ENGLISH,
        ).passed
        // wall clock 01:30 to 03:00 is half an hour; 02:30 to 02:30 is a full hour
        assertTrue(run("2027-03-28T00:30:00Z", "2027-03-28T01:00:00Z"))
        assertTrue(run("2027-10-31T00:30:00Z", "2027-10-31T01:30:00Z"))
        assertFalse(run("2027-10-31T00:29:59Z", "2027-10-31T01:30:00Z"))
    }

    @Test fun weekdayIsTheCurrentDay() {
        assertTrue(passes(days(5), "2027-01-01T00:00"))
        assertEquals(listOf(CheckReason.WRONG_DAY), reasons(listOf(days(5)), "2027-01-02T00:00"))
        assertTrue(reasons(listOf(days(5), window(8, 10)), "2027-01-01T09:00").isEmpty())
    }

    @Test fun weekdayIsTheDayAnOvernightWindowStarted() {
        val checks = listOf(window(22, 6), days(5))
        assertTrue(reasons(checks, "2027-01-01T23:00").isEmpty())
        assertTrue(reasons(checks, "2027-01-02T02:00").isEmpty())
        assertEquals(listOf(CheckReason.WRONG_DAY), reasons(checks, "2027-01-01T02:00"))
        assertEquals(listOf(CheckReason.WRONG_DAY), reasons(checks, "2027-01-02T23:00"))
    }

    @Test fun weekdayWithSeveralWindowsFollowsTheOvernightOne() {
        val checks = listOf(window(22, 6), window(1, 5), days(5))
        assertTrue(reasons(checks, "2027-01-02T02:00").isEmpty())
        assertEquals(listOf(CheckReason.WRONG_DAY), reasons(checks, "2027-01-01T02:00"))
    }

    @Test fun weekdayWithNightIsTheDayTheNightStarted() {
        val checks = listOf(RoutineCheck.Night(), days(5))
        assertTrue(reasons(checks, "2027-01-01T20:00").isEmpty())
        assertTrue(reasons(checks, "2027-01-02T02:00").isEmpty())
        assertEquals(listOf(CheckReason.WRONG_DAY), reasons(checks, "2027-01-01T02:00"))
    }

    @Test fun nightThatStartsAfterMidnightBelongsToThatDay() {
        val checks = listOf(RoutineCheck.Night(sunsetOffsetMin = 360), days(5))
        assertTrue(reasons(checks, "2027-01-01T02:00").isEmpty())
        assertEquals(listOf(CheckReason.WRONG_DAY), reasons(checks, "2027-01-02T02:00"))
    }

    @Test fun weekdayWithUnreadableNightOnlyBlocksWhenNeitherDayWouldDo() {
        assertEquals(listOf(CheckReason.NO_SUN_TIMES), reasons(listOf(RoutineCheck.Night(), days(5)), "2027-01-02T02:00", CheckFacts()))
        assertEquals(listOf(CheckReason.WRONG_DAY), reasons(listOf(RoutineCheck.Night(), days(2)), "2027-01-02T02:00", CheckFacts()))
    }

    @Test fun nightBoundariesWithOffsets() {
        val night = RoutineCheck.Night(sunsetOffsetMin = -30, sunriseOffsetMin = 15)
        assertFalse(passes(night, "2027-01-01T18:29"))
        assertTrue(passes(night, "2027-01-01T18:30"))
        assertTrue(passes(night, "2027-01-02T07:14"))
        assertEquals(listOf(CheckReason.NOT_NIGHT), reasons(listOf(night), "2027-01-02T07:15"))
    }

    /** The server is nine hours ahead of the phone's zone; [time] is on the phone's clock. */
    private fun farServer(time: String) = CheckFacts(SunReading(sun, LocalDateTime.parse(time).plusHours(9), at(time)))

    @Test fun nightIsJudgedOnTheServersClockAndDate() {
        // 10:30 on the phone is 19:30 at the server
        assertTrue(passes(RoutineCheck.Night(), "2027-01-01T10:30", farServer("2027-01-01T10:30")))
        assertFalse(passes(RoutineCheck.Night(), "2027-01-01T23:00", farServer("2027-01-01T23:00")))
        // Saturday 02:00 at the server is still the night that began on Friday
        val checks = listOf(RoutineCheck.Night(), days(5))
        assertTrue(reasons(checks, "2027-01-01T17:00", farServer("2027-01-01T17:00")).isEmpty())
    }

    @Test fun weekdayWithNightAllowsTheDayTheServerAlreadyHas() {
        // Friday 23:30 on the phone, Saturday 01:30 at the server, where the night begins at 01:00
        val checks = listOf(RoutineCheck.Night(sunsetOffsetMin = 360), days(6))
        val time = "2027-01-01T23:30"
        val facts = CheckFacts(SunReading(sun, LocalDateTime.parse(time).plusHours(2), at(time)))
        assertTrue(RoutineChecks.needed(checks, at(time), zone).sun)
        assertTrue(reasons(checks, time, facts).isEmpty())
    }

    @Test fun nightIsJudgedAtTheTimeAskedNotWhenTheSunWasRead() {
        val readLater = sunAt("2027-01-01T19:05")
        assertTrue(passes(RoutineCheck.Night(), "2027-01-01T19:00", readLater))
        assertFalse(passes(RoutineCheck.Night(), "2027-01-01T18:59", readLater))
    }

    @Test fun nightWithSunsetPastMidnight() {
        val summer = SunTimes(sunrise = 2 * 60, sunset = 30)
        fun night(time: String) = passes(RoutineCheck.Night(), time, sunAt(time, summer))
        assertTrue(night("2027-01-01T01:00"))
        assertFalse(night("2027-01-01T23:00"))
    }

    @Test fun nightWithoutSunTimesIsUnreadable() {
        val time = "2027-01-01T23:00"
        for (facts in listOf(CheckFacts(), sunAt(time, SunTimes(sunrise = 420)), sunAt(time, SunTimes(sunset = 1140)))) {
            val result = RoutineChecks.evaluate(listOf(RoutineCheck.Night()), at("2027-01-01T23:00"), zone, facts, Locale.ENGLISH)
            assertEquals(listOf(CheckReason.NO_SUN_TIMES), result.blocks.map { it.reason })
            assertTrue(result.unreadable)
        }
    }

    @Test fun offsetsThatRemoveTheNightNeverMatch() {
        val short = sunAt("2027-01-01T12:00", SunTimes(sunrise = 3 * 60, sunset = 23 * 60))
        val check = RoutineCheck.Night(sunsetOffsetMin = 300)
        assertEquals(listOf(CheckReason.NOT_NIGHT), reasons(listOf(check), "2027-01-01T12:00", short))
    }

    @Test fun offsetsThatFillTheDayAreInvalid() {
        val check = RoutineCheck.Night(sunsetOffsetMin = -720, sunriseOffsetMin = 720)
        assertEquals(listOf(CheckReason.INVALID), reasons(listOf(check), "2027-01-01T12:00"))
    }

    @Test fun sensorRangeIsInclusive() {
        assertTrue(sensorReasons(sensor(), reading(10.0)).isEmpty())
        assertTrue(sensorReasons(sensor(), reading(20.0)).isEmpty())
        assertEquals(listOf(CheckReason.BELOW_MIN), sensorReasons(sensor(), reading(9.99)))
        assertEquals(listOf(CheckReason.ABOVE_MAX), sensorReasons(sensor(), reading(20.01)))
        assertTrue(sensorReasons(sensor(max = null), reading(1e9)).isEmpty())
        assertTrue(sensorReasons(sensor(min = null), reading(-1e9)).isEmpty())
        assertTrue(sensorReasons(sensor(min = -10.0, max = -5.0), reading(-7.0)).isEmpty())
    }

    @Test fun missingOrBadReadingIsUnreadable() {
        assertEquals(listOf(CheckReason.NO_READING), sensorReasons(sensor(), CheckFacts()))
        assertEquals(listOf(CheckReason.NO_READING), sensorReasons(sensor(), reading(null)))
        assertEquals(listOf(CheckReason.NO_READING), sensorReasons(sensor(), reading(15.0, null)))
        for (v in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertEquals(listOf(CheckReason.BAD_VALUE), sensorReasons(sensor(), reading(v)))
        }
    }

    @Test fun staleAndFutureReadingsAreUnreadable() {
        assertTrue(sensorReasons(sensor(), reading(15.0, "2027-01-01T10:00")).isEmpty())
        assertEquals(listOf(CheckReason.STALE), sensorReasons(sensor(), reading(15.0, "2027-01-01T09:59:59")))
        assertTrue(sensorReasons(sensor(), reading(15.0, "2027-01-01T12:05")).isEmpty())
        assertEquals(listOf(CheckReason.FUTURE_READING), sensorReasons(sensor(), reading(15.0, "2027-01-01T12:05:01")))
        assertEquals(2 * 60 * 60, RoutineCheck.SensorRange(1, "a", "Temp", 1.0, null).maxAgeSeconds)
    }

    @Test fun badSensorSettingsAreInvalid() {
        val bad = listOf(
            sensor(null, null), sensor(Double.NaN, null), sensor(null, Double.POSITIVE_INFINITY),
            sensor(5.0, 4.0), sensor(maxAge = 0),
        )
        for (c in bad) assertEquals(listOf(CheckReason.INVALID), sensorReasons(c, reading(15.0)))
    }

    @Test fun badWeekdaysAreInvalid() {
        for (c in listOf(days(), days(0), days(8))) assertEquals(listOf(CheckReason.INVALID), reasons(listOf(c), "2027-01-01T12:00"))
    }

    @Test fun everyBlockingCheckIsReportedWithItsPlace() {
        val checks = listOf(RoutineCheck.Night(), sensor())
        val result = RoutineChecks.evaluate(checks, at("2027-01-01T12:00"), zone, sunAt("2027-01-01T12:00"), Locale.ENGLISH)
        assertEquals(listOf(0 to CheckReason.NOT_NIGHT, 1 to CheckReason.NO_READING), result.blocks.map { it.index to it.reason })
        // one check already said no
        assertFalse(result.unreadable)
    }

    @Test fun unreadableOnlyWhenNoBlockingCheckCouldBeJudged() {
        val result = RoutineChecks.evaluate(
            listOf(RoutineCheck.Night(), sensor()), at("2027-01-01T12:00"), zone, CheckFacts(), Locale.ENGLISH,
        )
        assertEquals(listOf(CheckReason.NO_SUN_TIMES, CheckReason.NO_READING), result.blocks.map { it.reason })
        assertTrue(result.unreadable)
    }

    @Test fun aSensorWithAnotherNameIsNotRead() {
        for (facts in listOf(reading(15.0, name = "Garage"), reading(15.0, name = null), reading(null, name = "Garage"))) {
            val result = RoutineChecks.evaluate(listOf(sensor()), at("2027-01-01T12:00"), zone, facts, Locale.ENGLISH)
            assertEquals(listOf(CheckReason.CHANGED), result.blocks.map { it.reason })
            assertTrue(result.unreadable)
        }
        assertTrue(sensorReasons(sensor(), reading(15.0, name = " ROOM ")).isEmpty())
    }

    @Test fun namesThatFoldToNothingMustBeTheSameText() {
        fun same(current: String?, stored: String?) = RoutineChecks.sameName(current, stored, Locale.ENGLISH)
        assertFalse(same("\uD83C\uDF21", "\uD83D\uDEAA"))
        assertFalse(same(null, ""))
        assertFalse(same("\uD83C\uDF21", "Room"))
        assertTrue(same(" \uD83C\uDF21 ", "\uD83C\uDF21"))
        assertTrue(same("ROOM", " room "))
    }

    @Test fun neededFacts() {
        val checks = listOf(window(8, 18), RoutineCheck.Night(), sensor(), sensor(min = 1.0), sensor().copy(field = "Humidity"))
        val needed = RoutineChecks.needed(checks, at("2027-01-01T12:00"), zone)
        assertTrue(needed.sun)
        assertEquals(listOf(SensorKey(7, "Temp"), SensorKey(7, "Humidity")), needed.sensors)
        assertEquals(listOf(7), needed.sensorIdx)
    }

    @Test fun nothingIsReadWhenATimeCheckBlocks() {
        val checks = listOf(sensor(), RoutineCheck.Night(), window(8, 10))
        assertEquals(FactsNeeded.NOTHING, RoutineChecks.needed(checks, at("2027-01-01T12:00"), zone))
        assertEquals(listOf(CheckReason.OUTSIDE_TIME), reasons(checks, "2027-01-01T12:00", CheckFacts()))
        assertEquals(FactsNeeded.NOTHING, RoutineChecks.needed(listOf(days(1), sensor()), at("2027-01-01T12:00"), zone))
        // with a night the day may still be yesterday, unless that does not fit either
        assertTrue(RoutineChecks.needed(listOf(RoutineCheck.Night(), days(4)), at("2027-01-01T02:00"), zone).sun)
        assertEquals(FactsNeeded.NOTHING, RoutineChecks.needed(listOf(RoutineCheck.Night(), days(2)), at("2027-01-01T02:00"), zone))
    }
}
