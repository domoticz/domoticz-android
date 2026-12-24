package nl.hnogames.domoticz.service

/** One alarm at a time, stopped after its duration. The caller synchronizes. */
class AlarmTimer(
    private val post: (Runnable, Long) -> Unit,
    private val remove: (Runnable) -> Unit,
) {
    private var pending: Runnable? = null

    /**
     * Does nothing while an alarm is sounding, so it neither overlaps nor gets longer. Otherwise [play]s, and
     * [stop]s after [seconds]; 0 or less sounds until the ringtone ends or the user stops it.
     */
    fun start(seconds: Int, sounding: Boolean, play: Runnable, stop: Runnable) {
        if (sounding) return
        cancel()
        play.run()
        if (seconds <= 0) return
        val task = Runnable {
            pending = null
            stop.run()
        }
        pending = task
        post(task, seconds * 1000L)
    }

    fun cancel() {
        pending?.let(remove)
        pending = null
    }
}
