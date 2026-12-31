package nl.hnogames.domoticz.ui.sensors

import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorValue
import nl.hnogames.domoticz.sensors.health

/** What the phone said for a sensor; [value] is null when it could not tell. */
class Seen(val value: SensorValue?)

/** The readings of the page, so that the phone is not asked again with every change on it. */
class ReadingCache(private val clock: () -> Long) {
    private val seen = HashMap<PhoneSensor, Pair<Seen, Long>>()
    private val expired = HashSet<PhoneSensor>()
    private var round = 0

    private var health: Set<PhoneSensor> = emptySet()

    /**
     * The health sensors which may be read: those which are on with their group's consent. Any other one is never
     * asked for and has no value.
     */
    fun openHealth(sensors: Set<PhoneSensor>) {
        health = sensors
        seen.keys.removeAll { closed(it) }
    }

    private fun closed(sensor: PhoneSensor) = sensor.health != null && sensor !in health

    /** Null when not asked yet; an old answer stays until the new one is there. */
    fun get(sensor: PhoneSensor): Seen? = if (closed(sensor)) Seen(null) else seen[sensor]?.first

    fun stale(sensors: Collection<PhoneSensor>): List<PhoneSensor> =
        sensors.filterNot { closed(it) }.filter { sensor ->
            seen[sensor].let { it == null || sensor in expired || clock() - it.second >= KEEP_MS }
        }

    /** Every answer is old from now on; it stays shown until the new one is there. */
    fun expire() {
        round++
        expired += seen.keys
    }

    /** To be noted when a read starts, and given to [put] with its answer. */
    fun round(): Int = round

    /** How long to collect wishes before reading: not at all for one whose row has no answer yet. */
    fun delay(sensors: Collection<PhoneSensor>): Long = if (sensors.any { it !in seen }) 0L else COMBINE_MS

    /** An answer of a read which started before the last [expire] is dropped. */
    fun put(sensor: PhoneSensor, value: SensorValue?, asked: Int = round) {
        if (asked != round) return
        seen[sensor] = Seen(value) to clock()
        expired -= sensor
    }

    companion object {
        const val KEEP_MS = 60_000L
        const val COMBINE_MS = 300L
    }
}
