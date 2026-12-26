package nl.hnogames.domoticz.ui.sensors

import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorValue

/** What the phone said for a sensor; [value] is null when it could not tell. */
class Seen(val value: SensorValue?)

/** The readings of the page, so that the phone is not asked again with every change on it. */
class ReadingCache(private val clock: () -> Long) {
    private val seen = HashMap<PhoneSensor, Pair<Seen, Long>>()

    /** Null when not asked yet; an old answer stays until the new one is there. */
    fun get(sensor: PhoneSensor): Seen? = seen[sensor]?.first

    fun stale(sensors: Collection<PhoneSensor>): List<PhoneSensor> =
        sensors.filter { sensor -> seen[sensor].let { it == null || clock() - it.second >= KEEP_MS } }

    fun put(sensor: PhoneSensor, value: SensorValue?) {
        seen[sensor] = Seen(value) to clock()
    }

    companion object {
        const val KEEP_MS = 60_000L
    }
}
