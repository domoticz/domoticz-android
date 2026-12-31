package nl.hnogames.domoticz.ui.message

import java.lang.ref.WeakReference

/**
 * One message for the screen after the one which is closing or being made again. In memory only. It is given out once,
 * not over the app lock, and not after [LIFE_MS], when it would no longer be about what the user just did. Behind a
 * screen on which nothing shows that time starts when the screen is gone, within [BEHIND_MS].
 */
class PendingMessage(private val now: () -> Long) {
    private class Held(val message: AppMessage, val from: WeakReference<Any>, val at: Long, val behind: Boolean)

    private var held: Held? = null

    /**
     * [from] is the screen which is left, or with [behind] the one which is in the way. A newer message takes the place
     * of an older one.
     */
    fun put(message: AppMessage, from: Any, behind: Boolean = false) {
        held = Held(message, WeakReference(from), now(), behind)
    }

    /** The screen which was in the way is gone: the time of what waited behind it starts now. */
    fun uncovered() {
        val waiting = held?.takeIf { it.behind } ?: return
        held = if (now() - waiting.at >= BEHIND_MS) null else Held(waiting.message, waiting.from, now(), false)
    }

    /** The message for [screen], else null. A [locked] app keeps it for later. */
    fun take(screen: Any, locked: Boolean): AppMessage? {
        val waiting = held ?: return null
        if (now() - waiting.at >= if (waiting.behind) BEHIND_MS else LIFE_MS) {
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
        const val BEHIND_MS = 5 * 60_000L
    }
}
