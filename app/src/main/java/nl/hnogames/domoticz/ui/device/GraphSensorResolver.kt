package nl.hnogames.domoticz.ui.device

/** Which history graph a utility or sensor uses. Pure Kotlin so it is covered by JVM tests. */
object GraphSensorResolver {
    /** The "type" extra and the number of steps for the graph screen. */
    data class UtilityGraph(val type: String, val steps: Int)

    /**
     * Exact port of the sub type to graph type mapping in fragments/Utilities.java onLogClick (lines 390-412),
     * including its order of replacements. Utilities.java itself is unchanged.
     */
    fun forUtilityGraph(subType: String): UtilityGraph {
        var graphType = subType
            .replace("Electric", "counter")
            .replace("kWh", "counter")
            .replace("Gas", "counter")
            .replace("Energy", "counter")
            .replace("Voltcraft", "counter")
            .replace("Voltage", "counter")
            .replace("SetPoint", "temp")
            .replace("Lux", "counter")
            .replace("BWR102", "counter")
            .replace("Sound Level", "counter")
            .replace("Moisture", "counter")
            .replace("Managed Counter", "counter")
            .replace("Pressure", "counter")
            .replace("Custom Sensor", "Percentage")
            .replace("YouLess counter", "counter")
        if (graphType.lowercase().contains("counter")) graphType = "counter"
        return UtilityGraph(graphType, if (subType == "Gas") 1 else 2)
    }

    /**
     * The graph sensor string for a card's sparkline: "temp" (temperature, humidity, barometer, heating and
     * setpoints), "rain", "wind", "uv", "Percentage" (percentage and custom sensors) or "counter" (meters and
     * counters). Switches, scenes, text and alert devices have no sparkline and give null.
     */
    fun forSparkline(type: String?, subType: String?): String? {
        val t = type.orEmpty().lowercase()
        val st = subType.orEmpty()
        return when {
            t == "rain" -> "rain"
            t == "wind" -> "wind"
            t == "uv" -> "uv"
            t.contains("temp") || t.contains("humidity") || t.contains("baro") || t == "heating" || t == "thermostat" ||
                st == "SetPoint" -> "temp"
            t == "general" -> when {
                st == "Text" || st == "Alert" -> null
                st == "Percentage" || st.contains("Custom") -> "Percentage"
                st == "Visibility" -> "counter"
                st == "Barometer" -> "temp"
                else -> forUtilityGraph(st).type.takeIf { it == "counter" }
            }
            t in COUNTER_TYPES -> "counter"
            else -> null
        }
    }

    /**
     * Exact port of fragments/Weather.java onLogClick: the lower-cased type image with "temperature" replaced by
     * "temp" and "visibility" by "counter" (plain substring replaces, in that order); a Barometer sub type is "temp".
     */
    fun forWeatherGraph(typeImg: String?, subType: String?): String {
        val graphType = typeImg.orEmpty().lowercase().replace("temperature", "temp").replace("visibility", "counter")
        return if (subType == "Barometer") "temp" else graphType
    }

    private val COUNTER_TYPES = setOf(
        "p1 smart meter", "rfxmeter", "usage", "lux", "energy", "current/energy", "current", "air quality", "radiation"
    )
}
