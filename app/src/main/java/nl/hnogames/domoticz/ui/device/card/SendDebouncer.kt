package nl.hnogames.domoticz.ui.device.card

/** Runs a task later; the Android implementation posts to a Handler, tests drive a fake. */
interface DebounceScheduler {
    fun schedule(delayMs: Long, task: Runnable)
    fun cancel(task: Runnable)
}

/**
 * Sends the last submitted value once nothing was submitted for [delayMs] (700ms by default): stepping with the
 * keys or the accessibility actions sends one command, not one per step. [clock] is a monotonic clock in ms.
 */
class SendDebouncer(
    private val clock: () -> Long,
    private val scheduler: DebounceScheduler,
    private val delayMs: Long = DEFAULT_DELAY_MS,
    private val onSend: (Int) -> Unit
) {
    private var value: Int? = null
    private var lastSubmit = 0L
    private var scheduled = false

    private val task = Runnable { fire() }

    private fun fire() {
        scheduled = false
        val v = value ?: return
        val idle = clock() - lastSubmit
        if (idle >= delayMs) {
            value = null
            onSend(v)
        } else {
            // submitted again since this was scheduled: wait for the rest of the idle time
            scheduled = true
            scheduler.schedule(delayMs - idle, task)
        }
    }

    /** The value waiting to be sent, or null. */
    val pending: Int? get() = value

    fun submit(raw: Int) {
        value = raw
        lastSubmit = clock()
        if (!scheduled) {
            scheduled = true
            scheduler.schedule(delayMs, task)
        }
    }

    /** Sends the waiting value now, if any. */
    fun flush() {
        val v = value ?: return
        cancel()
        onSend(v)
    }

    /** Drops the waiting value. */
    fun cancel() {
        value = null
        if (scheduled) {
            scheduled = false
            scheduler.cancel(task)
        }
    }

    companion object {
        const val DEFAULT_DELAY_MS = 700L
    }
}
