package nl.hnogames.domoticz.ui.device.spark

/** When a sparkline is fetched again. Pure, so it is covered by JVM tests. */
object SparkPolicy {
    private const val MINUTE = 60_000L
    /** How long "no data" stops a new request (kept in the store). */
    const val NEGATIVE_TTL_MS = 6 * 60 * MINUTE

    /** How long a failed call (offline, timeout) stops a new request of that card; memory only. */
    const val ERROR_TTL_MS = 3 * MINUTE

    /** Errors in a row after which all fetching pauses for [BREAKER_PAUSE_MS]. */
    const val BREAKER_ERRORS = 3
    const val BREAKER_PAUSE_MS = 5 * MINUTE

    /** How long a cached series is fresh: 30 minutes for temperature, humidity and percentages, 60 for the slow ones. */
    fun ttlMs(sensor: String): Long = when (sensor) {
        "temp", "Percentage" -> 30 * MINUTE
        "counter", "rain", "wind", "uv" -> 60 * MINUTE
        else -> 30 * MINUTE
    }

    /**
     * Whether to ask the server. Only for a card the user can see, while the app is in the foreground, and not
     * under Data Saver (the live value is still appended then, see [SparkMath.appendLive]). [ageMs] is null when
     * nothing is cached.
     */
    fun shouldRefetch(sensor: String, ageMs: Long?, visible: Boolean, foreground: Boolean, dataSaver: Boolean): Boolean {
        if (!visible || !foreground || dataSaver) return false
        return ageMs == null || ageMs >= ttlMs(sensor)
    }

    /** Whether a failed call of [ageMs] ago still stops a new request. */
    fun errorActive(ageMs: Long?): Boolean = ageMs != null && ageMs < ERROR_TTL_MS

    /** Whether an empty answer ("No Data found") of [ageMs] ago still stops a new request. */
    fun negativeActive(ageMs: Long?): Boolean = ageMs != null && ageMs < NEGATIVE_TTL_MS
}
