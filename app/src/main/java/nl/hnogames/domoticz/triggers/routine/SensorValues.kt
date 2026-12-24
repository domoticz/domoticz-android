package nl.hnogames.domoticz.triggers.routine

import org.json.JSONObject

/**
 * The numbers a sensor range check can be made on, read strictly from one device as the server sends it: a finite number
 * with a decimal point, followed by the unit of its field where that field has one. Anything else is no value; a value
 * is never taken out of a longer text.
 */
object SensorValues {
    /** The signs of the server's units. */
    data class Units(val temp: String = "C", val wind: String = "")

    data class Value(val value: Double, val unit: String)

    /** In the order they are offered. */
    val FIELDS = listOf(
        "Temp", "Humidity", "Barometer", "SetPoint", "Usage", "CounterToday", "DewPoint", "Chill", "Speed", "Direction",
        "UVI", "Rain", "Visibility", "Data",
    )

    private const val NUMBER = """-?\d+(?:\.\d+)?"""
    private val PLAIN = Regex(NUMBER)
    private val LEADING_UNIT = Regex("""$NUMBER ?([^\d;,]*)""")

    /** The fields of [row] that have a number. */
    fun fields(row: JSONObject, units: Units): List<String> = FIELDS.filter { value(row, it, units) != null }

    fun value(row: JSONObject, field: String, units: Units): Value? = when (field) {
        "Temp", "Chill", "DewPoint", "SetPoint" -> plain(row, field, "°${units.temp}")
        "Humidity" -> plain(row, field, "%")
        "Barometer" -> plain(row, field, "hPa")
        "Speed" -> plain(row, field, units.wind)
        "Direction" -> plain(row, field, "°")
        "UVI" -> plain(row, field, "")
        "Rain" -> plain(row, field, "mm")
        "Visibility" -> plain(row, field, LEADING_UNIT.matchEntire(row.optString("Data"))?.groupValues?.get(1).orEmpty())
        "Usage" -> suffixed(row, field, listOf("Watt"))
        "CounterToday" -> suffixed(row, field, listOf("kWh", "m3", "Liter"))
        "Data" -> dataUnit(row)?.let { suffixed(row, field, listOf(it)) }
        else -> null
    }

    /** The unit the free text of a device has to end with; null when the text is not one number. */
    private fun dataUnit(row: JSONObject): String? = when (row.optString("SubType")) {
        "Percentage" -> "%"
        "Custom Sensor" -> row.optString("SensorUnit").takeIf { it.isNotBlank() }
        "Electric" -> "Watt"
        "Waterflow" -> "l/min"
        "Pressure" -> "Bar"
        else -> null
    }

    private fun plain(row: JSONObject, field: String, unit: String): Value? {
        val number = when (val raw = row.opt(field)) {
            is Number -> raw.toDouble()
            is String -> raw.takeIf { PLAIN.matches(it) }?.toDouble()
            else -> null
        }
        return number?.takeIf { it.isFinite() }?.let { Value(it, unit) }
    }

    private fun suffixed(row: JSONObject, field: String, units: List<String>): Value? {
        val raw = row.opt(field) as? String ?: return null
        return units.firstNotNullOfOrNull { unit ->
            Regex("""($NUMBER) ?${Regex.escape(unit)}""").matchEntire(raw)?.groupValues?.get(1)?.toDouble()
                ?.takeIf { it.isFinite() }?.let { Value(it, unit) }
        }
    }
}
