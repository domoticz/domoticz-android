package nl.hnogames.domoticz.speech

/**
 * The rooms request of one catalog fetch: once everything else is there it is waited for only [WAIT_MS], so it cannot
 * hold the catalog back. [build] runs once, with null when the rooms could not be read in time. Main thread only.
 */
internal class VoiceRoomsWait<T : Any>(private val schedule: (Long, () -> Unit) -> Unit, private val build: (T?) -> Unit) {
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

    /** Everything but the rooms has arrived. */
    fun othersReady() {
        if (others) return
        others = true
        if (!answered) schedule(WAIT_MS) { answer(null) }
        fire()
    }

    private fun fire() {
        if (built || !others || !answered) return
        built = true
        build(value)
    }

    companion object {
        const val WAIT_MS = 2_000L
    }
}
