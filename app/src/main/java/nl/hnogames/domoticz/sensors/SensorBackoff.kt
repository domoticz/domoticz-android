package nl.hnogames.domoticz.sensors

/**
 * The pause after a refused sign-in or a 403, where each try can start a login or lock an account, and the shorter one
 * after run upon run which failed. "Send now", "Try again" and changed server settings end them.
 */
object SensorBackoff {
    private const val HOUR = 60 * 60 * 1000L

    /** How many server errors one after the other end a run. */
    const val SERVER_ERRORS = 3

    /** The most server errors which count while nothing gets through: a wait of an hour at most. */
    const val SILENT_FAILURES = 2

    /** Whether a device which the server answered with an error is still left alone. */
    fun waitingAfterError(failures: Int, failedAt: Long, now: Long): Boolean {
        val wait = when {
            failures <= 0 -> 0
            failures == 1 -> HOUR / 6
            failures == 2 -> HOUR
            failures == 3 -> 6 * HOUR
            else -> 24 * HOUR
        }
        return now >= failedAt && now - failedAt < wait
    }

    fun waitMs(failures: Int): Long = when {
        failures <= 0 -> 0
        failures == 1 -> HOUR
        failures == 2 -> 6 * HOUR
        else -> 24 * HOUR
    }

    /** Whether nothing may be sent yet. A clock which was set back ends the pause. */
    fun waiting(failures: Int, failedAt: Long, now: Long): Boolean =
        now >= failedAt && now - failedAt < waitMs(failures)

    /** How many failed runs one after the other space out what follows. */
    const val FAILED_RUNS = 3

    private fun waitAfterFailedMs(runs: Int): Long = when {
        runs < FAILED_RUNS -> 0
        runs == FAILED_RUNS -> HOUR / 2
        else -> HOUR
    }

    /** Whether run upon run failed lately. A clock which was set back ends the pause. */
    fun waitingAfterFailed(runs: Int, failedAt: Long, now: Long): Boolean =
        now >= failedAt && now - failedAt < waitAfterFailedMs(runs)

    /** When the pause after failed runs ends, or 0 when there is none. */
    fun untilAfterFailed(runs: Int, failedAt: Long, now: Long): Long =
        if (waitingAfterFailed(runs, failedAt, now)) failedAt + waitAfterFailedMs(runs) else 0

    /** When the pause ends, or 0 when there is none. */
    fun until(failures: Int, failedAt: Long, now: Long): Long =
        if (waiting(failures, failedAt, now)) failedAt + waitMs(failures) else 0
}
