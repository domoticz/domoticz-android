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

        /** Null for what is not an answer of this version. */
        fun decode(bytes: ByteArray): WatchAnswer? = try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            if (json.opt("v") != VERSION) null
            else WatchAnswer(
                (json.opt("battery") as? Int)?.takeIf { it in 0..100 },
                json.opt("charging") as? Boolean,
                json.opt("onWrist") as? Boolean,
            )
        } catch (e: JSONException) {
            null
        }
    }
}
