package nl.hnogames.domoticz.sensors

/**
 * One run at a time, without keeping a thread waiting. One asked for while another goes is not lost: [run] asks for it
 * again when the going one ends, with "Send now" when any of those skipped was one.
 */
class RunGate {
    private var running = false
    private var skipped: Boolean? = null

    fun run(force: Boolean, block: () -> Unit, again: (Boolean) -> Unit) {
        synchronized(this) {
            if (running) {
                skipped = force || skipped == true
                return
            }
            running = true
        }
        try {
            block()
        } finally {
            val next = synchronized(this) {
                running = false
                skipped.also { skipped = null }
            }
            if (next != null) again(next)
        }
    }
}
