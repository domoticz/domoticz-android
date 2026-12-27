package nl.hnogames.domoticz.sensors

/**
 * One run at a time, without keeping a thread waiting. One asked for while another goes is not lost: [run] asks for it
 * again when the going one ends, with "Send now" when any of those skipped was one.
 */
class RunGate {
    private var running = false
    private var skipped: Boolean? = null

    /** Runs [block] while no run goes, and holds runs back meanwhile. False, without running it, when one goes. */
    fun exclusive(block: () -> Unit, again: (Boolean) -> Unit): Boolean {
        synchronized(this) {
            if (running) return false
            running = true
        }
        finishing(block, again)
        return true
    }

    fun run(force: Boolean, block: () -> Unit, again: (Boolean) -> Unit) {
        synchronized(this) {
            if (running) {
                skipped = force || skipped == true
                return
            }
            running = true
        }
        finishing(block, again)
    }

    private fun finishing(block: () -> Unit, again: (Boolean) -> Unit) {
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
