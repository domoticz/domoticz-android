package nl.hnogames.domoticz.speech

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * The answer of Domoticz to a switch command. setAction reports a result also when the server refused the command
 * (for example a wrong passcode), as {"status":"ERR"}; only {"status":"OK"} is a success.
 */
object SwitchResponse {
    private fun parse(result: String?): JsonObject? = try {
        if (result.isNullOrBlank()) null else JsonParser.parseString(result).takeIf { it.isJsonObject }?.asJsonObject
    } catch (e: Exception) {
        null
    }

    private fun text(o: JsonObject?, key: String): String? =
        o?.get(key)?.takeIf { it.isJsonPrimitive }?.asString

    @JvmStatic
    fun isOk(result: String?): Boolean = text(parse(result), "status") == "OK"

    /** The message of a refusal ({"status":"ERR","message":...}), empty when the server gave none. */
    @JvmStatic
    fun reason(result: String?): String {
        return text(parse(result), "message")?.takeIf { it.isNotBlank() }.orEmpty()
    }
}
