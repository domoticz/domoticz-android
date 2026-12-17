package nl.hnogames.domoticz.widgets

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Widget refresh scheduling on WorkManager, so refreshes survive process death and wait for a network.
 *
 * Loop risk: enqueuing work can enable/disable WorkManager's own receivers, which sends PACKAGE_CHANGED, which makes
 * the launcher send APPWIDGET_UPDATE, which runs onUpdate, which enqueues again. It ends because (1) the periodic work
 * is always enqueued with KEEP, so once pending it changes nothing; (2) [RefreshPolicy] skips fetches for a widget
 * attempted in the last 60 s; (3) [WidgetRefreshWorker] never broadcasts.
 *
 * One-time requests share one unique name: forced ones REPLACE, non-forced ones KEEP (see [policyFor]), so a
 * non-forced request never displaces a forced one.
 *
 * The one-time work is not expedited: before API 31 expedited work needs a foreground service notification
 * (getForegroundInfo), which is not worth it for a refresh that is also covered by the periodic one.
 */
object WidgetScheduler {
    private const val TAG = "WidgetScheduler"
    const val PERIODIC_NAME = "widget_refresh_periodic"
    const val ONCE_NAME = "widget_refresh_now"
    const val KEY_FORCE = "force"
    private const val PERIOD_MINUTES = 30L

    private fun constraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    @JvmStatic
    fun ensurePeriodic(context: Context) {
        try {
            val request = PeriodicWorkRequest.Builder(WidgetRefreshWorker::class.java, PERIOD_MINUTES, TimeUnit.MINUTES)
                .setConstraints(constraints())
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        } catch (e: Exception) {
            Log.e(TAG, "Scheduling the periodic widget refresh failed", e)
        }
    }

    /**
     * A non-forced request must never replace or cancel a forced one (the replacing worker would be debounced and the
     * forced refresh lost, or a running forced worker would be duplicated). So the single [ONCE_NAME] work uses KEEP for
     * non-forced and REPLACE for forced requests.
     */
    @JvmStatic
    fun policyFor(force: Boolean): ExistingWorkPolicy =
        if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP

    /** [force] bypasses the 60 s debounce (user action, purchase). */
    @JvmStatic
    @JvmOverloads
    fun refreshNow(context: Context, force: Boolean = false) {
        try {
            val request = OneTimeWorkRequest.Builder(WidgetRefreshWorker::class.java)
                .setConstraints(constraints())
                .setInputData(Data.Builder().putBoolean(KEY_FORCE, force).build())
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(ONCE_NAME, policyFor(force), request)
        } catch (e: Exception) {
            Log.e(TAG, "Scheduling the widget refresh failed", e)
        }
    }

    @JvmStatic
    fun cancelAll(context: Context) {
        try {
            val wm = WorkManager.getInstance(context.applicationContext)
            wm.cancelUniqueWork(PERIODIC_NAME)
            wm.cancelUniqueWork(ONCE_NAME)
        } catch (e: Exception) {
            Log.e(TAG, "Cancelling the widget refresh failed", e)
        }
    }
}
