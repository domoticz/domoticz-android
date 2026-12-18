package nl.hnogames.domoticz.ui.graph

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.preference.PreferenceManager
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.DeviceJson
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.device.SparkKey
import nl.hnogames.domoticz.ui.device.detail.CustomRange
import nl.hnogames.domoticz.ui.device.detail.DomoticzGraphFetcher
import nl.hnogames.domoticz.ui.device.detail.GraphKey
import nl.hnogames.domoticz.ui.device.detail.GraphState
import nl.hnogames.domoticz.ui.device.detail.GraphStore
import nl.hnogames.domoticz.ui.device.range.RangeBars
import nl.hnogames.domoticz.ui.device.range.RangeFormat
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import java.util.ArrayList

/** The extras of GraphActivity: device [idx], the [range] name (day, week, ...), the sensor [type], and optionally the user [ranges] (a flat RangeBars array) with their [rangesKey] and the device [title]. */
data class GraphArgs(val idx: Int, val range: String, val type: String, val ranges: String?, val rangesKey: String?, val title: String? = null) {
    companion object {
        fun from(extras: Bundle?) = GraphArgs(
            extras?.getInt("IDX") ?: 0,
            extras?.getString("RANGE") ?: "day",
            extras?.getString("TYPE") ?: "temp",
            extras?.getString("RANGES"),
            extras?.getString("RANGES_KEY"),
            extras?.getString("TITLE")
        )
    }
}

/** How the last year overlay is doing: [LOADING] its data is on the way, [READY] drawn (or not asked for), [UNAVAILABLE] it could not be had (the main chart is not affected). */
enum class LastYearStatus { LOADING, READY, UNAVAILABLE }

/** The "last year" chip: [offered] for this range, [on] when the user wants the overlay, and its [status]. */
class LastYearUi(val offered: Boolean, val on: Boolean, val status: LastYearStatus) {
    companion object {
        val NONE = LastYearUi(false, false, LastYearStatus.READY)
    }
}

/** What the screen draws: the ranges offered, the one [selected] ([ScreenRange.CUSTOM] with its [custom] text), the [content] and the [lastYear] chip. */
class GraphFrame(
    val selected: ScreenRange,
    val available: List<ScreenRange>,
    val custom: String?,
    val content: GraphScreenState,
    val lastYear: LastYearUi = LastYearUi.NONE
)

/** The numbers under the chart: [stats] of the first drawn series ([seriesId]) in the window, in its [unit]. */
class GraphStatsUi(val stats: SeriesStats?, val unit: String, val seriesId: String = "")

/**
 * The graph screen: the [GraphStore] (fetching and failure policy), the [GraphScreenModel] and the window of the chart. Scoped
 * to the activity, so a rotation keeps all. A gesture on the chart only updates the window and the stats ([onViewport]); every other
 * change posts a new [frame]. Main thread only.
 */
class GraphScreenViewModel(private val app: Application) : AndroidViewModel(app) {
    val store = GraphStore(
        DomoticzGraphFetcher(app),
        { SystemClock.elapsedRealtime() },
        { serverKey() },
        keepAllRows = true,
        maxSettled = 5
    )

    private val _frame = MutableLiveData<GraphFrame>()
    private val _stats = MutableLiveData<GraphStatsUi>()
    private var compareCandidates: List<CompareCandidate>? = null
    val frame: LiveData<GraphFrame> get() = _frame
    val stats: LiveData<GraphStatsUi> get() = _stats

    private val main = Handler(Looper.getMainLooper())
    private val recheck = Runnable { refresh() }
    private val formatters = TimeFormatters { l, skeleton -> DateFormat.getBestDateTimePattern(l, skeleton) }
    private var env = ChartEnv(formatters = formatters)
    private val thresholds = ThresholdStore(PrefValues())

    private var args: GraphArgs? = null
    private var model: GraphScreenModel? = null
    private var available: List<ScreenRange> = emptyList()
    private var screen = ScreenRange.DAY
    private var custom: String? = null
    private var key: GraphKey? = null
    private var lastReady: GraphScreenState.Ready? = null
    private var cleared = false
    private var bandsFromExtra = false
    private var lastYearOn = false
    private var lastYearKey: GraphKey? = null

    /** The window of the chart (see [GraphScreenModel.viewport]); the fragment applies it with every frame. */
    val viewport: Viewport? get() = model?.viewport

    /** The current threshold, null for none. */
    val threshold: Double? get() = model?.threshold

    /** The ids shown and all ids, for the legend. */
    val visibleIds: Set<String> get() = model?.visible.orEmpty()

    /** The locale and 12/24 hour setting of [context]; the chart is built again when they changed. */
    fun setEnvironment(context: Context) {
        val locale = ConfigurationCompat.getLocales(context.resources.configuration)[0] ?: java.util.Locale.getDefault()
        val is24h = DateFormat.is24HourFormat(context)
        if (locale == env.locale && is24h == env.is24h) return
        env = ChartEnv(locale, is24h, formatters)
        model?.let {
            it.env = env
            refresh()
        }
    }

    /** Starts the screen once; a second call (a rotation, the activity re-creating its fragment) changes nothing. */
    fun init(args: GraphArgs) {
        if (this.args != null) return
        this.args = args
        available = ScreenRange.available(args.type)
        screen = ScreenRange.resolve(args.range, args.type)
        val m = GraphScreenModel(args.type, tempSign(), env, windSign())
        model = m
        m.threshold = thresholds.read(serverKey(), args.idx)
        if (!args.ranges.isNullOrEmpty()) {
            val stops = RangeBars.parse(args.ranges, null)
            if (stops.isNotEmpty()) {
                m.setBands(stops, args.rangesKey)
                bandsFromExtra = true
            }
        }
        store.setListener(this) { k, _ -> if (k == key || k == lastYearKey) refresh() }
        fetchDevice(args.idx)
        refresh()
    }

    /**
     * Calls [onResult] with the devices of the kind of this one (itself included), loaded on the first call only (the device list is
     * not fetched just for opening a graph) and kept for the life of the screen; null when they could not be loaded.
     */
    fun withCompareCandidates(onResult: (List<CompareCandidate>?) -> Unit) {
        compareCandidates?.let { return onResult(it) }
        val idx = args?.idx ?: return onResult(null)
        CompareDeviceLoader.load(app) { list ->
            if (cleared) return@load
            val own = list?.let { CompareCandidates.sameKindAs(it, idx) }
            if (own != null) compareCandidates = own
            onResult(own)
        }
    }

    private fun fetchDevice(idx: Int) {
        try {
            StaticHelper.getDomoticz(app).getDevice(object : DevicesReceiver {
                override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {}

                override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {
                    if (cleared || mDevicesInfo == null) return
                    try {
                        applyDevice(mDevicesInfo)
                    } catch (_: Exception) {
                        // the device is a help for units and bands; the graph does without
                    }
                }

                override fun onError(error: Exception?) {}
            }, idx, false)
        } catch (_: Exception) {
        }
    }

    private fun applyDevice(d: DevicesInfo) {
        val m = model ?: return
        m.setDevice(DeviceJson.parse(d.jsonObject))
        if (!bandsFromExtra) {
            val ui = DeviceUiMapper(MapperConfig(), AndroidLabelSource).fromDevice(d)
            val bar = ui.rangeBar
            if (bar != null) m.setBands(bar.ranges, (ui.rangeFormat as? RangeFormat.Keyed)?.key)
        }
        refresh()
    }

    /** The range [r] of the toggle (not [ScreenRange.CUSTOM]: see [setCustom]). */
    fun selectRange(r: ScreenRange) {
        if (r == ScreenRange.CUSTOM || (r == screen && custom == null)) return
        screen = r
        custom = null
        refresh()
    }

    /** A user chosen period, as picked in the date range picker (UTC midnights). */
    fun setCustom(startUtcMs: Long, endUtcMs: Long) {
        val text = CustomRange.format(startUtcMs, endUtcMs)
        if (CustomRange.parse(text) == null) return
        screen = ScreenRange.CUSTOM
        custom = text
        refresh()
    }

    /** Turns the last year overlay on or off; ignored where it is not offered. */
    fun setLastYear(on: Boolean) {
        val want = on && GraphScreenModel.lastYearOffered(screen, custom)
        if (want == lastYearOn) return
        lastYearOn = want
        refresh()
    }

    /** Shows or hides series [id]; the last visible one stays. */
    fun toggle(id: String) {
        if (model?.toggle(id) == true) refresh()
    }

    /** Sets the threshold line (null clears) and saves it for this device. */
    fun setThreshold(value: Double?) {
        val a = args ?: return
        thresholds.write(serverKey(), a.idx, value)
        model?.threshold = value
        refresh()
    }

    /** The retry button: asks the store again for the failed key. */
    fun retry() {
        val k = key ?: return
        store.retry(k)
        refresh()
    }

    /** The user zoomed or panned: only the window and the stats change. */
    fun onViewport(v: Viewport) {
        val m = model ?: return
        m.setViewport(v)
        lastReady?.let { postStats(m, it, v) }
    }

    private fun refresh() {
        val a = args ?: return
        val m = model ?: return
        val k = store.key(SparkKey(a.idx, a.type), screen.fetchRange, custom)
        key = k
        val state = store.state(k)
        val left = store.pauseLeftMs(k.serverKey)
        val offered = GraphScreenModel.lastYearOffered(screen, custom)
        if (!offered) lastYearOn = false // the choice does not outlive the ranges that offer it
        // last year is asked for the period of this year's rows; its failure is only a note, the main chart does not wait for it
        var lyKey: GraphKey? = null
        var lyState: GraphState? = null
        if (lastYearOn && state is GraphState.Ready) {
            LastYear.window(state.rows)?.let { window ->
                lyKey = store.key(SparkKey(a.idx, a.type), screen.fetchRange, window)
                lyState = store.state(lyKey!!)
            }
        }
        lastYearKey = lyKey
        val content = m.update(k, screen, state, left, lyState, lyKey)
        main.removeCallbacks(recheck)
        if (content is GraphScreenState.Error && content.paused) main.postDelayed(recheck, left + 50L)
        lastReady = content as? GraphScreenState.Ready
        val ly = (content as? GraphScreenState.Ready)?.state?.lastYear.orEmpty()
        val lyStatus = when {
            !lastYearOn || content !is GraphScreenState.Ready -> LastYearStatus.READY
            lyState == GraphState.Loading -> LastYearStatus.LOADING
            ly.isEmpty() -> LastYearStatus.UNAVAILABLE
            else -> LastYearStatus.READY
        }
        _frame.value = GraphFrame(screen, available, custom, content, LastYearUi(offered, lastYearOn, lyStatus))
        val vp = m.viewport
        val ready = lastReady
        // the stats are sticky: outside Ready they are cleared, so a rotation cannot redeliver old numbers
        if (ready != null && vp != null) postStats(m, ready, vp) else _stats.value = GraphStatsUi(null, "")
    }

    private fun postStats(m: GraphScreenModel, ready: GraphScreenState.Ready, vp: Viewport) {
        val first = ready.state.drawn.firstOrNull()
        _stats.value = GraphStatsUi(m.stats(ready, vp), first?.unit.orEmpty(), first?.id.orEmpty())
    }

    private fun serverKey(): String =
        runCatching { StaticHelper.getServerUtil(app).activeServer.serverUniqueId }.getOrNull().orEmpty()

    private fun tempSign(): String? =
        runCatching { StaticHelper.getServerUtil(app).activeServer.getConfigInfo(app)?.tempSign }.getOrNull()

    private fun windSign(): String? =
        runCatching { StaticHelper.getServerUtil(app).activeServer.getConfigInfo(app)?.windSign }.getOrNull()

    /** The graph sensor of the screen ("temp", "counter", ...); "temp" before [init]. */
    val type: String get() = args?.type ?: "temp"

    /** The idx of the device of the screen, 0 before [init]. */
    val deviceIdx: Int get() = args?.idx ?: 0

    /** The device title of the screen (the TITLE extra), null when none. */
    val title: String? get() = args?.title?.takeIf { it.isNotBlank() }

    override fun onCleared() {
        cleared = true
        main.removeCallbacks(recheck)
        store.clearListener(this)
        store.close()
    }

    /** The default preferences, where the old graph kept `threshold_<idx>`. */
    private inner class PrefValues : ThresholdValues {
        private val prefs get() = PreferenceManager.getDefaultSharedPreferences(app)

        override fun get(key: String): Float? = try {
            if (prefs.contains(key)) prefs.getFloat(key, 0f) else null
        } catch (_: ClassCastException) {
            null
        }

        override fun put(key: String, value: Float) {
            prefs.edit().putFloat(key, value).apply()
        }
    }
}
