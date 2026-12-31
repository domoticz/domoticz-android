package nl.hnogames.domoticz.ui.message

import java.lang.ref.WeakReference

/**
 * One message for the screen after the one which is closing or being made again. In memory only. It is given out once,
 * not over the app lock, and not after [LIFE_MS], when it would no longer be about what the user just did.
 */
class PendingMessage(private val now: () -> Long) {
    private class Held(val message: AppMessage, val from: WeakReference<Any>, val at: Long)

    private var held: Held? = null

    /** [from] is the screen which is left; a newer message takes the place of an older one. */
    fun put(message: AppMessage, from: Any) {
        held = Held(message, WeakReference(from), now())
    }

    /** The message for [screen], else null. A [locked] app keeps it for later. */
    fun take(screen: Any, locked: Boolean): AppMessage? {
        val waiting = held ?: return null
        if (now() - waiting.at >= LIFE_MS) {
            held = null
            return null
        }
        if (locked || waiting.from.get() === screen) return null
        held = null
        return waiting.message
    }

    val isEmpty: Boolean get() = held == null

    companion object {
        const val LIFE_MS = 10_000L
    }
}
