package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphKey
import nl.hnogames.domoticz.ui.device.detail.GraphState
import org.json.JSONObject

/** One compared device as the store knows it: its [key] and [state] ([pauseLeftMs] is the wait of a paused server). */
class CompareEntry(val idx: Int, val name: String, val key: GraphKey, val state: GraphState, val pauseLeftMs: Long = 0L)

/** What became of a device in the chart: drawn ([READY]), on its way, or why it is not drawn. */
enum class CompareStatus { LOADING, READY, EMPTY, ERROR, PAUSED, NO_METRIC, UNIT_MISMATCH }

/** A device of the legend: its series [id] (`dev:<idx>`), colour [slot] (stable), [status] and whether it is [visible] in the chart. */
class CompareDeviceUi(val idx: Int, val id: String, val name: String, val slot: Int, val status: CompareStatus, val visible: Boolean)

/**
 * What the compare screen shows: the [content] (a chart of the lines of [metric], or why there is none), the [metrics] on offer
 * (series ids, in the order of [SeriesMapper]), the [devices] of the legend, how many were left out for their unit
 * ([skipped]) and the [names] of the series ids (device names) for the texts of the chart.
 */
class CompareResult(
    val content: GraphScreenState,
    val metrics: List<String>,
    val metric: String?,
    val devices: List<CompareDeviceUi>,
    val skipped: Int,
    val names: Map<String, String>
)

/**
 * The state of the compare screen without Android: the answers of the store for several devices become one chart of one metric,
 * a line per device. A device that failed or has no data does not blank the chart; the colours stay with the devices (by their
 * position in the selection) when the metric changes. The series of a device are mapped once ([SeriesMapper], then [GraphUnits.fill]).
 * Main thread only.
 */
class CompareScreenModel(
    private val sensor: String,
    private val tempSign: String?,
    var env: ChartEnv = ChartEnv(),
    private val windSign: String? = null
) {
    private class Mapped(val ready: GraphState.Ready, val deviceVersion: Int, val series: List<ChartSeries>)

    private val memo = object : LinkedHashMap<GraphKey, Mapped>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<GraphKey, Mapped>) = size > MEMO_SIZE
    }
    private val devices = HashMap<Int, JSONObject?>()
    private var deviceVersion = 0
    private val hidden = HashSet<Int>()
    private var metricChoice: String? = null
    private var windowKey: Pair<ScreenRange, String?>? = null
    private var shownIdxs: List<Int> = emptyList()
    private var drawnIdxs: Set<Int> = emptySet()

    /** The window of the chart; null until data came. Gestures set it with [setViewport]. */
    var viewport: Viewport? = null
        private set

    fun setViewport(v: Viewport) {
        viewport = v
    }

    /** The device JSON of [idx], where the units come from; the series are mapped again with it. */
    fun setDevice(idx: Int, json: JSONObject?) {
        devices[idx] = json
        deviceVersion++
    }

    /** Chooses the metric (a series id); false when it is not one on offer now. The choice is kept while it is on offer. */
    fun selectMetric(id: String): Boolean {
        if (id !in metrics) return false
        metricChoice = id
        return true
    }

    private var metrics: List<String> = emptyList()

    /** Shows or hides device [idx]; false (nothing changed) when it is the last visible line of the chart, or not compared. */
    fun toggleDevice(idx: Int): Boolean {
        if (idx !in shownIdxs) return false
        if (idx in hidden) {
            hidden.remove(idx)
            return true
        }
        if (idx in drawnIdxs && drawnIdxs.none { it != idx && it !in hidden }) return false
        hidden.add(idx)
        return true
    }

    private fun mapped(key: GraphKey, idx: Int, state: GraphState.Ready): List<ChartSeries> =
        (memo[key]?.takeIf { it.ready === state && it.deviceVersion == deviceVersion }
            ?: Mapped(
                state, deviceVersion,
                GraphUnits.fill(SeriesMapper.map(state.rows, key.sensor, key.range, tempSign), sensor, devices[idx], windSign)
            ).also { memo[key] = it }).series

    /** The result for [entries] (the selection, in order) shown as [screen]. */
    fun update(screen: ScreenRange, entries: List<CompareEntry>): CompareResult {
        shownIdxs = entries.map { it.idx }
        hidden.retainAll(shownIdxs.toSet())
        val wk = screen to entries.firstOrNull()?.key?.custom
        if (windowKey != wk) {
            windowKey = wk
            viewport = null
        }
        val ids = entries.map { id(it.idx) }
        val slots = PaletteSlots.forCompare(ids)
        val names = entries.associate { id(it.idx) to it.name }

        // the devices with something to draw; a series needs two points
        val drawable = HashMap<Int, CompareDevice>()
        for (e in entries) {
            val st = e.state as? GraphState.Ready ?: continue
            val series = mapped(e.key, e.idx, st).filter { it.size >= 2 }
            if (series.isNotEmpty()) drawable[e.idx] = CompareDevice(id(e.idx), e.name, series)
        }
        val compared = entries.mapNotNull { drawable[it.idx] }
        metrics = CompareMath.available(compared)
        val metric = metricChoice?.takeIf { it in metrics } ?: metrics.firstOrNull()
        val set = metric?.let { CompareMath.build(compared, it) }
        val lineKeys = set?.lines?.mapTo(HashSet()) { it.key }.orEmpty()
        drawnIdxs = lineKeys.mapTo(HashSet()) { idxOf(it) }

        fun status(e: CompareEntry): CompareStatus = when (e.state) {
            GraphState.Loading -> CompareStatus.LOADING
            GraphState.Empty -> CompareStatus.EMPTY
            GraphState.Error -> CompareStatus.ERROR
            GraphState.Paused -> CompareStatus.PAUSED
            is GraphState.Ready -> when {
                drawable[e.idx] == null -> CompareStatus.EMPTY
                id(e.idx) in lineKeys -> CompareStatus.READY
                set != null && id(e.idx) in set.skippedKeys -> CompareStatus.UNIT_MISMATCH
                else -> CompareStatus.NO_METRIC
            }
        }

        val statuses = entries.map { status(it) }
        val devicesUi = entries.mapIndexed { i, e ->
            CompareDeviceUi(e.idx, id(e.idx), e.name, slots[id(e.idx)] ?: 0, statuses[i], e.idx !in hidden)
        }
        return CompareResult(content(screen, entries, statuses, set, slots), metrics, metric, devicesUi, set?.skipped ?: 0, names)
    }

    private fun content(
        screen: ScreenRange, entries: List<CompareEntry>, statuses: List<CompareStatus>, set: CompareSet?, slots: Map<String, Int>
    ): GraphScreenState {
        if (set != null && set.lines.isNotEmpty()) {
            val series = set.lines.map { it.series.withId(it.key, SeriesStyle.LINE, AxisHint.LEFT) }
            // the last visible device stays; when only hidden ones have data, all of them show
            val shown = set.lines.filter { idxOf(it.key) !in hidden }.ifEmpty { set.lines }
            val visible = shown.mapTo(LinkedHashSet()) { it.key }
            val start = set.tMin!!
            val end = set.tMax!!
            val old = viewport
            val vp = if (old != null) old.withData(start, end) else screen.initialViewport(start, end)
            viewport = vp
            val chart = ChartState(series, visible, vp, null, null, emptyList(), env.locale, env.is24h, env.formatters, slots)
            return GraphScreenState.Ready(chart, entries.first().key.range)
        }
        if (entries.isEmpty() || statuses.any { it == CompareStatus.LOADING }) return GraphScreenState.Loading
        val failed = entries.indices.filter { statuses[it] == CompareStatus.ERROR || statuses[it] == CompareStatus.PAUSED }
        if (failed.isEmpty()) return GraphScreenState.Empty
        val paused = failed.all { statuses[it] == CompareStatus.PAUSED }
        return GraphScreenState.Error(paused, if (paused) failed.maxOf { entries[it].pauseLeftMs } else 0L)
    }

    companion object {
        private const val MEMO_SIZE = 2 * PaletteSlots.MAX_COMPARE
        private const val PREFIX = "dev:"

        /** The series id of device [idx] in a compare chart. */
        @JvmStatic
        fun id(idx: Int): String = "$PREFIX$idx"

        /** The idx of the series id [id]; 0 when it is not a device's. */
        @JvmStatic
        fun idxOf(id: String): Int = if (id.startsWith(PREFIX)) id.substring(PREFIX.length).toIntOrNull() ?: 0 else 0
    }
}
