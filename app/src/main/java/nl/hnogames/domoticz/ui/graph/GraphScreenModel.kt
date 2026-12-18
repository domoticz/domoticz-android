package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.CustomRange
import nl.hnogames.domoticz.ui.device.detail.GraphKey
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.device.detail.GraphState
import nl.hnogames.domoticz.ui.device.range.RangeStop
import org.json.JSONObject
import java.util.Locale

/** What the graph screen shows. [Ready.state] has the window the model keeps ([GraphScreenModel.viewport]); [Ready.range] is what the chart is given. */
sealed interface GraphScreenState {
    data object Loading : GraphScreenState
    data object Empty : GraphScreenState
    data class Error(val paused: Boolean, val pauseLeftMs: Long) : GraphScreenState
    class Ready(val state: ChartState, val range: GraphRange) : GraphScreenState
}

/** How a [ChartState] is built on this device: the locale, 12/24 hour and the time label formatters (platform patterns on Android). */
class ChartEnv(val locale: Locale = Locale.getDefault(), val is24h: Boolean = true, val formatters: TimeFormatters = TimeFormatters())

/**
 * The state of the graph screen without Android: the store's answer to what is shown. The series of a key are mapped once
 * ([SeriesMapper], then [GraphUnits.fill]); the chips the user hid are kept over range changes; the window is kept for the
 * same key and range and starts fresh for another (or at the last hour for HOUR). Main thread only.
 */
class GraphScreenModel(
    private val sensor: String,
    private val tempSign: String?,
    var env: ChartEnv = ChartEnv(),
    private val windSign: String? = null
) {
    private class Mapped(val ready: GraphState.Ready, val deviceVersion: Int, val series: List<ChartSeries>)

    private val memo = object : LinkedHashMap<GraphKey, Mapped>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<GraphKey, Mapped>) = size > MEMO_SIZE
    }
    private var deviceJson: JSONObject? = null
    private var deviceVersion = 0
    private val hidden = HashSet<String>()
    private val shown = HashSet<String>()
    private var windowKey: Pair<GraphKey, ScreenRange>? = null

    /** The window of the chart; null until data came. Gestures set it with [setViewport]. */
    var viewport: Viewport? = null
        private set

    /** The threshold line value, on the left axis; null for none. */
    var threshold: Double? = null

    private var bandStops: List<RangeStop> = emptyList()
    private var bandKey: String? = null

    /** The device JSON the units come from; the series are mapped again with it. */
    fun setDevice(json: JSONObject?) {
        deviceJson = json
        deviceVersion++
    }

    /** The user ranges of the device and the RangeBars [key] they belong to. */
    fun setBands(stops: List<RangeStop>, key: String?) {
        bandStops = stops
        bandKey = key
    }

    /** The id of every series of the current data, for the legend; empty before data. */
    var seriesIds: List<String> = emptyList()
        private set

    /** The ids the chart shows given [series]: what the user chose, else what [AxisAssign.drawn] draws of all. */
    private fun visibleOf(series: List<ChartSeries>): Set<String> {
        val initial = AxisAssign.drawn(series, series.mapTo(HashSet()) { it.id }).mapTo(HashSet()) { it.id }
        val chosen = series.filter { s -> if (s.id in hidden) false else if (s.id in shown) true else s.id in initial }.mapTo(LinkedHashSet()) { it.id }
        // everything hidden by choices of another range: start from what is drawn
        return chosen.ifEmpty { initial }
    }

    /** The ids shown now, for the legend; same as the last [Ready] state. */
    var visible: Set<String> = emptySet()
        private set
    private var lastSeries: List<ChartSeries> = emptyList()

    /** Shows or hides [id]; false (nothing changed) when it is the last visible series, or unknown. */
    fun toggle(id: String): Boolean {
        if (id !in seriesIds) return false
        if (id in visible) {
            if (visible.size <= 1) return false
            hidden.add(id)
            shown.remove(id)
        } else {
            shown.add(id)
            hidden.remove(id)
        }
        visible = visibleOf(lastSeries)
        return true
    }

    fun setViewport(v: Viewport) {
        viewport = v
    }

    /**
     * The screen state for [state] of [key] shown as [screen]; [pauseLeftMs] is the wait of a paused server. [lastYear] is the
     * answer for last year's period [lastYearKey] (see [LastYear.window]): when it is ready its series become the overlays of the
     * chart, otherwise there are none.
     */
    fun update(
        key: GraphKey,
        screen: ScreenRange,
        state: GraphState,
        pauseLeftMs: Long = 0L,
        lastYear: GraphState? = null,
        lastYearKey: GraphKey? = null
    ): GraphScreenState {
        // another key or range, in whatever state it is shown, drops the window: coming back later starts fresh, never at a stale zoom
        if (windowKey != key to screen) {
            windowKey = key to screen
            viewport = null
        }
        return when (state) {
            GraphState.Loading -> GraphScreenState.Loading
            GraphState.Empty -> GraphScreenState.Empty
            GraphState.Error -> GraphScreenState.Error(false, 0L)
            GraphState.Paused -> GraphScreenState.Error(true, pauseLeftMs)
            is GraphState.Ready -> ready(key, screen, state, lastYear as? GraphState.Ready, lastYearKey)
        }
    }

    private fun mapped(key: GraphKey, state: GraphState.Ready): List<ChartSeries> =
        (memo[key]?.takeIf { it.ready === state && it.deviceVersion == deviceVersion }
            ?: Mapped(
                state, deviceVersion,
                GraphUnits.fill(SeriesMapper.map(state.rows, key.sensor, key.range, tempSign), sensor, deviceJson, windSign)
            ).also { memo[key] = it }).series

    /** Last year's series of [key] for the series [main]: mapped like them, shifted a year on ([LastYear.shifted]), only ids that [main] has and that can be drawn. */
    private fun overlays(key: GraphKey, state: GraphState.Ready, main: List<ChartSeries>): List<ChartSeries> {
        val ids = main.mapTo(HashSet()) { it.id }
        return mapped(key, state).filter { it.id in ids && it.size >= 2 }.map { LastYear.shifted(it) }
    }

    private fun ready(key: GraphKey, screen: ScreenRange, state: GraphState.Ready, lastYear: GraphState.Ready?, lastYearKey: GraphKey?): GraphScreenState {
        val series = mapped(key, state)
        if (series.none { it.size >= 2 }) return GraphScreenState.Empty
        seriesIds = series.map { it.id }
        lastSeries = series
        val vis = visibleOf(series)
        visible = vis
        val start = series.minOf { it.t[0] }
        val end = series.maxOf { it.t[it.size - 1] }
        val old = viewport
        val vp = if (old != null) old.withData(start, end) else screen.initialViewport(start, end)
        viewport = vp
        // the bands and the assignment depend on what is visible, so the state is built once to read its assignment
        val base = ChartState(series, vis, vp, null, null, emptyList(), env.locale, env.is24h, env.formatters)
        val bands = GraphBands.of(bandStops, bandKey, series, vis, base.assignment)
        val overlay = if (lastYear != null && lastYearKey != null) overlays(lastYearKey, lastYear, series) else emptyList()
        val chart = ChartState(series, vis, vp, threshold?.let { ChartThreshold(it, AxisSide.LEFT) }, bands, overlay, env.locale, env.is24h, env.formatters)
        return GraphScreenState.Ready(chart, key.range)
    }

    /** The numbers of the first drawn series in the window of [state]; null when nothing is drawn or the window holds no point. */
    fun stats(state: GraphScreenState.Ready, window: Viewport): SeriesStats? {
        val first = state.state.drawn.firstOrNull() ?: return null
        return ChartStats.of(first, state.range, window.start, window.end)
    }

    companion object {
        private const val MEMO_SIZE = 6

        /** Whether the "last year" overlay is offered for [screen] (with the period [custom] for [ScreenRange.CUSTOM]): week, month, year and long enough custom periods, never hour and day. */
        @JvmStatic
        fun lastYearOffered(screen: ScreenRange, custom: String?): Boolean = when (screen) {
            ScreenRange.HOUR, ScreenRange.DAY -> false
            ScreenRange.CUSTOM -> LastYear.offered(null, CustomRange.spanMs(custom))
            else -> LastYear.offered(screen.fetchRange)
        }
    }
}
