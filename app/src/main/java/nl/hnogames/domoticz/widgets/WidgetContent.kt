package nl.hnogames.domoticz.widgets

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.LabelSource
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzIcons
import nl.hnogames.domoticzapi.DomoticzValues

/** The few texts of the widget that come from resources; injected so [WidgetContent] stays JVM-testable. */
class WidgetLabels(
    val battery: (Int) -> String,
    val signal: (Int) -> String,
    val updated: (String) -> String,
    val unknown: String,
    val dew: (Long) -> String = { "Dew $it°C" },
    val chill: (String) -> String = { "Chill $it" },
    /** Selector level names; the real one decodes HTML through android.text.Html, so tests pass a fake. */
    val labelSource: LabelSource = AndroidLabelSource
) {
    companion object {
        @JvmStatic
        fun from(context: Context) = WidgetLabels(
            battery = { context.getString(R.string.widget_extra_battery, it) },
            signal = { context.getString(R.string.widget_extra_signal, it) },
            updated = { context.getString(R.string.widget_last_updated, it) },
            unknown = context.getString(R.string.unknown),
            dew = { context.getString(R.string.widget_extra_dew, it.toString()) },
            chill = { context.getString(R.string.widget_extra_chill, it) }
        )
    }
}

/** What a device widget shows. [extra] and [lastUpdate] are null when there is nothing to show. */
data class WidgetContent(
    val title: String?,
    val status: String,
    val extra: String?,
    val lastUpdate: String?,
    val iconRes: Int,
    val isOn: Boolean
) {
    companion object {
        private const val SEPARATOR = " • "

        @JvmStatic
        fun of(device: DevicesInfo, labels: WidgetLabels): WidgetContent {
            val status = status(device, labels)
            return WidgetContent(
                title = device.name,
                status = status,
                extra = extra(device, status, labels),
                lastUpdate = device.lastUpdate?.takeIf { it.isNotEmpty() }?.let(labels.updated),
                iconRes = iconRes(device),
                isOn = device.statusBoolean
            )
        }

        @JvmStatic
        fun iconRes(device: DevicesInfo): Int = DomoticzIcons.getDeviceIcon(device).forState(device.statusBoolean)

        /** Appends " kWh" to a bare number; text that already has a unit (or is not a number) stays as is. */
        private fun withKwhIfBare(counter: String): String =
            if (counter.trim().toDoubleOrNull() != null) "$counter kWh" else counter

        @JvmStatic
        fun status(device: DevicesInfo, labels: WidgetLabels): String {
            var status = ""
            val type = device.type
            val subType = device.subType

            // usage/power devices (P1 smart meter, power monitoring)
            val usageText = device.usage
            if (!usageText.isNullOrEmpty()) {
                status = try {
                    val usage = usageText.replace("Watt", "").trim().toInt()
                    val deliv = device.usageDeliv
                    if (deliv != null && deliv.isNotEmpty()) {
                        (usage - deliv.replace("Watt", "").trim().toInt()).toString() + " W"
                    } else {
                        "$usage W"
                    }
                } catch (e: Exception) {
                    usageText.replace(" Watt", " W")
                }

                val today = device.counterToday
                if (!today.isNullOrEmpty()) {
                    var counter: String = today
                    if (!counter.contains("kWh") && !counter.contains("Wh") && !counter.contains("L") && !counter.contains("m³")) {
                        counter = withKwhIfBare(counter)
                    }
                    status += SEPARATOR + counter
                }
                return status
            }

            if (type != null && type.contains("Temp")) {
                if (!device.data.isNullOrEmpty()) return device.data
            }

            if (type != null && (type.contains("Humidity") || subType != null && subType.contains("Humidity"))) {
                if (!device.data.isNullOrEmpty()) return device.data
            }

            if (type == "Wind") {
                if (device.direction != null && device.directionStr != null) {
                    return device.direction + " " + device.directionStr
                }
            }

            if (!device.rain.isNullOrEmpty()) {
                status = device.rain
                if (!device.rainRate.isNullOrEmpty()) status += SEPARATOR + device.rainRate
                return status
            }

            if (!device.forecastStr.isNullOrEmpty()) return device.forecastStr

            // counter devices (water, gas, ...)
            val today = device.counterToday
            if (!today.isNullOrEmpty()) {
                var counter: String = today
                if (!counter.contains("kWh") && !counter.contains("Wh") && !counter.contains("W") &&
                    !counter.contains("L") && !counter.contains("m³") && !counter.contains("m3")
                ) {
                    counter = withKwhIfBare(counter)
                }
                status = counter
            }

            // selectors show the level name instead of the raw status
            if (device.switchTypeVal == DomoticzValues.Device.Type.Value.SELECTOR) {
                val names = labels.labelSource.levelNames(device)
                if (names != null && names.isNotEmpty()) {
                    val hidden = device.isLevelOffHidden
                    val loadLevel = if (!hidden) device.level / 10 else (device.level - 1) / 10
                    // the hidden Off has no entry in the level numbering
                    val shown = if (hidden) names.drop(1) else names
                    if (loadLevel >= 0 && loadLevel < shown.size) return shown[loadLevel]
                }
            }

            if (status.isEmpty()) status = device.data ?: ""
            if (status.isEmpty()) status = device.status ?: ""
            status = status.replace(" Watt", " W")
            return if (status.isNotEmpty()) status else labels.unknown
        }

        /** Additional data that the main [status] does not already show; null when there is none. */
        @JvmStatic
        fun extra(device: DevicesInfo, mainStatus: String, labels: WidgetLabels): String? {
            val parts = ArrayList<String>()
            val type = device.type
            val subType = device.subType

            if (device.batteryLevel in 1..100) parts.add(labels.battery(device.batteryLevel))

            val signal = device.signalLevel
            if (signal > 0) parts.add(labels.signal(signal))

            // not on temperature sensors
            val temp = device.temp
            if (temp != 0L && type != null && !type.contains("Temp") && !type.contains("Humidity")) {
                val tempStr = "$temp°C"
                if (!mainStatus.contains(tempStr)) parts.add(tempStr)
            }

            val dewPoint = if (device.dewPoint.isNaN()) 0L else device.dewPoint.toLong()
            if (dewPoint != 0L && type != null && !type.contains("Temp")) {
                if (!mainStatus.contains(dewPoint.toString())) parts.add(labels.dew(dewPoint))
            }

            val humidityStatus = device.humidityStatus
            if (!humidityStatus.isNullOrEmpty() &&
                (type == null || (!type.contains("Humidity") && (subType == null || !subType.contains("Humidity"))))
            ) {
                if (!mainStatus.contains(humidityStatus)) parts.add(humidityStatus)
            }

            if (device.barometer > 0) {
                val baro = "${device.barometer} hPa"
                if (!mainStatus.contains(baro)) parts.add(baro)
            }

            // wind, rain: not on the wind and rain devices themselves
            val speed = device.speed
            if (!speed.isNullOrEmpty() && type != "Wind") {
                if (!mainStatus.contains(speed)) parts.add(speed)
            }

            val chill = device.chill
            if (!chill.isNullOrEmpty() && type != "Wind") {
                if (!mainStatus.contains(chill)) parts.add(labels.chill(chill))
            }

            val rain = device.rain
            if (!rain.isNullOrEmpty() && type != "Rain") {
                if (!mainStatus.contains(rain)) parts.add(rain)
            }

            val usageText = device.usage
            if (!usageText.isNullOrEmpty()) {
                var usage = usageText.replace(" Watt", "").trim()
                if (!usage.contains("W") && !usage.contains("kW")) usage = "$usage W"
                if (!mainStatus.contains(usage) && !mainStatus.contains(usageText)) parts.add(usage)
            }

            val today = device.counterToday
            if (!today.isNullOrEmpty() && !mainStatus.contains(today)) {
                var counter: String = today
                if (!counter.contains("kWh") && !counter.contains("Wh") && !counter.contains("W") &&
                    !counter.contains("L") && !counter.contains("m")
                ) {
                    counter = withKwhIfBare(counter)
                }
                parts.add(counter)
            }

            return if (parts.isEmpty()) null else parts.joinToString(SEPARATOR)
        }
    }
}
