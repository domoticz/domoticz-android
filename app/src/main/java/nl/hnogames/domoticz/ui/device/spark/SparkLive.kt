package nl.hnogames.domoticz.ui.device.spark

import nl.hnogames.domoticzapi.Containers.DevicesInfo

/** The current value of a device on the scale of its sparkline, or null when the two do not share a unit. */
object SparkLive {
    fun valueOf(d: DevicesInfo, sensor: String): Float? = when (sensor) {
        "temp" -> {
            val type = d.type.orEmpty().lowercase()
            val t = d.temperature
            val sp = d.setPoint
            when {
                type.contains("temp") || type == "heating" -> t.takeIf { !it.isNaN() } ?: sp.takeIf { !it.isNaN() }
                type == "thermostat" || d.subType == "SetPoint" -> sp.takeIf { !it.isNaN() } ?: t.takeIf { !it.isNaN() }
                else -> null
            }?.toFloat()
        }
        "Percentage" -> leadingNumber(d.data)
        "counter" -> if ("Lux".equals(d.type, ignoreCase = true)) leadingNumber(d.data) else null
        // counters, rain, wind and uv: the device shows a total or another unit than the graph does
        else -> null
    }

    /** "45.5 %" gives 45.5. */
    fun leadingNumber(text: String?): Float? {
        val m = NUMBER.find(text.orEmpty()) ?: return null
        return m.value.toFloatOrNull()
    }

    private val NUMBER = Regex("^\\s*-?\\d+(\\.\\d+)?")
}
