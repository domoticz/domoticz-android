package nl.hnogames.domoticz.ui.connection

/**
 * Keeps the [ConnectionState] of the server in use. [server] names it, to leave out other servers, and [address] is
 * where it is; both are only compared. [clock] is the one of the send times of the requests. [giveUp] is told to start
 * or stop the time which a new try has. Not thread safe.
 */
class ConnectionTracker(
    private val server: () -> String,
    private val now: () -> Long,
    private val address: () -> String = { "" },
    private val clock: () -> Long = System::nanoTime,
    private val giveUp: (start: Boolean) -> Unit = {},
) {

    var state = ConnectionState()
        private set
    private var tracked: Pair<String, String>? = null

    /** What was sent before this says nothing any more. */
    private var since: Long? = null
    private var watcher: Any? = null

    /** Runs after a change of [state]. */
    var onChange: (() -> Unit)? = null

    /** Runs when a new try starts: the screen loads again. */
    var onReconnect: (() -> Unit)? = null

    /** [watcher] shows the state from now on, in place of the one before. */
    fun watch(watcher: Any, onChange: () -> Unit, onReconnect: () -> Unit) {
        this.watcher = watcher
        this.onChange = onChange
        this.onReconnect = onReconnect
        // the time of a new try stopped with the last watcher
        if (state.phase == ConnectionState.Phase.RECONNECTING) giveUp(true)
    }

    /** False when [watcher] is not the one any more: the newer one stays. */
    fun unwatch(watcher: Any): Boolean {
        if (this.watcher !== watcher) return false
        this.watcher = null
        onChange = null
        onReconnect = null
        giveUp(false)
        return true
    }

    /** [answered] is null when the certificate of the server was not trusted. */
    fun outcome(of: String, answered: Boolean?, sentAt: Long = clock()) {
        follow()
        if (of != tracked?.first) return
        if (answered == true) return set(state.answered(now()))
        // a late failure of a request which was made before the new try
        if (since?.let { sentAt - it < 0 } == true) return
        set(if (answered == null) state.untrusted() else state.noAnswer())
    }

    fun network(available: Boolean) = set(state.network(available))

    fun retry() = set(state.retry())

    fun unreached() {
        follow()
        set(state.unreached())
    }

    fun gaveUp() = set(state.gaveUp())

    /** Starts anew once another server is in use, or the one in use has another address. */
    fun follow() {
        val current = server() to address()
        if (current == tracked) return
        val first = tracked == null
        tracked = current
        if (first) return
        since = clock()
        set(state.otherServer())
    }

    private fun set(next: ConnectionState) {
        val before = state
        if (next == before) return
        state = next
        val trying = next.phase == ConnectionState.Phase.RECONNECTING
        val started = trying && before.phase != next.phase
        if (started) since = clock()
        if (before.phase != next.phase) giveUp(trying)
        onChange?.invoke()
        if (started) onReconnect?.invoke()
    }
}
