package nl.hnogames.domoticz.ui.sensors

/** Drops a second tap on the same thing which comes right after the first: a double tap would undo itself. */
class TapGuard<T>(private val clock: () -> Long) {
    private val tapped = HashMap<T, Long>()

    fun accept(key: T): Boolean {
        val now = clock()
        val last = tapped[key]
        if (last != null && now - last < WINDOW_MS) return false
        tapped[key] = now
        return true
    }

    companion object {
        const val WINDOW_MS = 500L
    }
}
