package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import android.os.RemoteException
import android.util.Log
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.service.WifiReceiver
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.ui.triggers.TriggerMasterPrefs
import nl.hnogames.domoticz.ui.triggers.GeofenceResync
import nl.hnogames.domoticz.utils.GeofenceStateForget
import nl.hnogames.domoticz.utils.GeofenceStateStore

/**
 * What a change of the stored routines sets in motion. [beacons] and [places] are null when they cannot be read.
 * Beacon scanning is only touched when what has to be monitored differs: a region registered again counts as outside,
 * so the next detection would start its routines once more.
 */
class RoutineSideEffects internal constructor(
    private val beacons: () -> List<BeaconRegistration>?,
    private val updateBeacons: () -> Unit,
    private val places: () -> List<LocationInfo>?,
    private val register: () -> Unit,
    private val forget: (Set<Int>) -> Unit,
    /** A failed effect must not undo or hide the change. */
    private val failed: (Exception) -> Unit = {},
    /** The starters that can start something now. */
    private val active: () -> Set<StarterKey> = { emptySet() },
    /** Those the change made active, see [RoutineFresh]. */
    private val arm: (Set<StarterKey>) -> Unit = {},
    /** Whether places are switched on at all. */
    private val placesOn: () -> Boolean = { true },
    /** No check of the network comes between a change and its notes. */
    private val locked: (() -> Unit) -> Unit = { it() },
) {
    fun <T> around(change: () -> T): T {
        var before: List<LocationInfo>? = null
        var monitored: Set<BeaconRegistration>? = null
        quietly { monitored = beacons()?.toSet() }
        val resync = GeofenceResync({ places() }, register)
        quietly {
            before = places()
            resync.before()
        }
        var started = emptySet<StarterKey>()
        var wereOn = true
        quietly { started = active() }
        quietly { wereOn = placesOn() }
        var result: Result<T>? = null
        try {
            locked {
                try {
                    result = Result.success(change())
                } finally {
                    // also a change that failed may have been stored
                    quietly {
                        val new = active() - started
                        if (new.isNotEmpty()) arm(new)
                    }
                }
            }
            return result!!.getOrThrow()
        } finally {
            quietly {
                val wanted = beacons()?.toSet()
                if (wanted != null && wanted != monitored) updateBeacons()
            }
            quietly {
                val after = places()
                if (after != null) {
                    // forgotten first: registering reports the state again
                    // switched on as a whole: what was remembered is from before it was off
                    val all = if (!wereOn && placesOn()) after.map { it.id }.toSet() else emptySet()
                    forget(changed(before, after) + all)
                    resync.after()
                }
            }
        }
    }

    /** Deleted, moved, resized or switched off places, and new or switched on ones, whose old state is stale. */
    private fun changed(before: List<LocationInfo>?, after: List<LocationInfo>): Set<Int> {
        val old = GeofenceStateForget.spots(before)
        val new = GeofenceStateForget.spots(after)
        return GeofenceStateForget.ids(old, new) + (new.map { it.id } - old.map { it.id }.toSet())
    }

    private fun quietly(effect: () -> Unit) {
        try {
            effect()
        } catch (e: Exception) {
            failed(e)
        }
    }

    companion object {
        /** Notes the starters of [started], which became active just now. */
        internal fun arm(app: Context, started: Set<StarterKey>) {
            if (started.isEmpty()) return
            val ssid = if (started.none { it.kind == TriggerKind.WIFI }) null else WifiReceiver.currentSsid(app)
            RoutineStore.of(app).arm(started, ssid) { AppController.getInstance()?.isMonitoring(it) == true }
        }

        /** The master switch of [kind] was turned on: all its starters became active. Call before anything looks. */
        @JvmStatic
        fun switchedOn(context: Context, kind: TriggerKind) {
            val app = context.applicationContext
            try {
                arm(app, RoutineStore.of(app).activeStarters { it == kind })
            } catch (e: Exception) {
                Log.w("RoutineSideEffects", "An effect failed: ${e.javaClass.simpleName}")
            }
        }

        @JvmStatic
        fun of(context: Context): RoutineSideEffects {
            val app = context.applicationContext
            return RoutineSideEffects(
                beacons = { RoutineStarts.beacons(app) },
                updateBeacons = {
                    try {
                        AppController.getInstance().updateRoutineBeacons()
                    } catch (e: RemoteException) {
                        Log.w("RoutineSideEffects", "Could not start the beacons: ${e.javaClass.simpleName}")
                    }
                },
                places = { RoutineRegistrations.placeEntries(RoutineStore.of(app).list()) },
                register = { RoutineRegistrations.register(app) {} },
                forget = { GeofenceStateStore.Prefs(app).forget(it) },
                failed = { Log.w("RoutineSideEffects", "An effect failed: ${it.javaClass.simpleName}") },
                active = { RoutineStore.of(app).activeStarters { TriggerMasterPrefs.isOn(app, it) } },
                arm = { arm(app, it) },
                placesOn = { TriggerMasterPrefs.isOn(app, TriggerKind.GEOFENCE) },
                locked = { block -> RoutineStore.locked(block) },
            )
        }
    }
}
