package nl.hnogames.domoticz.ui.device.spark

import android.app.Activity
import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.recyclerview.widget.RecyclerView
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.cache.JsonCacheManager
import nl.hnogames.domoticz.utils.SerializableManager
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.SparkKey
import nl.hnogames.domoticzapi.Containers.GraphPointInfo
import nl.hnogames.domoticzapi.Interfaces.GraphDataReceiver
import org.json.JSONArray
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The Android shell around [SparkRepository]: the graph call, the Room cache, the foreground and Data Saver state, and
 * the scroll gate. One per list adapter; the repository, with its memory cache and queue, is shared by all of them.
 *
 * A card asks for its sparkline through [request] when it is attached to the window. The cached series is drawn at
 * once; the repository is asked (and so a fetch may start) only when the list has been scroll-idle for
 * [IDLE_DELAY_MS].
 */
class SparkLoader(context: Context, private val serverKey: String) {
    private class Pending(val view: SparklineView, val key: SparkKey)

    private val app = context.applicationContext
    private val repo = repository(app)
    private val handler = Handler(Looper.getMainLooper())
    private val pending = LinkedHashMap<Any, Pending>()
    private val live = HashMap<SparkKey, Float>()
    // the holders that asked and are still attached: re-requested when the app returns or the data is stale
    private val attached = LinkedHashMap<Any, Pending>()
    private var startedActivities = 0
    private var idle = true
    private var destroyed = false
    private val flushTask = Runnable { flush() }

    /**
     * Whether the list is on screen: false while its page is a ViewPager neighbour or the fragment is paused. While it
     * is false nothing is requested; the owner calls [refresh] when the list becomes visible again.
     */
    @Volatile
    var visibleGate: (() -> Boolean)? = null

    private val activityCallbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
            // the app returns to the foreground: the cards that are attached ask again
            if (startedActivities++ == 0 && !destroyed) handler.post { refresh(false) }
        }

        override fun onActivityStopped(activity: Activity) {
            if (startedActivities > 0) startedActivities--
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }

    init {
        pruneOnce(app)
        (app as? Application)?.registerActivityLifecycleCallbacks(activityCallbacks)
    }

    /** The scroll listener of the list; install it with [RecyclerView.addOnScrollListener]. */
    val scrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
            idle = newState == RecyclerView.SCROLL_STATE_IDLE
            handler.removeCallbacks(flushTask)
            if (idle) handler.postDelayed(flushTask, IDLE_DELAY_MS)
        }
    }

    /** The current value of a device, appended to its series when that is at least 5 minutes newer. No fetch. */
    fun setLive(key: SparkKey, value: Float?) {
        if (value == null) live.remove(key) else live[key] = value
    }

    /** Shows what is known of [key] in [view] without any I/O: the memory cache with the live value. */
    fun show(view: SparklineView, key: SparkKey) {
        if (view.boundKey != key) {
            view.boundKey = key
            view.setSeries(null)
        }
        val known = repo.peek(requestKey(key)) ?: return
        view.setSeries(withLive(known, key))
    }

    /** Loads the sparkline of [key] into [view] for [owner] (the card holder), after the list is idle. */
    fun request(owner: Any, view: SparklineView, key: SparkKey) {
        if (destroyed) return
        // an earlier request of this holder (for another device) must not deliver into the reused view
        repo.cancel(owner)
        show(view, key)
        val p = Pending(view, key)
        pending[owner] = p
        attached[owner] = p
        scheduleFlush()
    }

    /**
     * Asks again for the attached cards: all of them ([staleOnly] false, the app came back) or only those whose series
     * in memory is past its TTL (the list was refreshed). The repository shares fetches and skips fresh data.
     */
    fun refresh(staleOnly: Boolean) {
        if (destroyed) return
        for ((owner, p) in attached) {
            if (pending.containsKey(owner)) continue
            if (staleOnly) {
                val known = repo.peek(requestKey(p.key)) ?: continue
                if (!SparkPolicy.shouldRefetch(p.key.sensor, known.ageMs, true, true, false)) continue
            }
            pending[owner] = p
        }
        if (pending.isNotEmpty()) scheduleFlush()
    }

    private fun scheduleFlush() {
        if (!idle) return
        handler.removeCallbacks(flushTask)
        handler.postDelayed(flushTask, IDLE_DELAY_MS)
    }

    fun cancel(owner: Any) {
        pending.remove(owner)
        attached.remove(owner)
        repo.cancel(owner)
    }

    fun cancelAll() {
        destroyed = true
        handler.removeCallbacks(flushTask)
        pending.clear()
        // the repository is shared with the other lists: only the work of this list's owners is dropped
        attached.keys.forEach { repo.cancel(it) }
        attached.clear()
        (app as? Application)?.unregisterActivityLifecycleCallbacks(activityCallbacks)
    }

    private fun flush() {
        if (destroyed || !idle) return
        if (visibleGate?.invoke() == false) return // the requests stay queued until refresh()
        val work = ArrayList(pending.entries)
        pending.clear()
        for ((owner, p) in work) {
            val rk = requestKey(p.key)
            repo.request(owner, rk) { result ->
                if (!destroyed && p.view.boundKey == p.key) p.view.setSeries(withLive(result, p.key))
            }
        }
    }

    private fun withLive(result: SparkResult, key: SparkKey): List<SparkPoint> {
        val v = live[key] ?: return result.series
        val last = result.series.lastOrNull() ?: return result.series
        return SparkMath.appendLive(result.series, v, last.t + result.ageMs)
    }

    private fun requestKey(key: SparkKey) = SparkRequestKey(serverKey, key.idx, key.sensor)

    companion object {
        const val IDLE_DELAY_MS = 300L
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val NEGATIVE_MS = SparkPolicy.NEGATIVE_TTL_MS

        private val io: Executor = Executors.newSingleThreadExecutor()
        private val pruned = AtomicBoolean(false)

        @Volatile
        private var shared: SparkRepository? = null

        private fun repository(app: Context): SparkRepository =
            shared ?: synchronized(this) {
                shared ?: build(app).also { shared = it }
            }

        private fun build(app: Context): SparkRepository {
            val main = Handler(Looper.getMainLooper())
            return SparkRepository(
                clock = { System.currentTimeMillis() },
                monotonic = { SystemClock.elapsedRealtime() },
                fetcher = DomoticzFetcher(app, io),
                store = RoomStore(app),
                env = AndroidEnvironment(app),
                io = io,
                main = { main.post(it) },
            )
        }

        /** Drops the cached series older than 24 hours (and old negative notes), once per app start. */
        private fun pruneOnce(app: Context) {
            if (!pruned.compareAndSet(false, true)) return
            io.execute {
                try {
                    val cache = RoomStore.manager(app)
                    cache.prune(RoomStore.PREFIX, DAY_MS)
                    cache.prune(RoomStore.NEG_PREFIX, NEGATIVE_MS)
                } catch (e: Exception) {
                    // the cache is only an optimisation
                }
            }
        }
    }

    /**
     * The graph call of the last 24 hours: `Domoticz.getGraphData(idx, "day", sensor)`. The call is made on the main
     * thread (Volley and [StaticHelper] expect that); the rows are turned into field maps on [io].
     */
    private class DomoticzFetcher(private val app: Context, private val io: Executor) : Fetcher {
        private val main = Handler(Looper.getMainLooper())

        override fun fetch(key: SparkRequestKey, onResult: (FetchOutcome) -> Unit) {
            main.post {
                try {
                    // the active server may have changed since the card asked: do not read another server's graph
                    if (StaticHelper.getServerUtil(app).activeServer.serverUniqueId != key.serverKey) {
                        onResult(FetchOutcome.Dropped)
                        return@post
                    }
                    StaticHelper.getDomoticz(app).getGraphData(key.idx, "day", key.sensor, object : GraphDataReceiver {
                        override fun onReceive(mGraphList: java.util.ArrayList<GraphPointInfo>?) {
                            val list = mGraphList.orEmpty()
                            io.execute {
                                try {
                                    onResult(FetchOutcome.Rows(list.map { raw(it) }))
                                } catch (e: Exception) {
                                    onResult(FetchOutcome.Failed(false))
                                }
                            }
                        }

                        override fun onError(error: Exception?) {
                            onResult(FetchOutcome.Failed(error is NullPointerException))
                        }
                    })
                } catch (e: Exception) {
                    onResult(FetchOutcome.Failed(false))
                }
            }
        }

        private fun raw(p: GraphPointInfo): RawPoint {
            val fields = HashMap<String, String?>()
            val json = p.jsonObject
            val names = json.keys()
            while (names.hasNext()) {
                val k = names.next()
                fields[k] = json.optString(k, null)
            }
            // the same fall-backs GraphPointInfo applies
            if (!fields.containsKey("v") && fields.containsKey("v_avg")) fields["v"] = fields["v_avg"]
            if (!fields.containsKey("u") && fields.containsKey("u_max")) fields["u"] = fields["u_max"]
            return RawPoint(p.dateTime, fields)
        }
    }

    /** The Room JSON cache: `spark:<server>:<idx>:<sensor>` holds `[[t,v],...]`, `sparkneg:...` marks a fetch with no data (errors are not stored). */
    private class RoomStore(private val app: Context) : SparkStore {
        override fun get(key: SparkRequestKey): SparkResult? {
            val aged = manager(app).getJsonWithAge(PREFIX + suffix(key)) ?: return null
            return try {
                val arr = JSONArray(aged.json)
                val series = ArrayList<SparkPoint>(arr.length())
                for (i in 0 until arr.length()) {
                    val p = arr.getJSONArray(i)
                    series.add(SparkPoint(p.getLong(0), p.getDouble(1).toFloat()))
                }
                if (series.isEmpty()) null else SparkResult(series, aged.ageMs)
            } catch (e: Exception) {
                null
            }
        }

        override fun put(key: SparkRequestKey, series: List<SparkPoint>) {
            val arr = JSONArray()
            for (p in series) arr.put(JSONArray().put(p.t).put(p.v.toDouble()))
            manager(app).saveJson(PREFIX + suffix(key), arr.toString())
            manager(app).removeCache(NEG_PREFIX + suffix(key))
        }

        override fun putNegative(key: SparkRequestKey) {
            manager(app).saveJson(NEG_PREFIX + suffix(key), "1")
        }

        override fun negativeAgeMs(key: SparkRequestKey): Long? =
            manager(app).getJsonWithAge(NEG_PREFIX + suffix(key))?.ageMs

        private fun suffix(key: SparkRequestKey) = "${key.serverKey}:${key.idx}:${key.sensor}"

        companion object {
            const val PREFIX = "spark:"
            const val NEG_PREFIX = "sparkneg:"

            /** The Room cache the rest of the app uses; one database instance. */
            fun manager(app: Context): JsonCacheManager = SerializableManager.getJsonCacheManager(app)
        }
    }

    private class AndroidEnvironment(private val app: Context) : SparkEnvironment {
        override fun isForeground() = AppController.isAppInForeground()

        override fun isDataSaver(): Boolean {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            // Data Saver limits this app only when it is on for the app and the current network is metered
            return cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED &&
                cm.isActiveNetworkMetered
        }
    }
}
