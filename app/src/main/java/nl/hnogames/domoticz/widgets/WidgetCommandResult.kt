package nl.hnogames.domoticz.widgets

import org.json.JSONObject

/** How the server answered a set command (the body of the HTTP 200; the parser hands it over unchanged). */
enum class WidgetCommandResult {
    OK,

    /** "status":"ERR"/"ERROR" or message "WRONG CODE": a wrong stored passcode, a protected scene, ... */
    REJECTED,

    /** No body, not JSON, or another status: not known to have worked. */
    UNKNOWN;

    companion object {
        @JvmStatic
        fun parse(body: String?): WidgetCommandResult {
            var message = ""
            val status = try {
                if (body.isNullOrBlank()) {
                    null
                } else {
                    val json = JSONObject(body)
                    message = json.optString("message", "")
                    json.optString("status", "")
                }
            } catch (e: Exception) {
                null
            }
            return when {
                status == null -> UNKNOWN
                message.contains("WRONG CODE", ignoreCase = true) -> REJECTED
                status.equals("OK", ignoreCase = true) -> OK
                status.equals("ERR", ignoreCase = true) || status.equals("ERROR", ignoreCase = true) -> REJECTED
                else -> UNKNOWN
            }
        }
    }
}
