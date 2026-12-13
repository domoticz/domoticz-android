package nl.hnogames.domoticz.utils

import android.content.Context
import nl.hnogames.domoticz.R

/**
 * The domoticzapi library reports a status ERR reply as `Exception("Domoticz returned ERR: <msg>")` (no ": <msg>" without
 * a message). That text is English, so the pages show a localized one built from the server's own message.
 */
object ServerErrors {
    private const val PREFIX = "Domoticz returned ERR"

    /** Whether [e] is a status ERR reply of the server. */
    @JvmStatic
    fun isServerErr(e: Throwable?): Boolean = serverMessage(e) != null

    /** The message of the server in an ERR reply ("" when it sent none); null when [e] is no ERR reply. */
    @JvmStatic
    fun serverMessage(e: Throwable?): String? {
        val m = e?.message ?: return null
        if (!m.startsWith(PREFIX)) return null
        return m.substring(PREFIX.length).removePrefix(":").trim()
    }

    /**
     * The localized text for [serverMessage] (as [serverMessage] returned it); the raw message when [context] is null
     * (a detached fragment).
     */
    @JvmStatic
    fun text(context: Context?, serverMessage: String): String = when {
        context == null -> serverMessage
        serverMessage.isEmpty() -> context.getString(R.string.server_error_no_message)
        else -> context.getString(R.string.server_error, serverMessage)
    }

    /** The localized text when [e] is an ERR reply, else [fallback]. */
    @JvmStatic
    fun message(context: Context?, e: Throwable?, fallback: String?): String? =
        serverMessage(e)?.let { text(context, it) }?.takeIf { it.isNotEmpty() } ?: fallback
}
