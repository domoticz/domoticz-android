package nl.hnogames.domoticz.ui.graph

/** What the compare mode lines up across devices; [seriesId] is the id of that series in the output of [SeriesMapper]. */
enum class CompareMetric(val seriesId: String) {
    TEMPERATURE(SeriesMapper.TEMP),
    HUMIDITY(SeriesMapper.HUMIDITY),
    BAROMETER(SeriesMapper.BAROMETER),
    SETPOINT(SeriesMapper.SETPOINT)
}

/** One device of the compare mode: a stable [key] (the idx), its [name] and the [series] its graph gave. */
class CompareDevice(val key: String, val name: String, val series: List<ChartSeries>)

/** One line of the compare chart; [colorIndex] is the position of the device in the list given to [CompareMath], not among the lines. */
class CompareLine(val key: String, val name: String, val colorIndex: Int, val series: ChartSeries)

/** The lines of one metric and the union of their bounds (the band counts); the bounds are null when there are no lines. */
class CompareSet(val metric: CompareMetric, val lines: List<CompareLine>, val tMin: Long?, val tMax: Long?, val vMin: Double?, val vMax: Double?) {
    val unit: String get() = lines.firstOrNull()?.series?.unit.orEmpty()
}

/** The pure part of the compare mode. No Android types. */
object CompareMath {
    private fun find(d: CompareDevice, m: CompareMetric): ChartSeries? = d.series.firstOrNull { it.id == m.seriesId && it.size > 0 }

    /** The metrics at least one of [devices] has, in the order of [CompareMetric]. */
    @JvmStatic
    fun available(devices: List<CompareDevice>): List<CompareMetric> =
        CompareMetric.entries.filter { m -> devices.any { find(it, m) != null } }

    /**
     * The lines for [metric]: the devices without it are skipped. The colour index of a line is the position of its
     * device in [devices], so a device keeps its colour when the metric changes or another device is left out.
     * Null when no device has the metric.
     */
    @JvmStatic
    fun build(devices: List<CompareDevice>, metric: CompareMetric): CompareSet? {
        val lines = ArrayList<CompareLine>()
        devices.forEachIndexed { i, d -> find(d, metric)?.let { lines.add(CompareLine(d.key, d.name, i, it)) } }
        if (lines.isEmpty()) return null
        var t0 = Long.MAX_VALUE
        var t1 = Long.MIN_VALUE
        var v0 = Double.POSITIVE_INFINITY
        var v1 = Double.NEGATIVE_INFINITY
        for (l in lines) {
            val s = l.series
            t0 = minOf(t0, s.t.first())
            t1 = maxOf(t1, s.t.last())
            for (i in 0 until s.size) {
                v0 = minOf(v0, s.lo?.get(i) ?: s.v[i], s.v[i])
                v1 = maxOf(v1, s.hi?.get(i) ?: s.v[i], s.v[i])
            }
        }
        return CompareSet(metric, lines, t0, t1, v0, v1)
    }
}
