package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.run.RunScheduler
import nl.hnogames.domoticz.ui.sun.SunTimes
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

/** The server's sunrise and sunset answer, as sent. */
data class SunAnswer(val sunrise: String?, val sunset: String?, val serverTime: String?)

/** The devices asked for, as sent; a device the server does not have is not among them. */
class SensorAnswer(val devices: List<JSONObject>, val units: SensorValues.Units)

/** Asks the routine's server. Each [done] is called once, with null when there is no answer. */
interface FactsSource {
    fun sun(done: (SunAnswer?) -> Unit)
    fun devices(idx: List<Int>, done: (SensorAnswer?) -> Unit)
}

/** Reads what the checks of one run need, and makes [CheckFacts] of the answers. Without Android. */
object RoutineFactsRead {
    private val SERVER_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT)

    /** The sun answer is asked for sensors too: it has the server's time, which their age is measured in. */
    fun read(needed: FactsNeeded, source: FactsSource, now: () -> Long, done: (CheckFacts) -> Unit) {
        var sun: SunAnswer? = null
        var sunAt = 0L
        var sensors: SensorAnswer? = null
        var waiting = if (needed.sensors.isEmpty()) 1 else 2
        fun arrived() {
            if (--waiting == 0) done(facts(needed, sun, sensors, Instant.ofEpochMilli(sunAt)))
        }
        source.sun {
            sun = it
            sunAt = now()
            arrived()
        }
        if (needed.sensors.isNotEmpty()) source.devices(needed.sensorIdx) {
            sensors = it
            arrived()
        }
    }

    fun facts(needed: FactsNeeded, sun: SunAnswer?, sensors: SensorAnswer?, readAt: Instant): CheckFacts {
        val serverTime = time(sun?.serverTime) ?: return CheckFacts()
        val reading = if (!needed.sun || sun == null) null else SunReading(
            SunTimes(sunrise = SunTimes.parseEvent(sun.sunrise), sunset = SunTimes.parseEvent(sun.sunset)),
            serverTime, readAt,
        )
        val devices = sensors?.devices.orEmpty().associateBy { it.optInt("idx", -1) }
        val values = needed.sensors.mapNotNull { key ->
            val row = devices[key.idx] ?: return@mapNotNull null
            val value = if (row.optBoolean("HaveTimeout")) null else SensorValues.value(row, key.field, sensors!!.units)
            // both times are the server's wall clock, so their difference is the age wherever the phone is
            val at = time(row.optString("LastUpdate"))?.let { readAt.minus(Duration.between(it, serverTime)) }
            key to SensorReading(value?.value, at, row.opt("Name") as? String, value?.unit)
        }.toMap()
        return CheckFacts(reading, values)
    }

    private fun time(text: String?): LocalDateTime? =
        text?.let { runCatching { LocalDateTime.parse(it, SERVER_TIME) }.getOrNull() }
}

/** How long the checks wait for the server. With the actions of a run it stays inside the time the worker waits. */
const val FACTS_TIMEOUT_MS = 10_000L

/**
 * Calls [done] once: with what [read] answers, or with no facts when it fails or does not answer in time. Nothing is read
 * when nothing is needed.
 */
fun factsWithin(
    scheduler: RunScheduler, needed: FactsNeeded, read: (FactsNeeded, (CheckFacts) -> Unit) -> Unit,
    done: (CheckFacts) -> Unit,
) {
    if (!needed.sun && needed.sensors.isEmpty()) return done(CheckFacts())
    var answered = false
    var cancel: () -> Unit = {}
    fun answer(facts: CheckFacts) {
        if (answered) return
        answered = true
        cancel()
        done(facts)
    }
    cancel = scheduler.schedule(FACTS_TIMEOUT_MS) { answer(CheckFacts()) }
    try {
        read(needed) { answer(it) }
    } catch (e: Exception) {
        if (answered) throw e
        answer(CheckFacts())
    }
}
