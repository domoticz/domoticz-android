package nl.hnogames.domoticz.sensors

import org.json.JSONException
import org.json.JSONObject

/**
 * What the watch answers, in the format of the class with this name in the wear module. A value which the watch did not
 * give is null.
 */
data class WatchAnswer(val battery: Int? = null, val charging: Boolean? = null, val onWrist: Boolean? = null) {
    override fun toString() = "WatchAnswer"

    companion object {
        const val VERSION = 1
        const val REQUEST_PATH = "/sensors/request"
        const val CAPABILITY = "domoticz_sensors"

        /** Far more than an answer needs. Deep nesting in a larger one would overflow the stack of the parser. */
        const val MAX_BYTES = 1024

        /** Null for what is not an answer of this version. */
        fun decode(bytes: ByteArray): WatchAnswer? {
            val json = parse(bytes) ?: return null
            if (json.opt("v") != VERSION) return null
            return WatchAnswer(
                (json.opt("battery") as? Int)?.takeIf { it in 0..100 },
                json.opt("charging") as? Boolean,
                json.opt("onWrist") as? Boolean,
            )
        }

        /** Whether [bytes] are an answer of a later version, which only a newer app on the phone reads. */
        fun isNewer(bytes: ByteArray): Boolean = ((parse(bytes)?.opt("v") as? Int) ?: VERSION) > VERSION

        private fun parse(bytes: ByteArray): JSONObject? = if (bytes.size > MAX_BYTES) null else try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (e: JSONException) {
            null
        }
    }
}
