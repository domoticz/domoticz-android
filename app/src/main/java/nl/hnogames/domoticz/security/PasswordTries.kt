package nl.hnogames.domoticz.security

import android.content.Context

/**
 * The delay after wrong passwords at the lock: after [FREE] of them a wait, which doubles with each further one. [clock]
 * is one which runs since the start of the phone, also in sleep, so that setting the time of the phone does not help.
 * Only the count and the time of the last wrong one are stored. A restart of the phone may start a wait again.
 */
class PasswordTries(private val store: Store, private val clock: () -> Long) {
    interface Store {
        val count: Int
        val failedAt: Long
        fun save(count: Int, failedAt: Long)
    }

    /** How long no password is taken; 0 when one is. */
    fun waitMs(): Long {
        val count = store.count
        if (count < FREE) return 0
        val wait = minOf(FIRST_WAIT_MS shl minOf(count - FREE, 10), LONGEST_WAIT_MS)
        val now = clock()
        if (now < store.failedAt) {
            // the phone was started anew: the whole wait again
            store.save(count, now)
            return wait
        }
        return maxOf(0, store.failedAt + wait - now)
    }

    enum class Attempt { RIGHT, WRONG, IGNORED }

    /** Looks at an entered [password]. Nothing is looked at during a wait, and an empty one does not count. */
    fun attempt(password: String?, accepts: (String) -> Boolean): Attempt = when {
        password.isNullOrEmpty() || waitMs() > 0 -> Attempt.IGNORED
        accepts(password) -> Attempt.RIGHT
        else -> {
            wrong()
            Attempt.WRONG
        }
    }

    fun wrong() = store.save(store.count + 1, clock())

    /** The lock was opened. */
    fun reset() {
        if (store.count != 0) store.save(0, 0)
    }

    /** Kept when the app is closed. */
    class Prefs(context: Context) : Store {
        private val prefs = context.getSharedPreferences("app_lock_tries", Context.MODE_PRIVATE)
        override val count: Int get() = prefs.getInt("count", 0)
        override val failedAt: Long get() = prefs.getLong("failed_at", 0)

        // written at once: closing the app right after a wrong password must not lose it
        override fun save(count: Int, failedAt: Long) {
            prefs.edit().putInt("count", count).putLong("failed_at", failedAt).commit()
        }
    }

    companion object {
        const val FREE = 5
        const val FIRST_WAIT_MS = 30_000L
        const val LONGEST_WAIT_MS = 15 * 60_000L
    }
}
