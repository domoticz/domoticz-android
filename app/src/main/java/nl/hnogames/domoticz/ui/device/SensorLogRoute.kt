package nl.hnogames.domoticz.ui.device

import nl.hnogames.domoticzapi.Containers.DevicesInfo

/** Which legacy page a sensor belongs to: it decides the graph its Log button opens. */
enum class LogKind { TEMPERATURE, UTILITY, WEATHER }

/** What the Log button of a sensor opens. Pure, so it is covered by JVM tests. */
sealed interface SensorLogRoute {
    /** The text log of the device (getTextLogs), shown in the log dialog. */
    data object TextLog : SensorLogRoute

    /** The history graph screen: the extras TYPE and TITLE, and the number of steps the legacy page passed. */
    data class Graph(val type: String, val steps: Int, val title: String) : SensorLogRoute

    /** The switch log (getSwitchLogs), for a switch. */
    data object SwitchLog : SensorLogRoute

    companion object {
        /** The facts of a device [route] reads, so it needs neither a [DevicesInfo] nor a [DeviceUiModel]. */
        data class Subject(val family: DeviceFamily, val name: String, val type: String?, val subType: String?, val typeImg: String?)

        /**
         * Ported from the Log buttons of the legacy pages: text and alert devices (by family or by sub type) open their text log; a temperature
         * sensor "temp" with 3 steps; a utility the graph of [GraphSensorResolver.forUtilityGraph] (1 step for Gas, else 2)
         * titled with its sub type (titles are not upper-cased here: [GraphMath.launchExtras] does that once, with the default locale); a weather sensor [GraphSensorResolver.forWeatherGraph] with 4 steps, titled with its
         * type as [translateType] knows it (called with the type and the graph type as fallback).
         */
        @JvmStatic
        fun route(subject: Subject, kind: LogKind, translateType: (String, String) -> String = { type, _ -> type }): SensorLogRoute {
            val subType = subject.subType.orEmpty()
            if (subject.family == DeviceFamily.TEXT || subType.equals("Text", true) || subType.equals("Alert", true)) return TextLog
            return when (kind) {
                LogKind.TEMPERATURE -> Graph("temp", 3, subject.name)
                LogKind.UTILITY -> {
                    val graph = GraphSensorResolver.forUtilityGraph(subType)
                    Graph(graph.type, graph.steps, subType)
                }
                LogKind.WEATHER -> {
                    val graphType = GraphSensorResolver.forWeatherGraph(subject.typeImg, subType)
                    val type = subject.type.orEmpty()
                    Graph(graphType, 4, translateType(type, graphType))
                }
            }
        }

        @JvmStatic
        fun subjectOf(device: DevicesInfo, family: DeviceFamily): Subject =
            Subject(family, device.name.orEmpty(), device.type, device.subType, device.typeImg)

        /**
         * The page a sensor of the Dashboard or a plan would have been on, or null for a device that has a switch log
         * (a switch, a scene or a group). Weather is wind, rain, UV, barometer, visibility and radiation, temperature
         * the temperature, humidity and heating sensors, and every other sensor, thermostat or counter a utility.
         */
        @JvmStatic
        fun kindOf(family: DeviceFamily, type: String?, subType: String?, typeImg: String?): LogKind? {
            if (family != DeviceFamily.SENSOR && family != DeviceFamily.TEXT && family != DeviceFamily.THERMOSTAT &&
                family != DeviceFamily.THERMOSTAT_MODE
            ) return null
            val tl = type.orEmpty().lowercase()
            return when {
                tl == "wind" || tl == "rain" || tl == "uv" || subType in WEATHER_SUB_TYPES ||
                    typeImg.orEmpty().lowercase() in WEATHER_IMAGES -> LogKind.WEATHER
                tl.contains("temp") || tl.contains("humidity") || tl == "heating" -> LogKind.TEMPERATURE
                else -> LogKind.UTILITY
            }
        }

        private val WEATHER_SUB_TYPES = setOf("Barometer", "Visibility", "Solar Radiation")
        private val WEATHER_IMAGES = setOf("wind", "rain", "uv", "visibility", "radiation")
    }
}
