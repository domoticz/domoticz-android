package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.billing.EntitlementRules

/** What premium means for a sensor. A stored choice is never rewritten. */
object SensorPolicy {
    fun mayChange(sensor: PhoneSensor, premium: Boolean, turningOn: Boolean): Boolean =
        EntitlementRules.mayChange(premium || !sensor.premium, turningOn)

    /** Whether a chosen sensor is sent now. [paused] is only true when the store said there is no premium. */
    fun sends(sensor: PhoneSensor, chosen: Boolean, paused: Boolean): Boolean =
        EntitlementRules.effective(chosen, paused && sensor.premium)
}
