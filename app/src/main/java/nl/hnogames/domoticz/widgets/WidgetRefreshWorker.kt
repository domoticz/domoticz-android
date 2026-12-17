package nl.hnogames.domoticz.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Background refresh of all widgets (periodic and one-time, see [WidgetScheduler]). Runs the same core as the
 * goAsync path ([WidgetRefresher.run]) with longer limits and waits for it on the worker thread.
 *
 * It draws with AppWidgetManager.updateAppWidget only and never sends a broadcast: a broadcast would reach
 * onUpdate, which enqueues work again (see the loop note in [WidgetScheduler]). It always returns success so a
 * failed fetch (recorded on the widget as stale) does not cause WorkManager retries.
 */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        try {
            val ids = AppWidgetManager.getInstance(applicationContext)
                .getAppWidgetIds(ComponentName(applicationContext, DomoticzWidget::class.java))
            if (ids.isEmpty()) return Result.success()
            val force = inputData.getBoolean(WidgetScheduler.KEY_FORCE, false)
            val latch = CountDownLatch(1)
            WidgetRefresher.run(
                applicationContext, ids, force,
                WidgetRefresher.WORKER_FETCH_TIMEOUT_MS, WidgetRefresher.WORKER_TOTAL_TIMEOUT_MS,
                Runnable { latch.countDown() }
            )
            // the core finishes by its own total timeout; the extra second only guards a lost callback
            latch.await(WidgetRefresher.WORKER_TOTAL_TIMEOUT_MS + 1_000L, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (e: Exception) {
            Log.e(TAG, "Widget refresh failed", e)
        }
        return Result.success()
    }

    private companion object {
        const val TAG = "WidgetRefreshWorker"
    }
}
