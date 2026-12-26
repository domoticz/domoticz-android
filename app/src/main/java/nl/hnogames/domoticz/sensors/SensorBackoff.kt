package nl.hnogames.domoticz.sensors

/** The pause after a refused sign-in. "Try now" and changed server settings reset the count. */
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
}
