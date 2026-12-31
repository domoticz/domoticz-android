package nl.hnogames.domoticz.sensors.source

import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import nl.hnogames.domoticz.sensors.HealthKind
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SendPlan
import nl.hnogames.domoticz.sensors.Sent
import nl.hnogames.domoticz.sensors.SensorNeeds
import nl.hnogames.domoticz.sensors.SensorValue
import nl.hnogames.domoticz.ui.sensors.AskStep
import nl.hnogames.domoticz.ui.sensors.HealthAsk
import nl.hnogames.domoticz.ui.sensors.askStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class HealthSourceTest {
    private class Link(
        var availability: HealthAvailability = HealthAvailability.AVAILABLE,
        var granted: Set<String>? = setOf(HealthPermissions.READ_STEPS, HealthPermissions.BACKGROUND),
        var background: Boolean = true,
        var answer: () -> HealthCount = { HealthCount.Value(1200) },
    ) : HealthLink {
        val asked = ArrayList<Pair<Instant, Instant>>()
        override fun availability() = availability
        override fun backgroundAvailable() = background
        override fun granted() = granted
        override fun steps(from: Instant, to: Instant): HealthCount {
            asked += from to to
            return answer()
        }

        override fun permissionContract(): ActivityResultContract<Set<String>, Set<String>> = error("not used")
        override fun settings(): Intent = error("not used")
    }

    private val problems = ArrayList<HealthProblem?>()

    private fun read(link: Link, at: String = "2026-03-29T10:00:00Z"): Long? {
        val source = LinkHealth(link, { ZoneId.of("Europe/Amsterdam") }, { Instant.parse(at) }, { problems += it })
        source.prepare(listOf(PhoneSensor.STEPS_TODAY))
        source.prepare(listOf(PhoneSensor.STEPS_TODAY))
        return source.count(HealthKind.STEPS)
    }

    @Test
    fun readsOnceFromLocalMidnight() {
        val link = Link()
        assertEquals(1200L, read(link))
        // the day on which the clock is put forward starts an hour before UTC midnight
        assertEquals(listOf(Instant.parse("2026-03-28T23:00:00Z") to Instant.parse("2026-03-29T10:00:00Z")), link.asked)
        assertEquals(listOf<HealthProblem?>(null), problems)
    }

    @Test
    fun nothingIsReadForOtherSensors() {
        val link = Link()
        val source = LinkHealth(link)
        source.prepare(listOf(PhoneSensor.STEPS))
        assertNull(source.count(HealthKind.STEPS))
        assertEquals(0, link.asked.size)
    }

    @Test
    fun noRecordIsNoValueButAnAnswerOfNoneIs() {
        assertNull(read(Link(answer = { HealthCount.NoData })))
        assertEquals(0L, read(Link(answer = { HealthCount.Value(0) })))
        assertEquals(listOf(HealthProblem.NO_DATA, null), problems)
    }

    @Test
    fun failuresBecomeAState() {
        assertNull(read(Link(answer = { throw SecurityException("secret") })))
        assertNull(read(Link(answer = { throw IllegalStateException("secret") })))
        assertNull(read(Link(answer = { throw NoClassDefFoundError("secret") })))
        assertNull(read(Link(answer = { HealthCount.Refused })))
        assertEquals(
            listOf(HealthProblem.REFUSED, HealthProblem.FAILED, HealthProblem.FAILED, HealthProblem.REFUSED), problems,
        )
    }

    @Test
    fun access() {
        assertEquals(HealthAccess(HealthAvailability.UNSUPPORTED), HealthAccess.of(null))
        assertEquals(
            HealthAccess(HealthAvailability.INSTALL), HealthAccess.of(Link(HealthAvailability.INSTALL)),
        )
        assertEquals(emptySet<String>(), HealthAccess.of(Link()).missing)
        // withdrawn, or not to be asked
        for (granted in listOf(emptySet<String>(), null)) {
            val access = HealthAccess.of(Link(granted = granted))
            assertEquals(false, access.facts().permission)
            assertEquals(false, access.facts().background)
        }
        val onlyRead = Link(granted = setOf(HealthPermissions.READ_STEPS))
        assertEquals(setOf(HealthPermissions.BACKGROUND), HealthAccess.of(onlyRead).missing)
        // a phone without that permission reads while the app is open
        onlyRead.background = false
        assertEquals(emptySet<String>(), HealthAccess.of(onlyRead).missing)
        assertEquals(true, HealthAccess.of(onlyRead).openOnly)
    }

    @Test
    fun theAppThenTheWarningThenThePermission() {
        val needs = SensorNeeds(health = HealthKind.STEPS)
        fun step(access: HealthAccess?, consented: Boolean) =
            askStep(needs, false, access?.let { HealthAsk(it, consented) }) { true }
        val install = HealthAccess(HealthAvailability.INSTALL)
        val none = HealthAccess(HealthAvailability.AVAILABLE)
        val all = HealthAccess(HealthAvailability.AVAILABLE, read = true, background = true)
        assertEquals(AskStep.HEALTH_PERMISSION, step(null, true))
        assertEquals(AskStep.HEALTH_APP, step(install, false))
        assertEquals(AskStep.HEALTH_WARNING, step(none, false))
        assertEquals(AskStep.HEALTH_WARNING, step(all, false))
        assertEquals(AskStep.HEALTH_PERMISSION, step(none, true))
        assertEquals(AskStep.NONE, step(all, true))
    }

    @Test
    fun aNewDayIsAChange() {
        fun due(old: Long, new: Long) =
            SendPlan.due(PhoneSensor.STEPS_TODAY, Sent(0, "$old", 0), SensorValue(0, "$new"), 1)
        assertEquals(SendPlan.Due.CHANGED, due(8000, 12))
        assertEquals(SendPlan.Due.CHANGED, due(20, 0))
        assertNull(due(8000, 8010))
    }

    @Test
    fun totalsOfTodayMayRepeatButLastReadingsNever() {
        assertEquals(false, PhoneSensor.STEPS_TODAY.neverRepeated)
        assertEquals(false, HealthKind.STEPS.lastReading)
        assertEquals(true, HealthKind.WEIGHT.lastReading)
        assertEquals(true, HealthKind.SLEEP_DURATION.lastReading)
    }
}
