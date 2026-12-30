package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.billing.EntitlementRules
import kotlin.math.abs

/** What premium means for a sensor. A stored choice is never rewritten. */
object SensorPolicy {
    fun mayChange(sensor: PhoneSensor, premium: Boolean, turningOn: Boolean): Boolean =
        EntitlementRules.mayChange(premium || !sensor.premium, turningOn)

    /** Whether a chosen sensor is sent now. [paused] is only true when the store said there is no premium. */
    fun sends(sensor: PhoneSensor, chosen: Boolean, paused: Boolean): Boolean =
        EntitlementRules.effective(chosen, paused && sensor.premium)

    /**
     * Whether runs are missing: the last good one is three intervals old, and at least an hour. Only when something
     * is being sent at all. Within one start of the phone the clock does not count, as it can be set.
     */
    fun overdue(state: SensorState, paused: Boolean, now: Moment): Boolean = silence(state, paused, now) != null

    /** How long it has been silent, in milliseconds, when runs are missing as [overdue] says; else null. */
    fun silence(state: SensorState, paused: Boolean, now: Moment): Long? {
        val heard = state.heard
        if (!state.on || heard.wall <= 0) return null
        val age = if (heard.boot > 0 && heard.boot == now.boot && now.up >= heard.up) {
            now.up - heard.up
        } else {
            // a clock which was set far back must not hide that nothing runs
            abs(now.wall - heard.wall)
        }
        return age.takeIf {
            it > maxOf(3L * state.intervalMinutes, LATE_MINUTES) * 60_000 &&
                PhoneSensor.values().any { sensor -> sends(sensor, state.chosen(sensor), paused) }
        }
    }

    private const val LATE_MINUTES = 60L
}
