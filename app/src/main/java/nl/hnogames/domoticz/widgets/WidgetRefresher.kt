package nl.hnogames.domoticz.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import nl.hnogames.domoticz.ui.device.detail.GraphRows
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.widgets.data.WidgetEntity
import nl.hnogames.domoticz.widgets.data.WidgetStore
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Containers.GraphPointInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.GraphDataReceiver
import nl.hnogames.domoticzapi.Interfaces.ScenesReceiver
import java.util.ArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Cache first: every widget is drawn from Room at once, then the device is fetched on the widget's own server.
 * A success stores the raw JSON; a failure keeps the cache and only records the attempt, so the widget shows its
 * last data (marked stale) and never falls back to a placeholder when it has a cache.
 */
object WidgetRefresher {
    private const val TAG = "WidgetRefresher"

    /** Every fetch still open after this is recorded as a timeout (goAsync window). */
    private const val FETCH_TIMEOUT_MS = 8_500L

    /** [onFinished] is always called by now: it is the end of the goAsync window of the broadcast. */
    private const val TOTAL_TIMEOUT_MS = 9_000L

    /** Limits for the background worker, which has no 10 s broadcast window. */
    const val WORKER_FETCH_TIMEOUT_MS = 14_000L
    const val WORKER_TOTAL_TIMEOUT_MS = 15_000L

    private val main = Handler(Looper.getMainLooper())

    /**
     * Draws [widgetIds] from the cache without fetching (size changes, and the start of a refresh). The upsell
     * replaces the content for a free user; [premium] skips the lookup when the caller already has it.
     */
    @JvmStatic
    fun redraw(context: Context, widgetIds: IntArray, onFinished: Runnable?, premium: WidgetPremium? = null) {
        val app = context.applicationContext
        val withStatus = WidgetPremiumCallback { status ->
            WidgetStore.execute {
                try {
                    val snapshot = WidgetDomoticz.snapshot(app)
                    val action = WidgetGate.actionFor(status)
                    for (id in widgetIds) drawFromStore(app, id, snapshot, action)
                } finally {
                    onFinished?.let { main.post(it) }
                }
            }
        }
        if (premium != null) withStatus.onResolved(premium) else WidgetEntitlement.resolve(withStatus)
    }

    /**
     * Cache draw, then a fetch per widget (premium only: a free user gets the upsell, an unknown status the cache
     * and nothing else). [onFinished] runs once, on the main thread, after the last widget.
     */
    @JvmStatic
    fun refresh(context: Context, widgetIds: IntArray, onFinished: Runnable?) =
        run(context, widgetIds, true, FETCH_TIMEOUT_MS, TOTAL_TIMEOUT_MS, onFinished)

    /**
     * The shared core: used from goAsync ([refresh], 9 s) and from [WidgetRefreshWorker] (longer limits). Draws from
     * the cache, fetches, and calls [onFinished] exactly once, on whichever thread finishes last or on the main
     * thread at [totalTimeoutMs]. Unless [force], a widget attempted less than [RefreshPolicy.MIN_INTERVAL_MS] ago
     * is only redrawn.
     */
    @JvmStatic
    fun run(
        context: Context, widgetIds: IntArray, force: Boolean,
        fetchTimeoutMs: Long, totalTimeoutMs: Long, onFinished: Runnable?
    ) {
        val app = context.applicationContext
        val batch = RefreshBatch(onFinished) { Log.e(TAG, "onFinished callback failed", it) }
        val start = SystemClock.elapsedRealtime()
        main.postDelayed({ batch.finish() }, totalTimeoutMs)
        WidgetEntitlement.resolve { status ->
            WidgetStore.execute { refreshWith(app, widgetIds, batch, status, start, force, fetchTimeoutMs) }
        }
    }

    private fun refreshWith(
        app: Context, widgetIds: IntArray, batch: RefreshBatch, status: WidgetPremium, start: Long,
        force: Boolean, fetchTimeoutMs: Long
    ) {
        val action = WidgetGate.actionFor(status)
        val jobs = ArrayList<Job>()
        try {
            val snapshot = WidgetDomoticz.snapshot(app)
            val dao = WidgetStore.dao(app)
            for (id in widgetIds) {
                val entity = dao.getWidget(id)
                val resolution = entity?.let { snapshot.resolve(it.serverId, it.serverName) }
                draw(app, id, entity, resolution, action)
                if (WidgetGate.mayFetch(status) && entity != null && resolution?.server != null &&
                    RefreshPolicy.shouldRefresh(
                        entity.lastAttemptAt, System.currentTimeMillis(), force, entity.kind,
                        // a graph cache that does not decode shows Loading: it must not wait out the graph interval
                        cacheUsable = !WidgetKind.isGraph(entity.kind) || GraphWidgetCache.decode(entity.cacheJson) != null
                    )
                ) {
                    jobs.add(Job(app, entity, resolution, batch))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Drawing widgets from the cache failed", e)
        }
        batch.expect(jobs.size)
        if (jobs.isEmpty()) {
            batch.finish()
            return
        }
        main.post { jobs.forEach { it.start() } }
        // the entitlement lookup may have used some of the window
        val left = (fetchTimeoutMs - (SystemClock.elapsedRealtime() - start)).coerceAtLeast(0L)
        main.postDelayed({ jobs.forEach { it.fail(WidgetErrors.TIMEOUT) } }, left)
    }

    /**
     * One device or scene fetch on [server]; [success] gets the raw cache JSON, [failure] a [WidgetErrors] code. Exactly
     * one of them is called, unless the server never answers (callers bound that themselves). Main thread.
     */
    internal fun fetchJson(
        app: Context, isScene: Boolean, idx: Int, server: ServerInfo,
        success: (String) -> Unit, failure: (Int) -> Unit
    ) {
        try {
            val domoticz = WidgetDomoticz.forServer(app, server)
            if (isScene) {
                domoticz.getScene(object : ScenesReceiver {
                    override fun onReceiveScenes(scenes: ArrayList<SceneInfo>?) {}

                    override fun onReceiveScene(scene: SceneInfo?) {
                        val json = scene?.let { WidgetCache.cacheJson(it) }
                        if (json != null) success(json) else failure(WidgetErrors.NO_DATA)
                    }

                    override fun onError(error: Exception?) = failure(WidgetErrors.NETWORK)
                }, idx)
            } else {
                domoticz.getDevice(object : DevicesReceiver {
                    override fun onReceiveDevices(devices: ArrayList<DevicesInfo>?) {}

                    override fun onReceiveDevice(device: DevicesInfo?) {
                        val json = device?.let { WidgetCache.cacheJson(it) }
                        if (json != null) success(json) else failure(WidgetErrors.NO_DATA)
                    }

                    override fun onError(error: Exception?) = failure(WidgetErrors.NETWORK)
                }, idx, false)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Fetch for widget idx $idx failed to start", e)
            failure(WidgetErrors.UNKNOWN)
        }
    }

    /**
     * One graph fetch on [server] for the graph widget [entity]: [success] gets the [GraphWidgetCache] text, [failure] a
     * [WidgetErrors] code (NO_DATA for a spec that cannot be read or a server without data). Exactly one of them is
     * called, unless the server never answers. Main thread; the mapping runs on the store thread.
     */
    internal fun fetchGraphJson(
        app: Context, entity: WidgetEntity, server: ServerInfo,
        success: (String) -> Unit, failure: (Int) -> Unit
    ) {
        val spec = GraphWidgetSpec.parse(entity.customValue)
        if (spec == null) {
            failure(WidgetErrors.NO_DATA)
            return
        }
        try {
            WidgetDomoticz.forServer(app, server).getGraphData(entity.entityIdx, spec.range.param, spec.sensor, object : GraphDataReceiver {
                override fun onReceive(mGraphList: ArrayList<GraphPointInfo>?) {
                    WidgetStore.execute {
                        val json = try {
                            val config = server.getConfigInfo(app)
                            GraphWidgetData.cacheJson(GraphRows.rows(mGraphList), spec, config?.tempSign, config?.windSign)
                        } catch (e: Exception) {
                            Log.e(TAG, "Mapping the graph of widget idx ${entity.entityIdx} failed", e)
                            null
                        }
                        if (json != null) success(json) else failure(WidgetErrors.NO_DATA)
                    }
                }

                override fun onError(error: Exception?) =
                    failure(if (error is NullPointerException) WidgetErrors.NO_DATA else WidgetErrors.NETWORK)
            })
        } catch (e: Exception) {
            Log.e(TAG, "Graph fetch for widget idx ${entity.entityIdx} failed to start", e)
            failure(WidgetErrors.UNKNOWN)
        }
    }

    /**
     * Draws [device] (the optimistic next state, or the cached one with a [notice] after a failed command) on the
     * content screen of [widgetId], whatever the cache says. Store thread.
     */
    internal fun drawDevice(app: Context, widgetId: Int, device: DevicesInfo, notice: String?) {
        try {
            val entity = WidgetStore.dao(app).getWidget(widgetId) ?: return
            val awm = AppWidgetManager.getInstance(app)
            val state = WidgetScreens.decide(
                configPresent = true, serverResolvable = true, cacheJson = entity.cacheJson,
                cachedAt = entity.cachedAt, lastAttemptAt = entity.lastAttemptAt,
                lastErrorCode = entity.lastErrorCode, now = System.currentTimeMillis()
            )
            awm.updateAppWidget(widgetId, WidgetRenderer.render(app, awm, widgetId, entity, state, device, notice))
        } catch (e: Exception) {
            Log.e(TAG, "Drawing widget $widgetId failed", e)
        }
    }

    /** Redraws from the store with the current gate action (store thread). */
    internal fun drawStored(app: Context, widgetId: Int, action: WidgetGateAction) =
        drawFromStore(app, widgetId, WidgetDomoticz.snapshot(app), action)

    private fun drawFromStore(app: Context, widgetId: Int, snapshot: WidgetDomoticz.Snapshot, action: WidgetGateAction) {
        val entity = WidgetStore.dao(app).getWidget(widgetId)
        draw(app, widgetId, entity, entity?.let { snapshot.resolve(it.serverId, it.serverName) }, action)
    }

    private fun draw(app: Context, widgetId: Int, entity: WidgetEntity?, resolution: ServerResolution?, action: WidgetGateAction) {
        // a graph widget's cache is not a device: it must never reach WidgetCache.deviceFrom
        if (entity != null && WidgetKind.isGraph(entity.kind)) {
            drawGraph(app, widgetId, entity, resolution, action)
            return
        }
        try {
            val awm = AppWidgetManager.getInstance(app)
            val device = entity?.let { WidgetCache.deviceFrom(it.cacheJson, it.isScene) }
            val state = WidgetScreens.decide(
                configPresent = entity != null,
                serverResolvable = entity == null || resolution?.server != null,
                cacheJson = if (device != null) entity?.cacheJson else null,
                cachedAt = entity?.cachedAt ?: 0L,
                lastAttemptAt = entity?.lastAttemptAt ?: 0L,
                lastErrorCode = entity?.lastErrorCode ?: WidgetErrors.NONE,
                now = System.currentTimeMillis(),
                upsell = action == WidgetGateAction.UPSELL
            )
            awm.updateAppWidget(widgetId, WidgetRenderer.render(app, awm, widgetId, entity, state, device))
        } catch (e: Exception) {
            Log.e(TAG, "Drawing widget $widgetId failed", e)
        }
    }

    /** A graph widget from its cache: the chart, or the upsell, configure, waiting or server missing screen. */
    private fun drawGraph(app: Context, widgetId: Int, entity: WidgetEntity, resolution: ServerResolution?, action: WidgetGateAction) {
        try {
            val tap = GraphWidgetTap.target(
                securityEnabled = SharedPrefUtil(app).isStartupSecurityEnabled,
                pinnedIsActive = WidgetDomoticz.snapshot(app).isActive(resolution?.server)
            )
            GraphWidgetRenderer.update(
                app, AppWidgetManager.getInstance(app), widgetId, entity,
                serverResolvable = resolution?.server != null, upsell = action == WidgetGateAction.UPSELL, tap = tap
            )
        } catch (e: Exception) {
            Log.e(TAG, "Drawing graph widget $widgetId failed", e)
        }
    }

    /** One widget's fetch. Whichever of success, failure or timeout comes first wins. */
    private class Job(
        private val app: Context,
        private val entity: WidgetEntity,
        private val resolution: ServerResolution,
        private val batch: RefreshBatch
    ) {
        private val done = AtomicBoolean(false)

        /** Main thread. */
        fun start() {
            if (WidgetKind.isGraph(entity.kind)) fetchGraphJson(app, entity, resolution.server!!, ::succeed, ::fail)
            else fetchJson(app, entity.isScene, entity.entityIdx, resolution.server!!, ::succeed, ::fail)
        }

        fun succeed(json: String) {
            if (!done.compareAndSet(false, true)) return
            WidgetStore.execute {
                try {
                    val dao = WidgetStore.dao(app)
                    // reconfigured while the fetch ran: this answer belongs to the old pick
                    if (!RefreshPolicy.mayWrite(entity, dao.getWidget(entity.widgetId))) {
                        drawUpdated()
                        return@execute
                    }
                    val now = System.currentTimeMillis()
                    dao.updateCache(entity.widgetId, json, now)
                    dao.markAttempt(entity.widgetId, now, WidgetErrors.NONE)
                    if (resolution.legacy && resolution.pinId != null) {
                        dao.pinServer(entity.widgetId, resolution.pinId, resolution.pinName)
                    }
                    drawUpdated()
                } finally {
                    batch.oneDone()
                }
            }
        }

        fun fail(code: Int) {
            if (!done.compareAndSet(false, true)) return
            WidgetStore.execute {
                try {
                    val dao = WidgetStore.dao(app)
                    if (RefreshPolicy.mayWrite(entity, dao.getWidget(entity.widgetId))) {
                        dao.markAttempt(entity.widgetId, System.currentTimeMillis(), code)
                    }
                    drawUpdated()
                } finally {
                    batch.oneDone()
                }
            }
        }

        private fun drawUpdated() {
            val dao = WidgetStore.dao(app)
            val fresh = dao.getWidget(entity.widgetId) ?: return // removed while fetching
            // pinned now if it was a legacy row, so the resolution only has to say the server is there
            draw(app, fresh.widgetId, fresh, resolution, WidgetGateAction.NORMAL)
        }
    }
}
