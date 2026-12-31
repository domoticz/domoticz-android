package nl.hnogames.domoticz.sensors

import java.math.BigDecimal
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeParseException

/** What a device last took, and when. */
class Sent(
    val nvalue: Int, val svalue: String, val at: Long,
    /** Where a sent address was looked up, or which moment a sent time told. */
    val addressAt: String? = null,
)

object SendPlan {
    /** A number which did not move is still sent this often, so that the device shows that the phone lives. */
    const val HEARTBEAT_MS = 45 * 60 * 1000L

    /** Why a value is sent: it differs from what the device has, or only to show that the phone lives. */
    enum class Due { CHANGED, HEARTBEAT }

    /** What an unsure value stands for: what was sent before, if anything was. */
    fun settled(next: SensorValue, last: Sent?): SensorValue =
        if (next.unsure && last != null) SensorValue(last.nvalue, last.svalue) else next

    fun isDue(sensor: PhoneSensor, last: Sent?, next: SensorValue, now: Long): Boolean =
        due(sensor, last, next, now) != null

    /**
     * A switch or a text is only sent on a change: an update with the same value may run the user's scripts again.
     * Null when nothing has to be sent.
     */
    fun due(sensor: PhoneSensor, last: Sent?, next: SensorValue, now: Long, factor: Int = 1): Due? {
        if (last == null) return Due.CHANGED
        if (sensor == PhoneSensor.LAST_RESTART && sameRestart(last.svalue, next.svalue)) return null
        if (sensor == PhoneSensor.COORDINATES && !LocationRule.moved(last.svalue, next.svalue, next.accuracy)) return null
        // the same moment in another zone of the phone
        if ((sensor == PhoneSensor.LAST_FELL_ASLEEP || sensor == PhoneSensor.LAST_WOKE_UP) &&
            next.addressAt != null && next.addressAt == last.addressAt
        ) return null
        val threshold = sensor.threshold
            ?: return Due.CHANGED.takeIf { last.nvalue != next.nvalue || last.svalue != next.svalue }
        val old = SensorValue.numberOf(last.svalue) ?: return Due.CHANGED
        val new = next.number ?: return Due.CHANGED
        if (moved(old, new, threshold * factor, sensor.relative * factor)) return Due.CHANGED
        // charging ended: what was left is not true any more, however little it was
        if (sensor == PhoneSensor.CHARGE_TIME_LEFT && new.signum() == 0 && old.signum() != 0) return Due.CHANGED
        // -1 is no number of minutes: one must not stay where the other is true
        if (sensor == PhoneSensor.CHARGE_TIME_LEFT && (new.signum() < 0) != (old.signum() < 0)) return Due.CHANGED
        // a lower count means the phone was restarted, or a new day began
        if ((sensor == PhoneSensor.STEPS || sensor.health?.lastReading == false) && new < old) return Due.CHANGED
        // the car's last value may be hours old, and a watch is only asked, never assumed
        if (sensor.neverRepeated) return null
        // a clock which was set back says nothing about how long ago it was
        return Due.HEARTBEAT.takeIf { now < last.at || now - last.at >= HEARTBEAT_MS }
    }

    /**
     * For a number with a [partner][PhoneSensor.partner] which is not [due] by itself: also due when its device holds
     * another measurement than [value] and either the two devices differ, which is a half which did not get through,
     * or the partner is due.
     */
    fun dueWithPartner(sent: Sent?, value: SensorValue, partnerSent: Sent?, partnerDue: () -> Due?): Due? {
        if (sent == null || sent.addressAt == value.addressAt) return null
        if (partnerSent != null && partnerSent.addressAt != sent.addressAt) return Due.CHANGED
        return partnerDue()
    }

    /** A forced run also sends a number which did not move, but never one of the car or the watch. */
    fun forced(sensor: PhoneSensor, force: Boolean): Due? =
        Due.HEARTBEAT.takeIf { force && sensor.threshold != null && !sensor.neverRepeated }

    /** The time of the last restart is worked out from two clocks, so it moves a little by itself. */
    private fun sameRestart(old: String, new: String): Boolean = try {
        val apart = Duration.between(
            LocalDateTime.parse(old, SensorEncoder.TIME), LocalDateTime.parse(new, SensorEncoder.TIME),
        )
        apart.abs() <= Duration.ofMinutes(2)
    } catch (e: DateTimeParseException) {
        false
    }

    /** Decimal, as 48.3 - 48.2 is less than 0.1 in binary. */
    fun moved(old: BigDecimal, new: BigDecimal, threshold: Double, relative: Double): Boolean =
        (new - old).abs() >= BigDecimal.valueOf(threshold).max(old.abs() * BigDecimal.valueOf(relative))
}
