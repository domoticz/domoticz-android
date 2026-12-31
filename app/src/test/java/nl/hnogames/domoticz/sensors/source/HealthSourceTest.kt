package nl.hnogames.domoticz.sensors.source

import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import nl.hnogames.domoticz.sensors.HealthGroup
import nl.hnogames.domoticz.sensors.HealthKind
import nl.hnogames.domoticz.sensors.HealthRecord
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SendPlan
import nl.hnogames.domoticz.sensors.Sent
import nl.hnogames.domoticz.sensors.SleepSession
import nl.hnogames.domoticz.sensors.SensorEncoder
import nl.hnogames.domoticz.sensors.SensorNeeds
import nl.hnogames.domoticz.sensors.health
import nl.hnogames.domoticz.sensors.SensorValue
import nl.hnogames.domoticz.ui.sensors.AskStep
import nl.hnogames.domoticz.ui.sensors.HealthAsk
import nl.hnogames.domoticz.ui.sensors.askStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class HealthSourceTest {
    private class Link(
        var availability: HealthAvailability = HealthAvailability.AVAILABLE,
        var granted: Set<String>? = setOf(HealthKind.STEPS.permission, HealthPermissions.BACKGROUND),
        var background: Boolean = true,
        var answer: (HealthKind) -> HealthAnswer<Double> = { HealthAnswer.Value(1200.0) },
    ) : HealthLink {
        val asked = ArrayList<Pair<HealthKind, Pair<Instant, Instant>>>()
        val limits = ArrayList<Long>()
        override fun availability() = availability
        override fun backgroundAvailable() = background
        override fun granted() = granted
        override fun total(kind: HealthKind, from: Instant, to: Instant, timeoutMs: Long): HealthAnswer<Double> {
            asked += kind to (from to to)
            limits += timeoutMs
            return answer(kind)
        }

        var sessions: HealthAnswer<List<SleepSession>> = HealthAnswer.Value(emptyList())
        val sleepAsked = ArrayList<Pair<Instant, Instant>>()
        override fun sleep(from: Instant, to: Instant, timeoutMs: Long): HealthAnswer<List<SleepSession>> {
            sleepAsked += from to to
            limits += timeoutMs
            return sessions
        }

        var records: (HealthKind) -> HealthAnswer<List<HealthRecord>> = { HealthAnswer.Value(emptyList()) }
        val recordsAsked = ArrayList<Pair<HealthKind, Pair<Instant, Instant>>>()
        override fun records(
            kind: HealthKind, from: Instant, to: Instant, timeoutMs: Long,
        ): HealthAnswer<List<HealthRecord>> {
            recordsAsked += kind to (from to to)
            limits += timeoutMs
            return records(kind)
        }

        override fun permissionContract(): ActivityResultContract<Set<String>, Set<String>> = error("not used")
        override fun settings(): Intent = error("not used")
    }

    private val problems = ArrayList<Map<HealthKind, HealthProblem?>>()

    private fun source(link: Link, at: String = "2026-03-29T10:00:00Z", elapsed: () -> Long = { 0 }) =
        LinkHealth(link, { ZoneId.of("Europe/Amsterdam") }, { Instant.parse(at) }, { problems += it }, elapsed)

    private fun sent(sensor: PhoneSensor, source: HealthSource): String? =
        sensor.health?.let(source::reading)?.let { SensorEncoder.encode(sensor, it) }?.svalue

    @Test
    fun aTimeIsInTheZoneOfItsSessionAndNotSentAgainForAnotherOne() {
        val sensors = listOf(PhoneSensor.LAST_FELL_ASLEEP, PhoneSensor.LAST_WOKE_UP)
        val start = Instant.parse("2026-03-28T22:00:00Z")
        val end = Instant.parse("2026-03-29T05:00:00Z")
        fun values(session: SleepSession, zone: String): List<SensorValue> {
            val link = Link()
            link.sessions = HealthAnswer.Value(listOf(session))
            val source = LinkHealth(link, { ZoneId.of(zone) }, { Instant.parse("2026-03-29T10:00:00Z") })
            source.prepare(sensors)
            return sensors.map { SensorEncoder.encode(it, source.reading(it.health!!)!!)!! }
        }
        // the night in which the clock went forward
        val own = SleepSession(start, end, startOffset = ZoneOffset.ofHours(1), endOffset = ZoneOffset.ofHours(2))
        for (zone in listOf("Europe/Amsterdam", "America/New_York")) {
            assertEquals(listOf("2026-03-28 23:00", "2026-03-29 07:00"), values(own, zone).map { it.svalue })
        }
        val bare = SleepSession(start, end)
        val sent = values(bare, "Europe/Amsterdam")
        val moved = values(bare, "America/New_York")
        assertEquals(listOf("2026-03-28 18:00", "2026-03-29 01:00"), moved.map { it.svalue })
        val next = values(SleepSession(start.plusSeconds(60), end.plusSeconds(60)), "America/New_York")
        sensors.forEachIndexed { i, sensor ->
            val last = Sent(0, sent[i].svalue, 0, sent[i].addressAt)
            assertNull(SendPlan.due(sensor, last, moved[i], 1))
            assertEquals(SendPlan.Due.CHANGED, SendPlan.due(sensor, last, next[i], 1))
        }
    }

    private fun read(link: Link): String? {
        val source = source(link)
        source.prepare(listOf(PhoneSensor.STEPS_TODAY))
        source.prepare(listOf(PhoneSensor.STEPS_TODAY))
        return sent(PhoneSensor.STEPS_TODAY, source)
    }

    @Test
    fun readsOnceFromLocalMidnight() {
        val link = Link()
        assertEquals("1200", read(link))
        // the day on which the clock is put forward starts an hour before UTC midnight
        assertEquals(
            listOf(HealthKind.STEPS to (Instant.parse("2026-03-28T23:00:00Z") to Instant.parse("2026-03-29T10:00:00Z"))),
            link.asked,
        )
        assertEquals(listOf(mapOf<HealthKind, HealthProblem?>(HealthKind.STEPS to null)), problems)
    }

    @Test
    fun eachTotalHasItsUnitAndPrecision() {
        val totals = mapOf(
            PhoneSensor.STEPS_TODAY to (8123.0 to "8123"),
            PhoneSensor.DISTANCE_TODAY to (6.25001 to "6.3"),
            PhoneSensor.FLOORS_TODAY to (3.4 to "3"),
            PhoneSensor.ELEVATION_TODAY to (41.5 to "42"),
            PhoneSensor.TOTAL_CALORIES_TODAY to (2210.7 to "2211"),
            PhoneSensor.ACTIVE_CALORIES_TODAY to (0.0 to "0"),
            PhoneSensor.HYDRATION_TODAY to (1.75001 to "1.8"),
        )
        val link = Link(answer = { kind -> HealthAnswer.Value(totals.entries.single { it.key.health == kind }.value.first) })
        val source = source(link)
        source.prepare(totals.keys)
        for ((sensor, value) in totals) assertEquals(sensor.name, value.second, sent(sensor, source))
        assertEquals(totals.size, link.asked.size)
        assertNull(totalReading(HealthKind.FLOORS, Double.NaN))
        // a height which was only lost is no value to send
        source(Link(answer = { HealthAnswer.Value(-4.0) })).let {
            it.prepare(listOf(PhoneSensor.ELEVATION_TODAY))
            assertNull(sent(PhoneSensor.ELEVATION_TODAY, it))
        }
    }

    @Test
    fun oneReadGivesAllOfTheNightInLocalTime() {
        val link = Link()
        val sensors = PhoneSensor.values().filter { it.health?.group == HealthGroup.SLEEP }
        val start = Instant.parse("2026-03-28T22:00:00Z")
        link.sessions = HealthAnswer.Value(listOf(SleepSession(start, start.plusSeconds(8 * 3600))))
        val source = source(link)
        source.prepare(sensors.take(1))
        source.prepare(sensors)
        assertEquals(1, link.sleepAsked.size)
        assertEquals(7, sensors.size)
        // the clock was put forward that night; without stages only the duration and the times are known
        assertEquals(
            listOf("480", null, null, null, null, "2026-03-28 23:00", "2026-03-29 08:00"),
            sensors.map { sent(it, source) },
        )
        assertEquals(HealthProblem.NO_DATA, problems.last()[HealthKind.DEEP_SLEEP])
    }

    @Test
    fun aNightWhichMayStillGrowIsNotToldAsNothingRecorded() {
        val link = Link()
        val sensors = PhoneSensor.values().filter { it.health?.group == HealthGroup.SLEEP }
        val start = Instant.parse("2026-03-29T01:00:00Z")
        link.sessions = HealthAnswer.Value(listOf(SleepSession(start, Instant.parse("2026-03-29T09:50:00Z"))))
        val source = source(link)
        source.prepare(sensors)
        assertEquals(sensors.map { null }, sensors.map { sent(it, source) })
        assertEquals(sensors.map { HealthProblem.SETTLING }, sensors.map { problems.last()[it.health] })
        val later = source(link, at = "2026-03-29T10:20:00Z")
        later.prepare(sensors)
        assertEquals("530", sent(PhoneSensor.LAST_SLEEP_DURATION, later))
        assertNull(problems.last()[HealthKind.SLEEP_DURATION])
    }

    @Test
    fun theNewestReadingHasItsUnitAndPrecision() {
        val readings = mapOf(
            PhoneSensor.LAST_WEIGHT to (80.04 to "80.0"),
            PhoneSensor.LAST_LEAN_MASS to (61.25001 to "61.3"),
            PhoneSensor.LAST_BONE_MASS to (3.2 to "3.2"),
            PhoneSensor.LAST_BODY_WATER to (44.0 to "44.0"),
            PhoneSensor.LAST_HEIGHT to (182.4 to "182.4"),
            PhoneSensor.LAST_BASAL_METABOLIC_RATE to (1704.6 to "1705"),
            PhoneSensor.LAST_VO2_MAX to (41.56 to "41.6"),
            PhoneSensor.LAST_BODY_FAT to (18.25001 to "18.3"),
            PhoneSensor.LAST_HEART_RATE to (62.0 to "62"),
            PhoneSensor.LAST_RESTING_HEART_RATE to (54.0 to "54"),
            PhoneSensor.LAST_HEART_RATE_VARIABILITY to (43.6 to "44"),
            PhoneSensor.LAST_BREATHING_RATE to (14.5 to "14.5"),
            PhoneSensor.LAST_OXYGEN_SATURATION to (97.0 to "97.0"),
            PhoneSensor.LAST_BODY_TEMPERATURE to (36.64 to "36.6"),
        )
        val link = Link()
        val moment = Instant.parse("2026-03-29T08:00:00Z")
        link.records = { kind ->
            val value = readings.entries.single { it.key.health == kind }.value.first
            HealthAnswer.Value(listOf(HealthRecord(moment.minusSeconds(60), 1.0), HealthRecord(moment, value)))
        }
        val source = source(link)
        source.prepare(readings.keys)
        for ((sensor, value) in readings) assertEquals(sensor.name, value.second, sent(sensor, source))
        assertEquals(PhoneSensor.values().count { it.health?.group == HealthGroup.BODY }, link.recordsAsked.size)
        // thirty days back, and a little ahead for a writer's clock
        assertEquals(
            Instant.parse("2026-02-27T10:00:00Z") to Instant.parse("2026-03-29T10:05:00Z"),
            link.recordsAsked.first().second,
        )
    }

    @Test
    fun bothPressuresAreOfTheSameMeasurement() {
        val link = Link()
        val moment = Instant.parse("2026-03-29T08:00:00Z")
        link.records = { kind ->
            // a new measurement between two reads would give numbers which do not belong together
            val later = link.recordsAsked.count { it.first == kind } - 1
            HealthAnswer.Value(
                if (kind == HealthKind.BLOOD_GLUCOSE) listOf(HealthRecord(moment, 5.46))
                else listOf(HealthRecord(moment.plusSeconds(later.toLong()), 121.6 + later, 79.4 + later)),
            )
        }
        val sensors = PhoneSensor.values().filter { it.health?.group == HealthGroup.MEDICAL }
        val source = source(link)
        sensors.forEach { source.prepare(listOf(it)) }
        assertEquals(listOf("122", "79", "5.5"), sensors.map { sent(it, source) })
        assertEquals(
            listOf(HealthKind.SYSTOLIC_PRESSURE, HealthKind.BLOOD_GLUCOSE), link.recordsAsked.map { it.first },
        )
        // the diastolic one alone, and no record at all
        link.records = { HealthAnswer.Value(emptyList()) }
        val none = source(link)
        none.prepare(listOf(PhoneSensor.LAST_DIASTOLIC_PRESSURE))
        assertNull(sent(PhoneSensor.LAST_DIASTOLIC_PRESSURE, none))
        assertEquals(HealthProblem.NO_DATA, problems.last()[HealthKind.DIASTOLIC_PRESSURE])
    }

    @Test
    fun anOldReadingIsNoneAndAChangeOfATenthIsSent() {
        val link = Link()
        link.records = { HealthAnswer.Value(listOf(HealthRecord(Instant.parse("2026-01-01T00:00:00Z"), 80.0))) }
        val source = source(link)
        source.prepare(listOf(PhoneSensor.LAST_WEIGHT))
        assertNull(sent(PhoneSensor.LAST_WEIGHT, source))
        assertEquals(HealthProblem.NO_DATA, problems.last()[HealthKind.WEIGHT])
        fun due(new: String) = SendPlan.due(PhoneSensor.LAST_WEIGHT, Sent(0, "80.0", 0), SensorValue(0, new), Long.MAX_VALUE)
        assertEquals(SendPlan.Due.CHANGED, due("80.1"))
        // never repeated, however long ago
        assertNull(due("80.0"))
    }

    @Test
    fun allReadsShareOneTimeLimit() {
        var time = 0L
        val link = Link(answer = { time += 12_000; HealthAnswer.Value(1.0) })
        val sensors = PhoneSensor.values().filter { it.health != null }.take(5)
        val source = source(link, elapsed = { time })
        source.prepare(sensors.take(2))
        // the time between two rounds of a run does not count
        time += 3_600_000
        source.prepare(sensors)
        assertEquals(listOf(10_000L, 10_000L, 6_000L), link.limits)
        assertEquals(
            List(2) { HealthProblem.FAILED }, sensors.drop(3).map { problems.last()[it.health] },
        )
        assertNull(sent(sensors[4], source))
    }

    @Test
    fun aSlowPhoneGivesEveryKindItsTurn() {
        val sensors = PhoneSensor.values().filter { it.health?.group == HealthGroup.ACTIVITY }
        var first: HealthKind? = null
        val read = HashSet<HealthKind>()
        repeat(3) {
            var time = 0L
            val link = Link()
            link.answer = { time += 10_000; HealthAnswer.Value(1.0) }
            val source = LinkHealth(link, elapsed = { time }, first = { first }, cut = { first = it })
            source.prepare(sensors)
            assertEquals(3, link.asked.size)
            read += link.asked.map { it.first }
        }
        // three in each run, each run begun where the last one stopped: all seven had their turn
        assertEquals(sensors.map { it.health }.toSet(), read)
    }

    @Test
    fun theNightWhichFailedInTimeIsNotCutShort() {
        var time = 0L
        var first: HealthKind? = null
        val link = Link(answer = { time += 10_000; HealthAnswer.Value(1.0) })
        link.sessions = HealthAnswer.Failed
        val night = object : HealthLink by link {
            override fun sleep(from: Instant, to: Instant, timeoutMs: Long): HealthAnswer<List<SleepSession>> {
                time += 10_000
                return HealthAnswer.Failed
            }
        }
        val sensors = listOf(
            PhoneSensor.STEPS_TODAY, PhoneSensor.DISTANCE_TODAY, PhoneSensor.LAST_SLEEP_DURATION,
            PhoneSensor.LAST_DEEP_SLEEP, PhoneSensor.LAST_WEIGHT,
        )
        LinkHealth(night, elapsed = { time }, first = { first }, cut = { first = it }).prepare(sensors)
        assertEquals(HealthKind.WEIGHT, first)
    }

    @Test
    fun nothingIsReadForOtherSensors() {
        val link = Link()
        val source = source(link)
        source.prepare(listOf(PhoneSensor.STEPS))
        assertNull(source.reading(HealthKind.STEPS))
        assertEquals(0, link.asked.size)
    }

    @Test
    fun noRecordIsNoValueButAnAnswerOfNoneIs() {
        assertNull(read(Link(answer = { HealthAnswer.NoData })))
        assertEquals("0", read(Link(answer = { HealthAnswer.Value(0.0) })))
        assertEquals(listOf(HealthProblem.NO_DATA, null), problems.map { it[HealthKind.STEPS] })
    }

    @Test
    fun failuresBecomeAState() {
        assertNull(read(Link(answer = { throw SecurityException("secret") })))
        assertNull(read(Link(answer = { throw IllegalStateException("secret") })))
        assertNull(read(Link(answer = { throw NoClassDefFoundError("secret") })))
        assertNull(read(Link(answer = { HealthAnswer.Refused })))
        assertEquals(
            listOf(HealthProblem.REFUSED, HealthProblem.FAILED, HealthProblem.FAILED, HealthProblem.REFUSED),
            problems.map { it[HealthKind.STEPS] },
        )
    }

    @Test
    fun access() {
        assertEquals(HealthAccess(HealthAvailability.UNSUPPORTED), HealthAccess.of(null))
        assertEquals(
            HealthAccess(HealthAvailability.INSTALL), HealthAccess.of(Link(HealthAvailability.INSTALL)),
        )
        assertEquals(emptySet<String>(), HealthAccess.of(Link()).missing(HealthKind.STEPS))
        // only the permission of the sensor being turned on is asked
        assertEquals(setOf(HealthKind.HYDRATION.permission), HealthAccess.of(Link()).missing(HealthKind.HYDRATION))
        assertEquals(false, HealthAccess.of(Link()).facts(HealthKind.HYDRATION).permission)
        assertEquals(true, HealthAccess.of(Link()).facts(HealthKind.STEPS).permission)
        // withdrawn, or not to be asked
        for (granted in listOf(emptySet<String>(), null)) {
            val access = HealthAccess.of(Link(granted = granted))
            assertEquals(false, access.facts(HealthKind.STEPS).permission)
            assertEquals(false, access.facts(HealthKind.STEPS).background)
        }
        val onlyRead = Link(granted = setOf(HealthKind.STEPS.permission))
        assertEquals(setOf(HealthPermissions.BACKGROUND), HealthAccess.of(onlyRead).missing(HealthKind.STEPS))
        // a phone without that permission reads while the app is open
        onlyRead.background = false
        assertEquals(emptySet<String>(), HealthAccess.of(onlyRead).missing(HealthKind.STEPS))
        assertEquals(true, HealthAccess.of(onlyRead).openOnly)
    }

    @Test
    fun theAppThenTheWarningThenThePermission() {
        val needs = SensorNeeds(health = HealthKind.STEPS)
        fun step(access: HealthAccess?, consented: Boolean) =
            askStep(needs, false, access?.let { HealthAsk(it, consented) }) { true }
        val install = HealthAccess(HealthAvailability.INSTALL)
        val none = HealthAccess(HealthAvailability.AVAILABLE)
        val all = HealthAccess(HealthAvailability.AVAILABLE, setOf(HealthKind.STEPS.permission), background = true)
        assertEquals(AskStep.HEALTH_PERMISSION, step(null, true))
        assertEquals(AskStep.HEALTH_APP, step(install, false))
        assertEquals(AskStep.HEALTH_WARNING, step(none, false))
        assertEquals(AskStep.HEALTH_WARNING, step(all, false))
        assertEquals(AskStep.HEALTH_PERMISSION, step(none, true))
        assertEquals(AskStep.NONE, step(all, true))
    }

    @Test
    fun aNewDayIsAChange() {
        fun due(old: String, new: String, sensor: PhoneSensor = PhoneSensor.STEPS_TODAY) =
            SendPlan.due(sensor, Sent(0, old, 0), SensorValue(0, new), 1)
        assertEquals(SendPlan.Due.CHANGED, due("8000", "12"))
        assertEquals(SendPlan.Due.CHANGED, due("20", "0"))
        assertNull(due("8000", "8010"))
        // any lower total, however small the step
        for (sensor in PhoneSensor.values().filter { it.health?.lastReading == false }) {
            assertEquals(sensor.name, SendPlan.Due.CHANGED, due("0.1", "0.0", sensor))
        }
    }

    @Test
    fun totalsOfTodayMayRepeatButLastReadingsNever() {
        assertEquals(false, PhoneSensor.STEPS_TODAY.neverRepeated)
        assertEquals(false, HealthKind.STEPS.lastReading)
        assertEquals(true, HealthKind.WEIGHT.lastReading)
        assertEquals(true, HealthKind.SLEEP_DURATION.lastReading)
    }
}
