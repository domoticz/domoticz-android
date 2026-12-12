package nl.hnogames.domoticz.ui.device.detail

/**
 * Which row field the full-screen Graph fragment plots for the longer ranges of air quality, P1 meters and kWh counters.
 * [range] is the fragment's range name ("day", "week", "month", "year"). No Android types.
 */
object GraphFieldChoice {
    private fun nonBlank(s: String?): String? = s?.trim()?.takeIf { it.isNotEmpty() }

    private fun isDay(range: String?) = range == null || range == "day" || range == "minute"

    /** The CO2 text to plot: the day line "co2", else the average "co2_avg" of the longer ranges. */
    @JvmStatic
    fun co2(co2: String?, co2Avg: String?): String? = nonBlank(co2) ?: nonBlank(co2Avg)

    /**
     * The usage value of a P1 row to plot: "v", else in the longer ranges the total of the tariffs "v1"+"v2". The sum
     * is used only when "v" is blank or absent, never when it is "0". Outside the day range a zero is missing data and
     * gives null, for "v" and for the sum alike. The day range never sums.
     */
    @JvmStatic
    fun usage(range: String?, v: String?, v1: String?, v2: String?): Float? = total(range, v, v1, v2)

    /** The delivery value of a P1 row to plot: "eg", else in the longer ranges the total of "r1"+"r2"; same rules as [usage]. */
    @JvmStatic
    fun delivery(range: String?, eg: String?, r1: String?, r2: String?): Float? = total(range, eg, r1, r2)

    private fun total(range: String?, whole: String?, a: String?, b: String?): Float? {
        val day = isDay(range)
        val w = nonBlank(whole)
        val value = if (w != null) w.toFloatOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }
        else GraphMath.combined(mapOf("a" to nonBlank(a), "b" to nonBlank(b)), if (day) GraphRange.DAY else GraphRange.MONTH, "t", "a", "b")
        return if (value == null || (!day && value == 0f)) null else value
    }

    /**
     * True when the P1 "v2" is the second line of the graph. In the longer ranges a row without "v" has its tariffs
     * summed into the total, so "v2" is then no line of its own; the day range never sums.
     */
    @JvmStatic
    fun plotsSecondValue(range: String?, v: String?, v1: String?, v2: String?): Boolean =
        isDay(range) || nonBlank(v) != null || (nonBlank(v1) == null && nonBlank(v2) == null)

    /** True when the running total "c" of a counter goes on the right axis: in the longer ranges it dwarfs the daily "v". */
    @JvmStatic
    fun counterOnRightAxis(range: String?): Boolean = !isDay(range)

    /** True when the counter total goes on the right axis: [counterOnRightAxis] for [range], and a value line shares the chart. */
    @JvmStatic
    fun counterOnRightAxis(range: String?, addCounter: Boolean, addPercentage: Boolean, addPowerUsage: Boolean): Boolean =
        addCounter && (addPercentage || addPowerUsage) && counterOnRightAxis(range)
}
