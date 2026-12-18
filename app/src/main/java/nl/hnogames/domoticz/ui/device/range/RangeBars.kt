package nl.hnogames.domoticz.ui.device.range

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.SensorLogRoute
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

/** One user-defined range of a device (the `Color` field of Domoticz): [from] and [to] on the device's scale, [argb] its colour. */
data class RangeStop(val from: Double, val to: Double, val argb: Int)

/** The ranges of a device and its current [value] (null when it has none). */
data class RangeBar(val ranges: List<RangeStop>, val value: Double?)

/** How the ranges of a device are stored in its `Color` field: a flat array (utility devices) or a keyed object. */
sealed class RangeFormat {
    object Flat : RangeFormat()
    data class Keyed(val key: String) : RangeFormat()
}

/**
 * Parser of the user-defined ranges Domoticz keeps in the `Color` field of a sensor, meter or thermostat (see dzBar.js and
 * dzUtilityWidget.js). Pure Kotlin (no android.graphics), so it runs as a JVM test.
 */
object RangeBars {
    private const val DEFAULT_COLOR = 0xFF66BB6A.toInt()
    private val LEADING_NUMBER = Regex("^(-?[\\d.,]+(?:e[-+]?\\d+)?)", RegexOption.IGNORE_CASE)

    /**
     * The ranges in [color], which may be a String, a JSONObject or a JSONArray. A keyed object (`{"temp":[...]}`) is read at [key];
     * a lamp colour (an object with "m"), a missing key or anything malformed gives an empty list. Never throws.
     */
    @JvmStatic
    fun parse(color: Any?, key: String?): List<RangeStop> = try {
        val node: Any? = if (color is String) {
            val s = color.trim()
            when {
                s.startsWith("{") -> JSONObject(s)
                s.startsWith("[") -> JSONArray(s)
                else -> null
            }
        } else color
        val array: JSONArray? = when (node) {
            is JSONArray -> node
            is JSONObject -> if (node.has("m") || key == null) null else node.optJSONArray(key)
            else -> null
        }
        if (array == null) emptyList() else stops(array)
    } catch (e: Exception) {
        emptyList()
    }

    private fun stops(a: JSONArray): List<RangeStop> {
        val out = ArrayList<RangeStop>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val from = o.optDouble("from", Double.NaN)
            val to = o.optDouble("to", Double.NaN)
            if (!from.isFinite() || !to.isFinite() || from == to) continue
            val argb = if (o.has("color")) parseHex(o.optString("color", "")) ?: DEFAULT_COLOR else DEFAULT_COLOR
            out.add(RangeStop(from, to, argb))
        }
        return out
    }

    /** `#rgb` or `#rrggbb` in any case, as opaque ARGB; null when it is neither. */
    @JvmStatic
    fun parseHex(text: String?): Int? {
        val s = text?.trim()?.removePrefix("#") ?: return null
        if (s.any { Character.digit(it, 16) < 0 }) return null
        val rgb = when (s.length) {
            3 -> s.map { Character.digit(it, 16) * 17 }.fold(0) { acc, v -> (acc shl 8) or v }
            6 -> s.toInt(16)
            else -> return null
        }
        return (0xFF shl 24) or rgb
    }

    /** The key of the ranges in a keyed `Color` object: temp, hum, speed, rain, baro, uvi, else data. */
    @JvmStatic
    fun keyFor(json: JSONObject): String = when {
        has(json, "Temp") -> "temp"
        has(json, "Humidity") -> "hum"
        has(json, "Speed") -> "speed"
        has(json, "Rain") -> "rain"
        has(json, "Barometer") -> "baro"
        has(json, "UVI") -> "uvi"
        else -> "data"
    }

    private fun has(json: JSONObject, name: String): Boolean = json.has(name) && !json.isNull(name)

    /** The leading number of [text] ("432 Watt" 432, "12,5" 12.5); null when there is none. */
    @JvmStatic
    fun leadingNumber(text: String?): Double? {
        val m = LEADING_NUMBER.find(text?.trim().orEmpty()) ?: return null
        return m.groupValues[1].replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun field(json: JSONObject, name: String): Double? =
        if (has(json, name)) leadingNumber(json.opt(name)?.toString()) else null

    /**
     * What the bar shows for a device. [flat] is true when the ranges came from a flat array (utility devices), which picks the
     * value by the type of the device; a keyed object uses the field of its key.
     */
    @JvmStatic
    fun valueFor(json: JSONObject, flat: Boolean, key: String?): Double? {
        val data = { leadingNumber(json.optString("Data", "")) }
        if (!flat) {
            val name = when (key) {
                "temp" -> "Temp"
                "hum" -> "Humidity"
                "speed" -> "Speed"
                "rain" -> "Rain"
                "baro" -> "Barometer"
                "uvi" -> "UVI"
                else -> null
            }
            return (name?.let { field(json, it) }) ?: data()
        }
        val type = json.optString("Type", "")
        val sub = json.optString("SubType", "")
        return when {
            type.equals("P1 Smart Meter", true) && !sub.equals("Gas", true) ->
                field(json, "Usage")?.let { it - (field(json, "UsageDeliv") ?: 0.0) }
            sub.equals("kWh", true) || type.equals("Energy", true) || type.equals("Power", true) -> field(json, "Usage")
            sub.equals("Gas", true) || type.equals("RFXMeter", true) || sub.equals("Counter Incremental", true) -> field(json, "CounterToday")
            sub.equals("Managed Counter", true) -> field(json, "Counter")
            type.equals("Setpoint", true) || has(json, "SetPoint") -> field(json, "SetPoint")
            else -> data()
        }
    }

    private val KEYED_FIELDS = listOf("Temp", "Humidity", "Speed", "Rain", "Barometer", "UVI", "Direction", "Visibility")

    /** A number as the editor and Domoticz write it: whole numbers without ".0", no floating point noise. */
    @JvmStatic
    fun formatNumber(d: Double): String {
        if (!d.isFinite()) return ""
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return d.toLong().toString()
        return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString()
    }

    private fun hex(argb: Int): String = String.format("#%06x", argb and 0xFFFFFF)

    private fun number(d: Double): Any = if (d == Math.rint(d) && Math.abs(d) < 1e15) d.toLong() else d

    private fun toJson(ranges: List<RangeStop>): JSONArray {
        val a = JSONArray()
        for (r in ranges) a.put(JSONObject().put("from", number(r.from)).put("to", number(r.to)).put("color", hex(r.argb)))
        return a
    }

    /**
     * The new `Color` text of a device: [original] with the [ranges] at [key] (a keyed object) or as the whole value ([key] null,
     * a flat array). Other keys keep their content. An empty result is "" (clears the field). Null (refuse to write) when
     * [original] is a lamp colour, is not parseable or is of the other format, and when a stop is not finite or [key] is "m".
     */
    @JvmStatic
    fun serialize(original: String?, key: String?, ranges: List<RangeStop>): String? {
        if (ranges.any { !it.from.isFinite() || !it.to.isFinite() }) return null
        if (key == "m") return null
        val text = original?.trim().orEmpty()
        if (key == null) {
            if (text.isNotEmpty()) {
                try { JSONArray(text) } catch (e: Exception) { return null }
            }
            return if (ranges.isEmpty()) "" else toJson(ranges).toString()
        }
        val obj = if (text.isEmpty()) JSONObject() else try { JSONObject(text) } catch (e: Exception) { return null }
        if (obj.has("m")) return null
        if (ranges.isEmpty()) obj.remove(key) else obj.put(key, toJson(ranges))
        return if (obj.length() == 0) "" else obj.toString()
    }

    private fun colorOf(family: DeviceFamily, json: JSONObject): Any? {
        if (family != DeviceFamily.SENSOR && family != DeviceFamily.THERMOSTAT) return null
        val type = json.optString("Type", "")
        val sub = json.optString("SubType", "")
        val typeImg = json.optString("TypeImg", "")
        if (typeImg.equals("alert", true) || typeImg.equals("text", true) || sub.equals("Alert", true) || sub.equals("Text", true)) return null
        if (SensorLogRoute.kindOf(family, type, sub, typeImg) == null) return null
        if (!json.has("Color")) return null
        val color = json.opt("Color")
        val node: Any? = if (color is String) {
            val s = color.trim()
            when {
                s.startsWith("{") -> try { JSONObject(s) } catch (e: Exception) { null }
                s.startsWith("[") -> try { JSONArray(s) } catch (e: Exception) { null }
                else -> s
            }
        } else color
        if (node is JSONObject && node.has("m")) return null
        return node ?: ""
    }

    /** The format the ranges of a device are edited in, or null where [of] refuses it (family, text or alert, lamp, no Color). */
    @JvmStatic
    fun editFormat(family: DeviceFamily, json: JSONObject): RangeFormat? {
        val color = colorOf(family, json) ?: return null
        return when {
            color is JSONArray -> RangeFormat.Flat
            color is JSONObject -> RangeFormat.Keyed(keyFor(json))
            KEYED_FIELDS.any { has(json, it) } -> RangeFormat.Keyed(keyFor(json))
            else -> RangeFormat.Flat
        }
    }

    /** The keys a device can hold ranges for (temp, hum, baro, speed, rain, uvi, data): its fields plus the keys already in Color. */
    @JvmStatic
    fun editKeys(json: JSONObject): List<String> {
        val color = json.opt("Color")
        val existing = HashSet<String>()
        val node: Any? = if (color is String && color.trim().startsWith("{")) try { JSONObject(color.trim()) } catch (e: Exception) { null } else color
        if (node is JSONObject) {
            if (node.has("m")) return emptyList()
            node.keys().forEach { existing.add(it) }
        }
        val fields = mapOf("temp" to "Temp", "hum" to "Humidity", "baro" to "Barometer", "speed" to "Speed", "rain" to "Rain", "uvi" to "UVI")
        val keys = fields.filter { (k, f) -> has(json, f) || k in existing }.keys.toMutableList()
        if (has(json, "Direction") || has(json, "Visibility") || "data" in existing || keys.isEmpty()) keys.add("data")
        return keys
    }

    /**
     * The range bar of a device row [json], or null when it has none. Only sensors and thermostats get one (never a lamp, dimmer or
     * switch), and never an alert or a text device.
     */
    @JvmStatic
    fun of(family: DeviceFamily, json: JSONObject): RangeBar? {
        if (family != DeviceFamily.SENSOR && family != DeviceFamily.THERMOSTAT) return null
        val type = json.optString("Type", "")
        val sub = json.optString("SubType", "")
        val typeImg = json.optString("TypeImg", "")
        if (typeImg.equals("alert", true) || typeImg.equals("text", true) || sub.equals("Alert", true) || sub.equals("Text", true)) return null
        // same family rule as the Log button, so a device that is no sensor, meter or thermostat gets nothing
        if (SensorLogRoute.kindOf(family, type, sub, typeImg) == null) return null
        val color = json.opt("Color") ?: return null
        val flat = color is JSONArray || (color is String && color.trim().startsWith("["))
        val key = if (flat) null else keyFor(json)
        val ranges = parse(color, key)
        if (ranges.isEmpty()) return null
        return RangeBar(ranges, valueFor(json, flat, key))
    }
}
