package nl.hnogames.domoticz.sensors

/**
 * What one run may do, so that many sensors neither flood Domoticz nor outlive the job which Android ends after about
 * ten minutes. What is left follows in the next run.
 */
data class RunLimits(
    /** Values sent in one run; a run asked for with "Send now" has no such limit. */
    val updates: Int = 40,
    /** Devices made in one run; the rest is made by a run which follows at once. */
    val creations: Int = 25,
    val millis: Long = 8 * 60 * 1000L,
) {
    /**
     * What waits to be sent, in the order it goes out: changed values first, then heartbeats, the longest silent first.
     * A heartbeat which has waited twice its time counts as changed, so that changes never keep it back for good.
     */
    fun <T> order(waiting: List<T>, due: (T) -> SendPlan.Due, sentAt: (T) -> Long, now: Long): List<T> =
        waiting.sortedWith(
            compareBy<T> {
                if (due(it) == SendPlan.Due.CHANGED || now - sentAt(it) >= 2 * SendPlan.HEARTBEAT_MS) 0 else 1
            }.thenBy(sentAt),
        )
}
