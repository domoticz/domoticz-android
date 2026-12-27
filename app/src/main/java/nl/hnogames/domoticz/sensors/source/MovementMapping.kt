package nl.hnogames.domoticz.sensors.source

import nl.hnogames.domoticz.sensors.PhoneEvent
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorReading
import nl.hnogames.domoticz.sensors.SensorText

/** What was last told about movement and sleep. */
interface EventSource {
    fun event(sensor: PhoneSensor): Long? = null
}

/** A step from one activity to another, as Play services tells it. [nanos] is by the clock since the restart. */
class Transition(val activity: Int, val entered: Boolean, val nanos: Long)

/** A night, or a part of one. */
class SleepSegment(val successful: Boolean, val millis: Long, val end: Long)

/** How sure Play services was at [at] that the user sleeps, out of 100. */
class SleepGuess(val confidence: Int, val at: Long)

/** The values are those of DetectedActivity. */
object MovementMapping {
    const val IN_VEHICLE = 0
    const val ON_BICYCLE = 1
    const val ON_FOOT = 2
    const val STILL = 3
    const val WALKING = 7
    const val RUNNING = 8

    fun activity(value: Long): SensorReading? = when (value.toInt()) {
        STILL -> SensorText.STILL
        WALKING -> SensorText.WALKING
        RUNNING -> SensorText.RUNNING
        ON_FOOT -> SensorText.ON_FOOT
        ON_BICYCLE -> SensorText.CYCLING
        IN_VEHICLE -> SensorText.IN_VEHICLE
        else -> null
    }?.let { SensorReading.Text(it) }

    /** The newest activity which was entered; [now] and [upNanos] are the two clocks at this moment. */
    fun activityEvent(transitions: List<Transition>, now: Long, upNanos: Long): Map<PhoneSensor, PhoneEvent> {
        val newest = transitions.filter { it.entered && activity(it.activity.toLong()) != null }
            .maxByOrNull { it.nanos } ?: return emptyMap()
        val at = now - (upNanos - newest.nanos).coerceAtLeast(0) / 1_000_000
        return mapOf(PhoneSensor.ACTIVITY to PhoneEvent(newest.activity.toLong(), at))
    }

    fun sleepEvents(guesses: List<SleepGuess>, segments: List<SleepSegment>): Map<PhoneSensor, PhoneEvent> {
        val events = LinkedHashMap<PhoneSensor, PhoneEvent>()
        guesses.filter { it.confidence in 0..100 }.maxByOrNull { it.at }?.let {
            events[PhoneSensor.SLEEP_CONFIDENCE] = PhoneEvent(it.confidence.toLong(), it.at)
        }
        // one with data missing, or without any sleep found, has no duration to tell
        segments.filter { it.successful && it.millis >= 0 }.maxByOrNull { it.end }?.let {
            events[PhoneSensor.SLEEP_DURATION] = PhoneEvent(it.millis / 60_000, it.end)
        }
        return events
    }
}
