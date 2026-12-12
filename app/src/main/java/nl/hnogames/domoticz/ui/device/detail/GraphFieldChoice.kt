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
     * The usage value of a P1 row: "v", else in the longer ranges the total of the tariffs "v1"+"v2"; null for none.
     * The day range never sums.
     */
    @JvmStatic
    fun usage(range: String?, v: String?, v1: String?, v2: String?): Float? = total(range, v, v1, v2)

    /** The delivery value of a P1 row: "eg", else in the longer ranges the total of the tariffs "r1"+"r2"; null for none. */
    @JvmStatic
    fun delivery(range: String?, eg: String?, r1: String?, r2: String?): Float? = total(range, eg, r1, r2)

    private fun total(range: String?, whole: String?, a: String?, b: String?): Float? {
        val map = mapOf("t" to nonBlank(whole), "a" to nonBlank(a), "b" to nonBlank(b))
        return GraphMath.combined(map, if (isDay(range)) GraphRange.DAY else GraphRange.MONTH, "t", "a", "b")
    }

    /** True when the P1 "v2" is the second line of the graph: only next to a "v"; in the longer ranges it is part of the total. */
    @JvmStatic
    fun plotsSecondValue(v: String?, v1: String?): Boolean = nonBlank(v) != null || nonBlank(v1) == null

    /** True when the running total "c" of a counter goes on the right axis: in the longer ranges it dwarfs the daily "v". */
    @JvmStatic
    fun counterOnRightAxis(range: String?): Boolean = !isDay(range)
}
