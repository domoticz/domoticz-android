package nl.hnogames.domoticz.sensors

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

/** The periodic run and the run asked for now. WorkManager keeps both over a restart and an update. */
object SensorScheduler {
    const val PERIODIC_NAME = "phone_sensors"
    const val ONCE_NAME = "phone_sensors_now"
    const val KEY_FORCE = "force"
    private const val TAG = "SensorScheduler"

    private fun constraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Schedules as the store says: nothing while the feature is off. Unreadable data changes nothing. */
    fun apply(context: Context) {
        val state = SensorStore.of(context).state() ?: return
        try {
            val work = WorkManager.getInstance(context.applicationContext)
            if (!state.on) {
                work.cancelUniqueWork(PERIODIC_NAME)
                work.cancelUniqueWork(ONCE_NAME)
                return
            }
            val request = PeriodicWorkRequest.Builder(
                SensorWorker::class.java, state.intervalMinutes.toLong(), TimeUnit.MINUTES,
            ).setConstraints(constraints()).build()
            work.enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        } catch (e: Exception) {
            Log.e(TAG, "Scheduling failed: ${e.javaClass.simpleName}")
        }
    }

    /** A run as soon as there is a network; after the one which is going, if any. */
    fun runNow(context: Context, force: Boolean = false) {
        try {
            val request = OneTimeWorkRequest.Builder(SensorWorker::class.java)
                .setConstraints(constraints())
                .setInputData(Data.Builder().putBoolean(KEY_FORCE, force).build())
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(ONCE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        } catch (e: Exception) {
            Log.e(TAG, "Scheduling failed: ${e.javaClass.simpleName}")
        }
    }
}
