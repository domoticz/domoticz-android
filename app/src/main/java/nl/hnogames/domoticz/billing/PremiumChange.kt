package nl.hnogames.domoticz.billing

import nl.hnogames.domoticz.sensors.ActivityRegistration
import nl.hnogames.domoticz.routines.engine.RoutineLapsed
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.routines.engine.RoutineNotifications
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.sensors.CallStateReceiver
import nl.hnogames.domoticz.sensors.SensorEvents
import nl.hnogames.domoticz.sensors.SensorLapsed
import nl.hnogames.domoticz.sensors.SensorScheduler
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.speech.SpeechShortcut
import nl.hnogames.domoticz.ui.routines.AndroidStarterSideEffects
import nl.hnogames.domoticz.ui.routines.KindMaster
import nl.hnogames.domoticz.ui.routines.KindMasterPrefs

/**
 * What a pause of routines stops and a renewal starts again. Stored switches and routines are not changed. Which of the
 * two was last applied is kept, so a change that the process did not live to finish is done at its next start.
 */
internal class PauseTransition(
    private val applied: () -> Boolean,
    private val keep: (Boolean) -> Unit,
    /** The kinds whose switch is stored on. */
    private val stored: () -> Set<StarterKind>,
    private val forgetWifi: () -> Unit,
    private val follow: (before: Set<StarterKind>, after: Set<StarterKind>) -> Unit,
) {
    /** [atStart]: a new process, where a pause is applied again. */
    fun run(paused: Boolean, atStart: Boolean) {
        if (paused == applied() && !(paused && atStart)) return
        if (paused) {
            follow(stored(), emptySet())
        } else {
            // first, so that nothing is owed for a network left during the pause, and being on one is not joining it
            forgetWifi()
            follow(emptySet(), stored())
        }
        keep(paused)
    }
}

/** Main thread only. */
object PremiumChange {
    private const val TAG = "PremiumChange"
    private const val APPLIED = "applied_paused"
    private const val SENSORS_TOLD = "sensors_paused_notified"

    /** The screens in view, told after every change. */
    private val screens = mutableSetOf<Runnable>()

    @JvmStatic
    fun watch(screen: Runnable) {
        screens.add(screen)
    }

    @JvmStatic
    fun unwatch(screen: Runnable) {
        screens.remove(screen)
    }

    @JvmStatic
    fun run(context: Context, atStart: Boolean) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("entitlement", Context.MODE_PRIVATE)
        // before the transition notes the new state
        val wasPaused = prefs.getBoolean(APPLIED, false)
        try {
            PauseTransition(
                applied = { prefs.getBoolean(APPLIED, false) },
                keep = { prefs.edit().putBoolean(APPLIED, it).apply() },
                stored = { StarterKind.values().filter { KindMasterPrefs.isOn(app, it) }.toSet() },
                forgetWifi = { RoutineStore.of(app).forgetWifi() },
                follow = { before, after ->
                    KindMaster.follow(before, after, AndroidStarterSideEffects(app)) {
                        Log.w(TAG, "An effect failed: ${it.javaClass.simpleName}")
                    }
                },
            ).run(EntitlementRepository.isPaused(), atStart)
        } catch (e: Exception) {
            Log.w(TAG, "Could not apply the change: ${e.javaClass.simpleName}")
        }
        tellLapsed(app, prefs)
        SpeechShortcut.sync(app, false)
        CallStateReceiver.sync(app)
        ActivityRegistration.sync(app)
        SensorEvents.refresh(app)
        try {
            val state = SensorStore.of(app).state()
            if (SensorLapsed.resumed(wasPaused, EntitlementRepository.isPaused(), state)) SensorScheduler.runNow(app)
        } catch (e: Exception) {
            Log.w(TAG, "Could not send the sensors: ${e.javaClass.simpleName}")
        }
        screens.toList().forEach { it.run() }
    }

    /** One notification about what premium's end stopped, for routines and sensors together. */
    private fun tellLapsed(app: Context, prefs: SharedPreferences) {
        fun routines(also: String?): Boolean = try {
            RoutineLapsed.check(app, also)
        } catch (e: Exception) {
            Log.w(TAG, "Could not tell the user: ${e.javaClass.simpleName}")
            false
        }
        var asked = false
        try {
            SensorLapsed(
                told = { prefs.getBoolean(SENSORS_TOLD, false) },
                keep = { prefs.edit().putBoolean(SENSORS_TOLD, it).apply() },
                withdraw = { RoutineNotifications.sensorsResumed(app) },
            ).tell(
                premium = EntitlementRepository.isPremium(),
                paused = EntitlementRepository.isPaused(),
                state = SensorStore.of(app).state(),
                merged = { add ->
                    asked = true
                    routines(if (add) app.getString(R.string.sensors_paused_notice) else null)
                },
                alone = {
                    RoutineNotifications.sensorsPaused(
                        app, app.getString(R.string.routines_paused_notice_title),
                        app.getString(R.string.sensors_banner_paused),
                    )
                },
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not tell the user: ${e.javaClass.simpleName}")
            if (!asked) routines(null)
        }
    }
}
