package nl.hnogames.domoticz.sensors

import android.content.Context
import android.util.Log
import nl.hnogames.domoticz.billing.EntitlementRepository
import kotlin.concurrent.thread

/**
 * Android gives some sensors only to an app which is on screen, and a periodic run rarely finds it there. So a run is
 * asked for when the app comes to the screen. So is one when the runs are overdue, or the last one could not reach the
 * server or failed: the user may be home again.
 */
object ForegroundRun {
    private const val TAG = "ForegroundRun"
    private const val MOST_MINUTES = 15
    private val APP_OPEN = listOf(
        PhoneSensor.LIGHT, PhoneSensor.AIR_PRESSURE, PhoneSensor.PROXIMITY, PhoneSensor.FOLD_STATE,
        PhoneSensor.STEPS, PhoneSensor.STEPS_TODAY,
    ) + PhoneSensor.values().filter { it.location }

    /** Not more often than every 15 minutes, or the interval when that is shorter. */
    fun due(state: SensorState, paused: Boolean, now: Long, up: Long = 0, boot: Int = 0): Boolean {
        if (!state.on) return false
        val wait = minOf(MOST_MINUTES, state.intervalMinutes) * 60_000L
        // not right after the failure: the run which follows it has that. The run itself keeps the pauses after failures.
        val again = (state.lastResult == SensorResult.NO_CONNECTION || state.lastResult == SensorResult.FAILED) &&
            now - state.lastResultAt !in 0 until wait &&
            PhoneSensor.values().any { SensorPolicy.sends(it, state.chosen(it), paused) }
        if (!again && APP_OPEN.none { SensorPolicy.sends(it, state.chosen(it), paused) } &&
            !SensorPolicy.overdue(state, paused, Moment(now, up, boot))
        ) return false
        return now - state.foregroundAt !in 0 until wait
    }

    /** Whether a sensor which tells where the phone is would be sent. */
    fun locates(state: SensorState?, paused: Boolean): Boolean = state != null && state.on &&
        PhoneSensor.values().any { it.location && SensorPolicy.sends(it, state.chosen(it), paused) }

    /**
     * The phone entered or left a place: a run is asked for when a sensor tells where it is. [done] is told when that
     * is over, on any thread.
     */
    @JvmStatic
    fun placeChanged(context: Context, done: Runnable) {
        val app = context.applicationContext
        try {
            if (locates(SensorStore.of(app).state(), EntitlementRepository.isPaused())) {
                SensorScheduler.runNow(app) { done.run() }
                return
            }
        } catch (e: Exception) {
            Log.e(TAG, "Start failed: ${e.javaClass.simpleName}")
        }
        done.run()
    }

    /** Returns at once: the app's start does not wait for it. */
    @JvmStatic
    fun start(context: Context) {
        val app = context.applicationContext
        thread {
            try {
                val store = SensorStore.of(app)
                val state = store.state() ?: return@thread
                if (!state.on) return@thread
                // also puts the periodic run back, should it be gone
                SensorScheduler.apply(app)
                val now = SensorStore.moment(app)
                if (due(state, EntitlementRepository.isPaused(), now.wall, now.up, now.boot) &&
                    store.setForegroundAt(now.wall)
                ) {
                    SensorScheduler.runNow(app)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Start failed: ${e.javaClass.simpleName}")
            }
        }
    }
}
