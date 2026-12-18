package nl.hnogames.domoticz.ui.graph

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.DeviceJson
import nl.hnogames.domoticz.ui.device.SparkKey
import nl.hnogames.domoticz.ui.device.detail.CustomRange
import nl.hnogames.domoticz.ui.device.detail.DomoticzGraphFetcher
import nl.hnogames.domoticz.ui.device.detail.GraphState
import nl.hnogames.domoticz.ui.device.detail.GraphStore
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import java.util.ArrayList

/** What the compare screen draws: the ranges offered, the one [selected] (with its [custom] text for [ScreenRange.CUSTOM]) and the [result]. */
class CompareFrame(val selected: ScreenRange, val available: List<ScreenRange>, val custom: String?, val result: CompareResult)

/** The devices the picker offers (those of one kind, see [CompareKind]) and the idxs chosen now. */
class CompareChoices(val candidates: List<CompareCandidate>, val selected: List<Int>)

/**
 * The compare screen: its own [GraphStore] (a key per device, the same range for all), the [CompareScreenModel] and the selection.
 * Scoped to the activity, so a rotation keeps all. One device failing is that device's state only; the others keep drawing.
 * Main thread only.
 */
class GraphCompareViewModel(private val app: Application) : AndroidViewModel(app) {
    val store = GraphStore(
        DomoticzGraphFetcher(app),
        { SystemClock.elapsedRealtime() },
        { serverKey() },
        keepAllRows = true,
        maxSettled = 2 * PaletteSlots.MAX_COMPARE
    )

    private val _frame = MutableLiveData<CompareFrame>()
    val frame: LiveData<CompareFrame> get() = _frame

    private val _picker = MutableLiveData<CompareChoices?>()

    /** Set when the picker is to open (cleared by [pickerShown]): the fragment shows it once, so a rotation does not open a second. */
    val picker: LiveData<CompareChoices?> get() = _picker

    private val main = Handler(Looper.getMainLooper())
    private val recheck = Runnable { refresh() }
    private val formatters = TimeFormatters { l, skeleton -> DateFormat.getBestDateTimePattern(l, skeleton) }
    private var env = ChartEnv(formatters = formatters)

    private var args: CompareArgs? = null
    private var model: CompareScreenModel? = null
    private var available: List<ScreenRange> = emptyList()
    private var screen = ScreenRange.DAY
    private var custom: String? = null
    private var selection: List<Int> = emptyList()
    private var candidates: List<CompareCandidate>? = null
    private var candidatesFailed = false
    private var loadingCandidates = false
    private var pickerWanted = false
    private var cleared = false
    private val deviceFetched = HashSet<Int>()

    /** The window of the chart (see [CompareScreenModel.viewport]); the fragment applies it with every frame. */
    val viewport: Viewport? get() = model?.viewport

    /** The idxs compared now, in order. */
    val selectedIdxs: List<Int> get() = selection

    /** The graph sensor of the screen ("temp", ...). */
    val type: String get() = args?.type ?: "temp"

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
    fun init(args: CompareArgs) {
        if (this.args != null) return
        this.args = args
        available = ScreenRange.available(args.type)
        screen = ScreenRange.resolve(args.range, args.type)
        selection = args.idxs
        model = CompareScreenModel(args.type, tempSign(), env, windSign())
        store.setListener(this) { _, _ -> refresh() }
        loadCandidates()
        refresh()
    }

    private fun loadCandidates() {
        if (loadingCandidates) return
        loadingCandidates = true
        candidatesFailed = false
        CompareDeviceLoader.load(app) { list ->
            loadingCandidates = false
            if (cleared) return@load
            candidates = list
            candidatesFailed = list == null
            // no device chosen yet: the picker comes first
            if (list != null && selection.isEmpty()) pickerWanted = true
            offerPicker()
            refresh()
        }
    }

    /** The devices the picker gave (cleaned like the extras); nothing chosen changes nothing. */
    fun onPicked(idxs: IntArray?) {
        val picked = CompareArgs.clean(idxs)
        if (picked.isEmpty() || picked == selection) return
        selection = picked
        refresh()
    }

    /** Asks for the picker (the Devices menu item); it opens when the device list is there. */
    fun openPicker() {
        pickerWanted = true
        if (candidates == null && !loadingCandidates) loadCandidates()
        offerPicker()
    }

    /** The picker is open now: do not offer it again. */
    fun pickerShown() {
        pickerWanted = false
        _picker.value = null
    }

    private fun offerPicker() {
        if (!pickerWanted) return
        val all = candidates ?: return
        val kind = all.firstOrNull { it.idx == selection.firstOrNull() }?.kind ?: CompareKind.of(type, null, null)
        _picker.value = CompareChoices(CompareCandidates.ofKind(all, kind), selection)
    }

    private fun fetchDevice(idx: Int) {
        if (!deviceFetched.add(idx)) return
        try {
            StaticHelper.getDomoticz(app).getDevice(object : DevicesReceiver {
                override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {}

                override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {
                    if (cleared || mDevicesInfo == null) return
                    try {
                        model?.setDevice(idx, DeviceJson.parse(mDevicesInfo.jsonObject))
                        refresh()
                    } catch (_: Exception) {
                        // the device is a help for units; the graph does without
                    }
                }

                override fun onError(error: Exception?) {}
            }, idx, false)
        } catch (_: Exception) {
        }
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

    /** Chooses the metric (series id) of the chart. */
    fun selectMetric(id: String) {
        if (model?.selectMetric(id) == true) refresh()
    }

    /** Shows or hides the device [idx]; the last visible one stays. */
    fun toggleDevice(idx: Int) {
        if (model?.toggleDevice(idx) == true) refresh()
    }

    /** Whether device [idx] is shown now (for a chip that was refused). */
    fun isVisible(idx: Int): Boolean = _frame.value?.result?.devices?.firstOrNull { it.idx == idx }?.visible ?: true

    /** The retry button: asks again for the devices that failed (and for the device list, when that failed). */
    fun retry() {
        if (candidatesFailed || (candidates == null && !loadingCandidates)) loadCandidates()
        for (k in keys()) {
            val s = store.state(k)
            if (s == GraphState.Error || s == GraphState.Paused) store.retry(k)
        }
        refresh()
    }

    /** The user zoomed or panned: only the window changes. */
    fun onViewport(v: Viewport) {
        model?.setViewport(v)
    }

    private fun keys() = selection.map { store.key(SparkKey(it, type), screen.fetchRange, custom) }

    private fun refresh() {
        val m = model ?: return
        val names = candidates.orEmpty().associate { it.idx to it.name }
        var pausedLeft = 0L
        val entries = selection.map { idx ->
            fetchDevice(idx)
            val k = store.key(SparkKey(idx, type), screen.fetchRange, custom)
            val state = store.state(k)
            val left = store.pauseLeftMs(k.serverKey)
            if (state == GraphState.Paused) pausedLeft = maxOf(pausedLeft, left)
            CompareEntry(idx, names[idx] ?: "#$idx", k, state, left)
        }
        main.removeCallbacks(recheck)
        if (pausedLeft > 0L) main.postDelayed(recheck, pausedLeft + 50L)
        val result = m.update(screen, entries)
        _frame.value = CompareFrame(screen, available, custom, if (selection.isEmpty()) noSelection() else result)
    }

    /** No device chosen yet: loading while the device list is on its way, an error when it could not be had, else nothing to show. */
    private fun noSelection(): CompareResult {
        val content = when {
            candidatesFailed -> GraphScreenState.Error(false, 0L)
            candidates == null -> GraphScreenState.Loading
            else -> GraphScreenState.Empty
        }
        return CompareResult(content, emptyList(), null, emptyList(), 0, emptyMap())
    }

    private fun serverKey(): String =
        runCatching { StaticHelper.getServerUtil(app).activeServer.serverUniqueId }.getOrNull().orEmpty()

    private fun tempSign(): String? =
        runCatching { StaticHelper.getServerUtil(app).activeServer.getConfigInfo(app)?.tempSign }.getOrNull()

    private fun windSign(): String? =
        runCatching { StaticHelper.getServerUtil(app).activeServer.getConfigInfo(app)?.windSign }.getOrNull()

    override fun onCleared() {
        cleared = true
        main.removeCallbacks(recheck)
        store.clearListener(this)
        store.close()
    }
}
