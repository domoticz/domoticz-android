package nl.hnogames.domoticz.routines.engine

import android.content.Context
import android.os.RemoteException
import android.util.Log
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.service.WifiReceiver
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.ui.routines.KindMasterPrefs
import nl.hnogames.domoticz.ui.routines.GeofenceResync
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
    /**
     * Runs a change so that no check of the network comes between it and its notes, and so that what became active
     * beyond [before] is noted in the commit of the change itself.
     */
    private val locked: (before: () -> Set<StarterKey>, change: () -> Unit) -> Unit = { _, change -> change() },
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
            locked({ started }) {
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
            RoutineStore.of(app).arm(started, ssid(app, started)) { monitored(it) }
        }

        private fun ssid(app: Context, started: Set<StarterKey>) =
            if (started.none { it.kind == StarterKind.WIFI }) null else WifiReceiver.currentSsid(app)

        private fun monitored(beacon: BeaconRegistration) = AppController.getInstance()?.isMonitoring(beacon) == true

        /** The master switch of [kind] was turned on: all its starters became active. Call before anything looks. */
        @JvmStatic
        fun switchedOn(context: Context, kind: StarterKind) {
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
                active = { RoutineStore.of(app).activeStarters { KindMasterPrefs.isActive(app, it) } },
                arm = { arm(app, it) },
                placesOn = { KindMasterPrefs.isActive(app, StarterKind.GEOFENCE) },
                locked = { before, change ->
                    RoutineStore.noting({ list, notes ->
                        val new = RoutineFresh.active(list) { KindMasterPrefs.isActive(app, it) } - before()
                        if (new.isEmpty()) notes else RoutineFresh.arm(
                            notes, new, ssid(app, new), System.currentTimeMillis(), ::monitored,
                        )
                    }, change)
                },
            )
        }
    }
}
