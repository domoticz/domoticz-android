package nl.hnogames.domoticz.sensors

import org.json.JSONException
import org.json.JSONObject

/**
 * What the watch answers when the phone asks for its sensors: a field which it cannot tell is left out. The phone has
 * a class of the same name which reads these bytes; a change of the format needs a new [VERSION] there too.
 */
data class WatchAnswer(val battery: Int? = null, val charging: Boolean? = null, val onWrist: Boolean? = null) {

    fun encode(): ByteArray {
        val json = JSONObject().put(KEY_VERSION, VERSION)
        battery?.let { json.put(KEY_BATTERY, it) }
        charging?.let { json.put(KEY_CHARGING, it) }
        onWrist?.let { json.put(KEY_ON_WRIST, it) }
        return json.toString().toByteArray(Charsets.UTF_8)
    }

    /** Without the values: they are not for a log. */
    override fun toString() = "WatchAnswer"

    companion object {
        const val VERSION = 1

        /** Also in the manifest, on the intent filter of [WatchSensorService]. */
        const val REQUEST_PATH = "/sensors/request"

        /** Also in res/values/wear.xml: how the phone finds a watch which can answer. */
        const val CAPABILITY = "domoticz_sensors"

        private const val KEY_VERSION = "v"
        private const val KEY_BATTERY = "battery"
        private const val KEY_CHARGING = "charging"
        private const val KEY_ON_WRIST = "onWrist"

        /** Far more than an answer needs. Deep nesting in a larger one would overflow the stack of the parser. */
        const val MAX_BYTES = 1024

        /** Null for bytes which are no answer of this version. */
        fun decode(bytes: ByteArray): WatchAnswer? = if (bytes.size > MAX_BYTES) null else try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            if (json.opt(KEY_VERSION) != VERSION) null
            else WatchAnswer(
                (json.opt(KEY_BATTERY) as? Int)?.takeIf { it in 0..100 },
                json.opt(KEY_CHARGING) as? Boolean,
                json.opt(KEY_ON_WRIST) as? Boolean,
            )
        } catch (e: JSONException) {
            null
        }
    }
}
