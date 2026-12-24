package nl.hnogames.domoticz.utils

import org.json.JSONObject

/** Whether a page whose changes need a Domoticz administrator (events, user variables) may offer them. */
object AdminAccess {
    enum class State { FULL, READ_ONLY, UNKNOWN }

    private const val ADMIN_RIGHTS = 2

    /** The app only logs in when both are filled in; without them the server either needs no login or refuses everything. */
    @JvmStatic
    fun usesLogin(username: String?, password: String?): Boolean = !username.isNullOrEmpty() && !password.isNullOrEmpty()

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
