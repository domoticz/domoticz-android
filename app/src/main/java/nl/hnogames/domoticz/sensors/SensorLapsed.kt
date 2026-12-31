package nl.hnogames.domoticz.sensors

/**
 * What a change of premium does to the sensors: one notification for an ended period, and a run when it is over.
 * [told] is whether that notification was shown, [keep] notes it.
 */
class SensorLapsed(
    private val told: () -> Boolean, private val keep: (Boolean) -> Unit,
    /** Takes the notification of its own away. */
    private val withdraw: () -> Unit,
) {
    /**
     * [merged] shows the routines notice, when there is one to show now, with the sentence about the sensors when it
     * is asked to; true when that was shown with it. It is always called. [alone] shows a notification of its own,
     * false when it could not.
     */
    fun tell(
        premium: Boolean, paused: Boolean, state: SensorState?,
        merged: (add: Boolean) -> Boolean, alone: () -> Boolean,
    ) {
        // the next end is told again
        if (premium && told()) {
            withdraw()
            keep(false)
        }
        val due = !premium && paused && !told() && hasPremiumSensors(state)
        val carried = merged(due)
        if (due && (carried || alone())) keep(true)
    }

    companion object {
        /** Whether something is sent which premium decides about. */
        private fun hasPremiumSensors(state: SensorState?): Boolean =
            state != null && state.on && PhoneSensor.values().any { it.premium && state.chosen(it) }

        /** A pause which was applied is over: the sensors which rested are sent again without waiting. */
        fun resumed(applied: Boolean, paused: Boolean, state: SensorState?): Boolean =
            applied && !paused && hasPremiumSensors(state)
    }
}
