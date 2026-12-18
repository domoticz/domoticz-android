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
 * [colorSlots] are explicit colour slots by base series id (see [PaletteSlots.forCompare]); a series without one has its stable slot.
 * [timeFormatters] must resolve patterns the way the platform does (DateFormat.getBestDateTimePattern on Android). No Android types.
 */
class ChartState private constructor(
    val series: List<ChartSeries>,
    val visible: Set<String>,
    val viewport: Viewport,
    val threshold: ChartThreshold?,
    val rangeBands: ChartRangeBands?,
    val lastYear: List<ChartSeries>,
    val locale: Locale,
    val is24h: Boolean,
    val timeFormatters: TimeFormatters,
    val colorSlots: Map<String, Int>,
    private val shared: Shared
) {
    constructor(
        series: List<ChartSeries>,
        visible: Set<String>,
        viewport: Viewport,
        threshold: ChartThreshold? = null,
        rangeBands: ChartRangeBands? = null,
        lastYear: List<ChartSeries> = emptyList(),
        locale: Locale = Locale.getDefault(),
        is24h: Boolean = true,
        timeFormatters: TimeFormatters = TimeFormatters(),
        colorSlots: Map<String, Int> = emptyMap()
    ) : this(series, visible, viewport, threshold, rangeBands, lastYear, locale, is24h, timeFormatters, colorSlots, Shared(series, visible))

    /** What a window change does not change, computed once and carried to every [withViewport] copy, so a pan frame does not run [AxisAssign] again. */
    private class Shared(series: List<ChartSeries>, visible: Set<String>) {
        val assignment: AxisAssignment by lazy { AxisAssign.assign(series, visible) }
        val drawn: List<ChartSeries> by lazy { series.filter { it.id in visible && assignment.sides[it.id] != AxisSide.DISABLED } }
    }

    val assignment: AxisAssignment get() = shared.assignment

    /** The series that are visible and have an axis: what is drawn. */
    val drawn: List<ChartSeries> get() = shared.drawn

    /** The same for every window of the same data: a change of this key means other series, so per data caches (the axis gutters) start again. */
    val dataKey: Any get() = shared

    /** The side of the overlay [s]: that of its base series, null when the base is not drawn (then the overlay is not either). */
    fun overlaySide(s: ChartSeries): AxisSide? {
        val base = s.baseId
        if (base !in visible) return null
        return assignment.sides[base]?.takeIf { it != AxisSide.DISABLED }
    }

    /** The same chart in another window; cheap (the axis assignment and the drawn series are carried over). */
    fun withViewport(v: Viewport) = ChartState(series, visible, v, threshold, rangeBands, lastYear, locale, is24h, timeFormatters, colorSlots, shared)
}
