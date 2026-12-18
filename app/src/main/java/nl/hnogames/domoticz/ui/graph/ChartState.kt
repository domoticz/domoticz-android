package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.range.RangeStop
import java.util.Locale

/** A dashed threshold line at [value] on the axis [side]. */
class ChartThreshold(val value: Double, val side: AxisSide = AxisSide.LEFT)

/** Faint horizontal colour bands from the user's [stops] (see RangeBars), on the axis [side] they are valid for. */
class ChartRangeBands(val stops: List<RangeStop>, val side: AxisSide = AxisSide.LEFT)

/**
 * Everything a chart draws, immutable: a new state (same or other series) is what tells [ChartRenderer] to rebuild its paths,
 * so keep the instance while nothing changes. [series] are all the series, [visible] the ids shown; [AxisAssign] decides
 * the axes. [lastYear] are overlay series on this year's time axis (see [LastYear.shift]); the id of an overlay is the
 * id of its base series plus [PaletteSlots.LAST_YEAR_SUFFIX], and it is drawn on the axis of its base series.
 * [timeFormatters] must resolve patterns the way the platform does (DateFormat.getBestDateTimePattern on Android). No Android types.
 */
class ChartState(
    val series: List<ChartSeries>,
    val visible: Set<String>,
    val viewport: Viewport,
    val threshold: ChartThreshold? = null,
    val rangeBands: ChartRangeBands? = null,
    val lastYear: List<ChartSeries> = emptyList(),
    val locale: Locale = Locale.getDefault(),
    val is24h: Boolean = true,
    val timeFormatters: TimeFormatters = TimeFormatters()
) {
    val assignment: AxisAssignment by lazy { AxisAssign.assign(series, visible) }

    /** The series that are visible and have an axis: what is drawn. */
    val drawn: List<ChartSeries> by lazy { series.filter { it.id in visible && assignment.sides[it.id] != AxisSide.DISABLED } }

    /** The side of the overlay [s]: that of its base series, null when the base is not drawn (then the overlay is not either). */
    fun overlaySide(s: ChartSeries): AxisSide? {
        val base = PaletteSlots.baseId(s.id)
        if (base !in visible) return null
        return assignment.sides[base]?.takeIf { it != AxisSide.DISABLED }
    }

    /** The same chart in another window. */
    fun withViewport(v: Viewport) = ChartState(series, visible, v, threshold, rangeBands, lastYear, locale, is24h, timeFormatters)
}
