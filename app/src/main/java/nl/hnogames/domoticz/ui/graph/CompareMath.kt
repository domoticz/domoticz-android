package nl.hnogames.domoticz.ui.graph

/** One device of the compare mode: a stable [key] (`dev:<idx>`), its [name] and the [series] its graph gave. */
class CompareDevice(val key: String, val name: String, val series: List<ChartSeries>)

/** One line of the compare chart; [colorIndex] is the position of the device in the list given to [CompareMath], not among the lines. */
class CompareLine(val key: String, val name: String, val colorIndex: Int, val series: ChartSeries)

/**
 * The lines of one series id ([seriesId], an id of [SeriesMapper]) and the union of their bounds (the band counts); the bounds are
 * null when there are no lines. [skippedKeys] are the devices that have the series in another unit than the first line: they are not drawn.
 */
class CompareSet(
    val seriesId: String,
    val lines: List<CompareLine>,
    val skippedKeys: List<String>,
    val tMin: Long?,
    val tMax: Long?,
    val vMin: Double?,
    val vMax: Double?
) {
    val unit: String get() = lines.firstOrNull()?.series?.unit.orEmpty()

    /** How many devices were left out for their unit. */
    val skipped: Int get() = skippedKeys.size
}

/** The pure part of the compare mode. No Android types. */
object CompareMath {
    private fun find(d: CompareDevice, id: String): ChartSeries? = d.series.firstOrNull { it.id == id && it.size > 0 }

    /** The series ids at least one of [devices] has, in the order of [SeriesMapper.IDS]. */
    @JvmStatic
    fun available(devices: List<CompareDevice>): List<String> =
        SeriesMapper.IDS.filter { id -> devices.any { find(it, id) != null } }

    /**
     * The lines for [seriesId]: the devices without it are skipped, and so are those whose unit differs from the first line's
     * (counted in [CompareSet.skipped]). The colour index of a line is the position of its device in [devices], so a device keeps
     * its colour when the series changes or another device is left out. Null when no device has the series.
     */
    @JvmStatic
    fun build(devices: List<CompareDevice>, seriesId: String): CompareSet? {
        val lines = ArrayList<CompareLine>()
        val skipped = ArrayList<String>()
        devices.forEachIndexed { i, d ->
            val s = find(d, seriesId) ?: return@forEachIndexed
            val first = lines.firstOrNull()
            if (first != null && first.series.unit != s.unit) skipped.add(d.key) else lines.add(CompareLine(d.key, d.name, i, s))
        }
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
        return CompareSet(seriesId, lines, skipped, t0, t1, v0, v1)
    }
}
