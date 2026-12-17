package nl.hnogames.domoticz.widgets

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Calls [onFinished] once when every job is done, or when the window is up, whichever is first. Pure (no Android),
 * so the exactly-once guarantee is unit tested. An exception from [onFinished] is passed to [onError] (a logger) and
 * not rethrown: it must not kill the thread that finished the last job.
 */
class RefreshBatch(private val onFinished: Runnable?, private val onError: (Exception) -> Unit = {}) {
    private val remaining = AtomicInteger(Int.MAX_VALUE)
    private val finished = AtomicBoolean(false)

    fun expect(count: Int) {
        if (remaining.addAndGet(count - Int.MAX_VALUE) <= 0) finish()
    }

    fun oneDone() {
        if (remaining.decrementAndGet() <= 0) finish()
    }

    fun isFinished(): Boolean = finished.get()

    fun finish() {
        if (!finished.compareAndSet(false, true)) return
        try {
            onFinished?.run()
        } catch (e: Exception) {
            // the window is closed either way, so only report it
            try {
                onError(e)
            } catch (ignored: Exception) {
                // a failing logger must not do what the callback was kept from doing
            }
        }
    }
}
