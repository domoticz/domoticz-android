package nl.hnogames.domoticz.sensors

/**
 * The pause after a refused sign-in or a 403, where each try can start a login or lock an account. No other failure
 * pauses. "Send now", "Try again" and changed server settings end it.
 */
object SensorBackoff {
    private const val HOUR = 60 * 60 * 1000L

    fun waitMs(failures: Int): Long = when {
        failures <= 0 -> 0
        failures == 1 -> HOUR
        failures == 2 -> 6 * HOUR
        else -> 24 * HOUR
    }

    /** Whether nothing may be sent yet. A clock which was set back ends the pause. */
    fun waiting(failures: Int, failedAt: Long, now: Long): Boolean =
        now >= failedAt && now - failedAt < waitMs(failures)

    /** When the pause ends, or 0 when there is none. */
    fun until(failures: Int, failedAt: Long, now: Long): Long =
        if (waiting(failures, failedAt, now)) failedAt + waitMs(failures) else 0
}
