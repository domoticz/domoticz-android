package nl.hnogames.domoticz.sensors

import java.math.BigDecimal

/** What a device last took, and when. */
class Sent(val nvalue: Int, val svalue: String, val at: Long)

object SendPlan {
    /** A number which did not move is still sent this often, so that the device shows that the phone lives. */
    const val HEARTBEAT_MS = 45 * 60 * 1000L

    /**
     * A switch or a text is only sent on a change: an update with the same value may run the user's scripts again.
     */
    fun isDue(sensor: PhoneSensor, last: Sent?, next: SensorValue, now: Long): Boolean {
        if (last == null) return true
        val threshold = sensor.threshold ?: return last.nvalue != next.nvalue || last.svalue != next.svalue
        // a clock which was set back says nothing about how long ago it was
        if (now < last.at || now - last.at >= HEARTBEAT_MS) return true
        val old = last.svalue.toBigDecimalOrNull() ?: return true
        val new = next.svalue.toBigDecimalOrNull() ?: return true
        // decimal, as 48.3 - 48.2 is less than 0.1 in binary
        return (new - old).abs() >= BigDecimal.valueOf(threshold)
    }
}
