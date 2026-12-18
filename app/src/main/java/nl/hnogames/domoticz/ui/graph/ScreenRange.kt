package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphRange

/**
 * The ranges of the graph screen. [fetchRange] is the [GraphRange] the server is asked for (and the chart is given): HOUR is
 * a window of the day data, CUSTOM is a user chosen period whose real semantics come from `CustomRange.semantics` (MONTH here
 * only as a stand-in). No Android types.
 */
enum class ScreenRange(val fetchRange: GraphRange) {
    HOUR(GraphRange.DAY), DAY(GraphRange.DAY), WEEK(GraphRange.WEEK), MONTH(GraphRange.MONTH), YEAR(GraphRange.YEAR), CUSTOM(GraphRange.MONTH);

    /** The window a fresh chart of this range starts in, inside the data [dataStart]..[dataEnd]: the last hour for HOUR, all data otherwise. */
    fun initialViewport(dataStart: Long, dataEnd: Long): Viewport =
        if (this == HOUR) Viewport(dataStart, dataEnd, Viewport.DEFAULT_MIN_SPAN, dataEnd - HOUR_MS, dataEnd)
        else Viewport(dataStart, dataEnd)

    companion object {
        const val HOUR_MS = 60 * 60_000L

        /** The ranges of the toggle for [type], in order (CUSTOM has its own button): [GraphRange.available], else day, month and year; HOUR sits before DAY. */
        @JvmStatic
        fun available(type: String?): List<ScreenRange> {
            val ranges = GraphRange.available(type).ifEmpty { listOf(GraphRange.DAY, GraphRange.MONTH, GraphRange.YEAR) }
            return buildList {
                for (r in ranges) {
                    if (r == GraphRange.DAY) add(HOUR)
                    add(of(r))
                }
            }
        }

        /** The screen range of a fetch range. */
        @JvmStatic
        fun of(r: GraphRange): ScreenRange = when (r) {
            GraphRange.DAY -> DAY
            GraphRange.WEEK -> WEEK
            GraphRange.MONTH -> MONTH
            GraphRange.YEAR -> YEAR
        }

        /** The range named [param] (day, week, ...) when [type] offers it, else DAY. */
        @JvmStatic
        fun resolve(param: String?, type: String?): ScreenRange =
            available(type).firstOrNull { it != HOUR && it.fetchRange.param == param } ?: DAY
    }
}
