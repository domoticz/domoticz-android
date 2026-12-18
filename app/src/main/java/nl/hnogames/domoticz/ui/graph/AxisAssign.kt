package nl.hnogames.domoticz.ui.graph

/** Where a series is drawn: on the left or right axis, or [DISABLED] when both axes are taken by other units. */
enum class AxisSide { LEFT, RIGHT, DISABLED }

/** The result of [AxisAssign]: the [sides] of every series by id and the unit text of the two axes (null for a free axis). */
class AxisAssignment(val sides: Map<String, AxisSide>, val leftUnit: String?, val rightUnit: String?)

/**
 * Gives the series of a chart at most two axes. Series that share a unit share an axis, except that a series that asks
 * for the right axis (a counter total next to the daily values, humidity next to temperature) keeps apart from the
 * left ones of its unit. The first visible unit is the left axis, the second the right axis; a series of a third unit
 * is [AxisSide.DISABLED]. Computed from the visible set alone, so hiding a series frees its axis (the others move up
 * when the left one empties) and a hidden series reports the side it would get. No Android types.
 */
object AxisAssign {
    private fun key(s: ChartSeries) = if (s.axisHint == AxisHint.RIGHT) s.unit + "\u0001R" else s.unit

    /** The axes of [series] (in drawing order) when the series whose ids are in [visible] are shown. */
    @JvmStatic
    fun assign(series: List<ChartSeries>, visible: Set<String>): AxisAssignment {
        var left: String? = null
        var right: String? = null
        var leftUnit: String? = null
        var rightUnit: String? = null
        for (s in series) {
            if (s.id !in visible) continue
            val k = key(s)
            when {
                left == null -> { left = k; leftUnit = s.unit }
                k == left -> {}
                right == null && k != left -> { right = k; rightUnit = s.unit }
            }
        }
        val sides = LinkedHashMap<String, AxisSide>(series.size)
        for (s in series) {
            val k = key(s)
            sides[s.id] = when {
                k == left -> AxisSide.LEFT
                k == right -> AxisSide.RIGHT
                left == null -> AxisSide.LEFT
                right == null -> AxisSide.RIGHT
                else -> AxisSide.DISABLED
            }
        }
        return AxisAssignment(sides, leftUnit, rightUnit)
    }

    /** The series of [series] that are visible and not disabled: what is drawn. */
    @JvmStatic
    fun drawn(series: List<ChartSeries>, visible: Set<String>): List<ChartSeries> {
        val a = assign(series, visible)
        return series.filter { it.id in visible && a.sides[it.id] != AxisSide.DISABLED }
    }
}
