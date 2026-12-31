package nl.hnogames.domoticz.utils

import org.json.JSONObject

/** Whether a page whose changes need a Domoticz administrator (events, user variables) may offer them. */
object AdminAccess {
    enum class State { FULL, READ_ONLY, UNKNOWN }

    private const val ADMIN_RIGHTS = 2

    /**
     * The app only logs in when both are filled in; without them the server either needs no login or refuses everything.
     * A password which is saved but [unreadable] counts as one: what this user may do is then not known.
     */
    @JvmStatic
    fun usesLogin(username: String?, password: String?, unreadable: Boolean = false): Boolean =
        !username.isNullOrEmpty() && (unreadable || !password.isNullOrEmpty())

    /**
     * [server] is what the server just answered (a server or network without login answers administrator), [saved]
     * what the stored server configuration says about this user; each is null when unknown.
     */
    @JvmStatic
    fun decide(usesLogin: Boolean, server: Int?, saved: Int?): State {
        if (!usesLogin) return State.FULL
        val rights = server ?: saved ?: return State.UNKNOWN
        return if (rights >= ADMIN_RIGHTS) State.FULL else State.READ_ONLY
    }

    /** The rights in a getauth reply; the server leaves them out for a request it did not authenticate. */
    @JvmStatic
    fun rightsIn(reply: JSONObject?): Int? =
        reply?.takeIf { it.has("rights") }?.optInt("rights", -1)?.takeIf { it >= 0 }

    /** Whether the reply of a command says the server did not do it. */
    @JvmStatic
    fun commandFailed(reply: String?): Boolean = runCatching {
        !"OK".equals(JSONObject(reply!!).optString("status"), ignoreCase = true)
    }.getOrDefault(true)
}

/**
 * Starts [load] once: after the rights answer, or after [TIMEOUT_MILLIS] without one. Asking for the rights can log in
 * again, which drops the session that requests running next to it use.
 */
class AfterRights(post: (Runnable, Long) -> Unit, private val load: Runnable) {
    private var started = false

    init {
        post(Runnable { start() }, TIMEOUT_MILLIS)
    }

    val isWaiting: Boolean get() = !started

    fun start() {
        if (started) return
        started = true
        load.run()
    }

    companion object {
        const val TIMEOUT_MILLIS = 30_000L
    }
}

/** The refreshes of one page: one that comes while the rights are still asked for shares that question and its load. */
class RightsBeforeLoad(private val post: (Runnable, Long) -> Unit, private val load: Runnable, private val ask: Ask) {
    fun interface Ask {
        fun ask(then: AfterRights)
    }

    private var waiting: AfterRights? = null

    fun refresh() {
        if (waiting?.isWaiting == true) return
        val next = AfterRights(post, load)
        waiting = next
        ask.ask(next)
    }
}
