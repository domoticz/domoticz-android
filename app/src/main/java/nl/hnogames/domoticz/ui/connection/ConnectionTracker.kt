package nl.hnogames.domoticz.ui.connection

/**
 * Keeps the [ConnectionState] of the server in use. [server] names it, to leave out other servers; the name is only
 * compared. Not thread safe.
 */
class ConnectionTracker(private val server: () -> String, private val now: () -> Long) {

    var state = ConnectionState()
        private set
    private var tracked: String? = null

    /** Runs after a change of [state]. */
    var onChange: (() -> Unit)? = null

    /** Runs when a new try starts: the screen loads again. */
    var onReconnect: (() -> Unit)? = null

    fun outcome(of: String, answered: Boolean) {
        follow()
        if (of != tracked) return
        set(if (answered) state.answered(now()) else state.noAnswer())
    }

    fun network(available: Boolean) = set(state.network(available))

    fun retry() = set(state.retry())

    fun unreached() {
        follow()
        set(state.unreached())
    }

    fun gaveUp() = set(state.gaveUp())

    /** Starts anew once another server is in use. */
    fun follow() {
        val current = server()
        if (current == tracked) return
        val first = tracked == null
        tracked = current
        if (!first) set(state.otherServer())
    }

    private fun set(next: ConnectionState) {
        val before = state
        if (next == before) return
        state = next
        onChange?.invoke()
        if (next.phase == ConnectionState.Phase.RECONNECTING && before.phase != next.phase) onReconnect?.invoke()
    }
}
