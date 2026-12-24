package nl.hnogames.domoticz.speech

/**
 * The rooms request of one catalog fetch: once everything else is there it is waited for only [graceMs] (see [grace]), so
 * it cannot hold the catalog back. [build] runs once, with null when the rooms could not be read in time. Main thread only.
 */
internal class VoiceRoomsWait<T : Any>(
    private val schedule: (Long, () -> Unit) -> Unit,
    private val graceMs: () -> Long,
    private val build: (T?) -> Unit,
) {
    private var others = false
    private var answered = false
    private var built = false
    private var value: T? = null

    /** The rooms request is over; only the first answer counts. */
    fun answer(rooms: T?) {
        if (answered) return
        answered = true
        value = rooms
        fire()
    }

    /** Makes the rooms request; one that cannot even be made is answered without rooms. */
    fun request(call: () -> Unit) {
        try {
            call()
        } catch (e: Exception) {
            answer(null)
        }
    }

    /** Everything but the rooms has arrived. */
    fun othersReady() {
        if (others) return
        others = true
        if (!answered) schedule(graceMs()) { answer(null) }
        fire()
    }

    private fun fire() {
        if (built || !others || !answered) return
        built = true
        build(value)
    }

    companion object {
        const val WAIT_MS = 1_000L

        /** What is left, after the rooms are given up, to build the catalog and hand it to who waits for it. */
        const val BUILD_MARGIN_MS = 500L

        /**
         * How long the rooms are waited for at [now]: [WAIT_MS], but never past [BUILD_MARGIN_MS] before [deadline], the
         * end of the earliest budget of who waits for the catalog (null when nobody does). Same clock for both.
         */
        fun grace(deadline: Long?, now: Long): Long =
            if (deadline == null) WAIT_MS else (deadline - now - BUILD_MARGIN_MS).coerceIn(0L, WAIT_MS)
    }
}
