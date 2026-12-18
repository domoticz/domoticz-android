package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.SparkKey
import nl.hnogames.domoticz.ui.device.spark.FetchOutcome
import nl.hnogames.domoticz.ui.device.spark.RawPoint
import nl.hnogames.domoticz.ui.device.spark.SparkPolicy

/** What a graph is of: one server, one device and sensor, one range. */
data class GraphKey(val serverKey: String, val idx: Int, val sensor: String, val range: GraphRange, val custom: String? = null) {
    /** The `range` value of the request: [custom] ("YYYY-MM-DDTYYYY-MM-DD", a user chosen period) when set, else the [range] param. */
    val requestRange: String get() = custom ?: range.param
}

sealed interface GraphState {
    data object Loading : GraphState

    /** The server has no (usable) data for this range. */
    data object Empty : GraphState

    /** The call failed (offline, timeout) or was not made. */
    data object Error : GraphState

    /** The server failed several times in a row and is left alone for a while: no retry until [GraphStore.pauseLeftMs] is 0. */
    data object Paused : GraphState

    /**
     * [field] is the row field that supplied the values (see [GraphSeries]). [rows] are the raw rows of a
     * [GraphRange.WEEK] graph (the energy screen builds its bars from them), or of every range when the store was made
     * with keepAllRows; empty otherwise.
     */
    data class Ready(
        val points: List<GraphPoint>,
        val stats: GraphStats,
        val field: String? = null,
        val rows: List<RawPoint> = emptyList(),
    ) : GraphState
}

fun interface GraphFetcher {
    /** Asks for the graph of [key]; [onResult] is called once, on the main thread. */
    fun fetch(key: GraphKey, onResult: (FetchOutcome) -> Unit)
}

/**
 * The graphs of one detail sheet, by [GraphKey]: toggling the range back and forth, or rotating, shows what was fetched
 * and asks again for nothing. Lives in a ViewModel of the sheet; [close] (the sheet is gone for good) drops results still
 * on their way. Main thread only.
 *
 * Failures follow [SparkPolicy]: a failed key is not asked again for [SparkPolicy.ERROR_TTL_MS] (the user can retry), and
 * after [SparkPolicy.BREAKER_ERRORS] failures in a row of one server nothing is asked of it for [SparkPolicy.BREAKER_PAUSE_MS].
 * [now] must be monotonic.
 */
class GraphStore(
    private val fetcher: GraphFetcher,
    private val now: () -> Long,
    private val serverKey: () -> String,
    private val keepAllRows: Boolean = false,
    private val maxSettled: Int = Int.MAX_VALUE,
) {
    /** Access ordered: when more than [maxSettled] are kept the least recently used goes, with its failure time. */
    private val settled = object : LinkedHashMap<GraphKey, GraphState>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<GraphKey, GraphState>): Boolean {
            val drop = size > maxSettled
            if (drop) failedAt.remove(eldest.key)
            return drop
        }
    }
    private val failedAt = HashMap<GraphKey, Long>()
    private val inFlight = HashSet<GraphKey>()
    private val errors = HashMap<String, Int>()
    private val pausedUntil = HashMap<String, Long>()
    private var closed = false
    private var owner: Any? = null
    private var listener: ((GraphKey, GraphState) -> Unit)? = null

    /** The range name the user chose in this sheet, kept over a rotation; null until a choice is made. */
    var selectedRange: String? = null

    /** With [custom] the key's range is [CustomRange.semantics] of it (the [range] given is not used). */
    fun key(spark: SparkKey, range: GraphRange, custom: String? = null) =
        GraphKey(serverKey(), spark.idx, spark.sensor, if (custom != null) CustomRange.semantics(custom) else range, custom)

    /** A custom key that is not a valid period: answered [GraphState.Error] at once, never fetched, never counted. */
    private fun invalid(key: GraphKey) = key.custom != null && CustomRange.parse(key.custom) == null

    /** The state of [key]; starts the fetch when nothing is known (or an old failure has expired) and the server is not paused. */
    fun state(key: GraphKey): GraphState {
        if (closed) return GraphState.Loading
        if (invalid(key)) return GraphState.Error
        settled[key]?.let { s ->
            if (s != GraphState.Error || SparkPolicy.errorActive(now() - (failedAt[key] ?: 0L))) return if (s == GraphState.Error) errorOrPaused(key) else s
            settled.remove(key)
        }
        if (key in inFlight) return GraphState.Loading
        if (paused(key.serverKey)) return GraphState.Paused
        start(key)
        return GraphState.Loading
    }

    private fun errorOrPaused(key: GraphKey) = if (paused(key.serverKey)) GraphState.Paused else GraphState.Error

    /** Milliseconds until the paused server of [serverKey] is asked again; 0 when it is not paused. */
    fun pauseLeftMs(serverKey: String): Long {
        if (!paused(serverKey)) return 0L
        return ((pausedUntil[serverKey] ?: 0L) - now()).coerceAtLeast(1L)
    }

    /** Asks again for a failed [key] (the retry button); a paused server answers [GraphState.Paused]. */
    fun retry(key: GraphKey): GraphState {
        if (closed || key in inFlight) return GraphState.Loading
        if (invalid(key)) return GraphState.Error
        if (settled[key] != GraphState.Error) return state(key)
        if (paused(key.serverKey)) return GraphState.Paused
        settled.remove(key)
        failedAt.remove(key)
        start(key)
        return GraphState.Loading
    }

    /** [onState] hears every later result; one listener at a time (the section view in the sheet), [clearListener] only removes its own. */
    fun setListener(owner: Any, onState: (GraphKey, GraphState) -> Unit) {
        this.owner = owner
        listener = onState
    }

    fun clearListener(owner: Any) {
        if (this.owner === owner) {
            this.owner = null
            listener = null
        }
    }

    /** Forgets the settled results (not the requests on their way): the next [state] of a key asks again. Failure counts stay. */
    fun invalidate() {
        settled.clear()
        failedAt.clear()
    }

    /** The sheet is gone: results on their way are dropped. */
    fun close() {
        closed = true
        listener = null
        owner = null
    }

    private fun paused(server: String): Boolean {
        val until = pausedUntil[server] ?: return false
        if (now() < until) return true
        pausedUntil.remove(server)
        errors.remove(server)
        return false
    }

    private fun start(key: GraphKey) {
        inFlight.add(key)
        fetcher.fetch(key) { outcome -> if (!closed) finish(key, outcome) }
    }

    private fun finish(key: GraphKey, outcome: FetchOutcome) {
        if (!inFlight.remove(key)) return
        val state = when (outcome) {
            is FetchOutcome.Rows -> {
                errors.remove(key.serverKey)
                val series = GraphMath.series(outcome.rows, key.sensor, key.range)
                val points = series.points
                val stats = if (points.size >= 2) GraphMath.stats(points) else null
                when {
                    stats != null -> GraphState.Ready(points, stats, series.field, if (keepAllRows || key.range == GraphRange.WEEK) outcome.rows else emptyList())
                    // a sensor GraphMath does not know: the caller reads the rows itself
                    keepAllRows && outcome.rows.isNotEmpty() -> GraphState.Ready(emptyList(), GraphStats(Float.NaN, Float.NaN, Float.NaN, false), null, outcome.rows)
                    else -> GraphState.Empty
                }
            }
            is FetchOutcome.Failed ->
                if (outcome.noData) {
                    errors.remove(key.serverKey)
                    GraphState.Empty
                } else {
                    fail(key)
                    GraphState.Error
                }
            // the active server is another one now: nothing was asked, nothing is counted
            FetchOutcome.Dropped -> {
                failedAt[key] = now()
                GraphState.Error
            }
        }
        settled[key] = state
        listener?.invoke(key, if (state == GraphState.Error) errorOrPaused(key) else state)
    }

    private fun fail(key: GraphKey) {
        failedAt[key] = now()
        if (key.custom != null) return // a period the server cannot answer says nothing of the server
        val n = (errors[key.serverKey] ?: 0) + 1
        errors[key.serverKey] = n
        if (n >= SparkPolicy.BREAKER_ERRORS) pausedUntil[key.serverKey] = now() + SparkPolicy.BREAKER_PAUSE_MS
    }
}
