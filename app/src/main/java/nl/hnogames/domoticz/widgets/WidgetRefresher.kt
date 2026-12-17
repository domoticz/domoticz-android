package nl.hnogames.domoticz.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import nl.hnogames.domoticz.widgets.data.WidgetEntity
import nl.hnogames.domoticz.widgets.data.WidgetStore
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.ScenesReceiver
import java.util.ArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Cache first: every widget is drawn from Room at once, then the device is fetched on the widget's own server.
 * A success stores the raw JSON; a failure keeps the cache and only records the attempt, so the widget shows its
 * last data (marked stale) and never falls back to a placeholder when it has a cache.
 */
object WidgetRefresher {
    private const val TAG = "WidgetRefresher"

    /** Every fetch still open after this is recorded as a timeout. */
    private const val FETCH_TIMEOUT_MS = 8_500L

    /** [onFinished] is always called by now: it is the end of the goAsync window of the broadcast. */
    private const val TOTAL_TIMEOUT_MS = 9_000L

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
    fun refresh(context: Context, widgetIds: IntArray, onFinished: Runnable?) {
        val app = context.applicationContext
        val batch = Batch(onFinished)
        val start = SystemClock.elapsedRealtime()
        main.postDelayed({ batch.finish() }, TOTAL_TIMEOUT_MS)
        WidgetEntitlement.resolve { status -> WidgetStore.execute { refreshWith(app, widgetIds, batch, status, start) } }
    }

    private fun refreshWith(app: Context, widgetIds: IntArray, batch: Batch, status: WidgetPremium, start: Long) {
        val action = WidgetGate.actionFor(status)
        val jobs = ArrayList<Job>()
        try {
            val snapshot = WidgetDomoticz.snapshot(app)
            val dao = WidgetStore.dao(app)
            for (id in widgetIds) {
                val entity = dao.getWidget(id)
                val resolution = entity?.let { snapshot.resolve(it.serverId, it.serverName) }
                draw(app, id, entity, resolution, action)
                if (WidgetGate.mayFetch(status) && entity != null && resolution?.server != null) {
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
        val left = (FETCH_TIMEOUT_MS - (SystemClock.elapsedRealtime() - start)).coerceAtLeast(0L)
        main.postDelayed({ jobs.forEach { it.fail(WidgetErrors.TIMEOUT) } }, left)
    }

    private fun drawFromStore(app: Context, widgetId: Int, snapshot: WidgetDomoticz.Snapshot, action: WidgetGateAction) {
        val entity = WidgetStore.dao(app).getWidget(widgetId)
        draw(app, widgetId, entity, entity?.let { snapshot.resolve(it.serverId, it.serverName) }, action)
    }

    private fun draw(app: Context, widgetId: Int, entity: WidgetEntity?, resolution: ServerResolution?, action: WidgetGateAction) {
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

    /** Calls [onFinished] once when every job is done, or when the window is up, whichever is first. */
    private class Batch(private val onFinished: Runnable?) {
        private val remaining = AtomicInteger(Int.MAX_VALUE)
        private val finished = AtomicBoolean(false)

        fun expect(count: Int) {
            if (remaining.addAndGet(count - Int.MAX_VALUE) <= 0) finish()
        }

        fun oneDone() {
            if (remaining.decrementAndGet() <= 0) finish()
        }

        fun finish() {
            if (!finished.compareAndSet(false, true)) return
            try {
                onFinished?.run()
            } catch (e: Exception) {
                Log.e(TAG, "onFinished failed", e)
            }
        }
    }

    /** One widget's fetch. Whichever of success, failure or timeout comes first wins. */
    private class Job(
        private val app: Context,
        private val entity: WidgetEntity,
        private val resolution: ServerResolution,
        private val batch: Batch
    ) {
        private val done = AtomicBoolean(false)

        /** Main thread. */
        fun start() {
            try {
                val domoticz = WidgetDomoticz.forServer(app, resolution.server!!)
                if (entity.isScene) {
                    domoticz.getScene(object : ScenesReceiver {
                        override fun onReceiveScenes(scenes: ArrayList<SceneInfo>?) {}

                        override fun onReceiveScene(scene: SceneInfo?) {
                            val json = scene?.let { WidgetCache.cacheJson(it) }
                            if (json != null) succeed(json) else fail(WidgetErrors.NO_DATA)
                        }

                        override fun onError(error: Exception?) = fail(WidgetErrors.NETWORK)
                    }, entity.entityIdx)
                } else {
                    domoticz.getDevice(object : DevicesReceiver {
                        override fun onReceiveDevices(devices: ArrayList<DevicesInfo>?) {}

                        override fun onReceiveDevice(device: DevicesInfo?) {
                            val json = device?.let { WidgetCache.cacheJson(it) }
                            if (json != null) succeed(json) else fail(WidgetErrors.NO_DATA)
                        }

                        override fun onError(error: Exception?) = fail(WidgetErrors.NETWORK)
                    }, entity.entityIdx, false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Fetch for widget ${entity.widgetId} failed to start", e)
                fail(WidgetErrors.UNKNOWN)
            }
        }

        fun succeed(json: String) {
            if (!done.compareAndSet(false, true)) return
            WidgetStore.execute {
                try {
                    val dao = WidgetStore.dao(app)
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
                    WidgetStore.dao(app).markAttempt(entity.widgetId, System.currentTimeMillis(), code)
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
