package nl.hnogames.domoticz.ui.device

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Raw getdevices JSON fields that DevicesInfo does not expose (or exposes wrongly). Field names and value
 * shapes were checked against domoticz main/WebServer.cpp and hardware/ColorSwitch.cpp:
 *  - `SelectorStyle` int (0 buttons, 1 dropdown) and `LevelOffHidden` bool, only for selectors;
 *  - `Color` is a JSON *string* like `{"m":3,"t":0,"r":255,"g":0,"b":0,"cw":0,"ww":0}`, modes 1 white, 2 temperature,
 *    3 RGB, 4 custom (RGB plus white);
 *  - `HaveTimeout` bool;
 *  - `BatteryLevel` int, 255 when the device has none;
 *  - `SignalLevel` an int below 12, otherwise the string "-" (DevicesInfo turns that into 0);
 *  - `Timers` and `Notifications` strings "true"/"false";
 *  - `UsedByCamera` bool and `CameraIdx` string, the latter only when a camera uses the device;
 *  - `LastUpdate` "yyyy-MM-dd HH:mm:ss" in the server's local time.
 * Uses org.json, which the JVM tests get from the org.json:json test dependency.
 */
internal object DeviceJson {
    private const val NO_BATTERY = 255
    private const val NO_SIGNAL = 12
    internal const val NEUTRAL_KELVIN = 50
    private const val KELVIN_MAX = 100

    fun parse(json: String?): JSONObject = try {
        if (json.isNullOrBlank()) JSONObject() else JSONObject(json)
    } catch (e: Exception) {
        JSONObject()
    }

    fun haveTimeout(j: JSONObject): Boolean = j.optBoolean("HaveTimeout", false)

    /** `Gust` of a wind device, in the server's wind unit; null when absent or blank. */
    fun gust(j: JSONObject): String? = j.opt("Gust")?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

    fun selectorStyle(j: JSONObject): Int = j.optInt("SelectorStyle", 0)

    fun battery(j: JSONObject): Int? {
        if (!j.has("BatteryLevel")) return null
        val v = j.optInt("BatteryLevel", NO_BATTERY)
        return if (v == NO_BATTERY || v < 0) null else v
    }

    fun signal(j: JSONObject): Int? {
        val o: Any? = j.opt("SignalLevel")
        val v: Int? = if (o is Number) o.toInt() else if (o is String) o.trim().toIntOrNull() else null
        return if (v == null || v < 0 || v == NO_SIGNAL) null else v
    }

    /** True when the `Color` of the device is in mode 2 (a colour temperature), so a light with colour and white starts on White. */
    fun lampIsWhiteMode(j: JSONObject): Boolean {
        val o: Any? = j.opt("Color")
        val c = (o as? JSONObject) ?: (o as? String)?.let { try { JSONObject(it) } catch (e: Exception) { null } } ?: return false
        return c.optInt("m", 0) == 2
    }

    /**
     * The white of a lamp on the app's 0..100 kelvin scale (0 cool, 100 warm, as KelvinColors and setkelvinlevel), from the
     * `Color` JSON: mode 2 (temperature) maps `t` 0..255 linearly (Domoticz: 0 cold, 255 warm; setkelvinlevel itself sends
     * kelvin * 255 / 100 as `t`), mode 1 (white) is neutral. Null for any other mode, or when there is no `Color`.
     */
    fun lampKelvin(j: JSONObject): Int? {
        val o: Any? = j.opt("Color")
        val c = (o as? JSONObject) ?: (o as? String)?.let { try { JSONObject(it) } catch (e: Exception) { null } } ?: return null
        return when (c.optInt("m", 0)) {
            1 -> NEUTRAL_KELVIN
            2 -> if (!c.has("t") || c.isNull("t")) null else Math.round(c.optInt("t", 0).coerceIn(0, 255) * KELVIN_MAX / 255f)
            else -> null
        }
    }

    /** ARGB of an RGB or custom colour; null for white, colour temperature, unknown or absent colours. */
    fun lampColor(j: JSONObject): Int? {
        val o: Any? = j.opt("Color")
        val c: JSONObject = if (o is JSONObject) o else if (o is String) (try {
            JSONObject(o)
        } catch (e: Exception) {
            null
        }) ?: return null else return null
        val m = c.optInt("m", 0)
        if (m != 3 && m != 4) return null
        val r = c.optInt("r", 0).coerceIn(0, 255)
        val g = c.optInt("g", 0).coerceIn(0, 255)
        val b = c.optInt("b", 0).coerceIn(0, 255)
        if (m == 4 && r == 0 && g == 0 && b == 0) return null // white-only custom colour
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun lastUpdateMillis(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        return try {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(s)?.time
        } catch (e: Exception) {
            null
        }
    }
}
