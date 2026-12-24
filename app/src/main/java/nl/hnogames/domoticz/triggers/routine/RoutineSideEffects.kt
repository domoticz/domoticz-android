package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import android.os.RemoteException
import android.util.Log
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.ui.triggers.GeofenceResync
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters
import nl.hnogames.domoticz.utils.GeofenceStateForget
import nl.hnogames.domoticz.utils.GeofenceStateStore
import nl.hnogames.domoticz.utils.SharedPrefUtil

/**
 * What a change of the stored routines sets in motion when they own their starters ([on]); else it only makes the
 * change, as the trigger lists then have the registrations. [places] is null when they cannot be read.
 */
class RoutineSideEffects(
    private val on: Boolean,
    private val stopBeacons: () -> Unit,
    private val startBeacons: () -> Unit,
    private val places: () -> List<LocationInfo>?,
    private val register: () -> Unit,
    private val forget: (Set<Int>) -> Unit,
    /** A failed effect must not undo or hide the change. */
    private val failed: (Exception) -> Unit = {},
) {
    fun <T> around(change: () -> T): T {
        if (!on) return change()
        var before: List<LocationInfo>? = null
        val resync = GeofenceResync({ places() }, register)
        quietly {
            before = places()
            resync.before()
        }
        quietly(stopBeacons)
        try {
            return change()
        } finally {
            quietly(startBeacons)
            quietly {
                val after = places()
                if (after != null) {
                    // forgotten first: registering reports the state again
                    forget(changed(before, after))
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
        @JvmStatic
        fun of(context: Context): RoutineSideEffects {
            val app = context.applicationContext
            return RoutineSideEffects(
                RoutineStarters.OWN_STARTERS,
                stopBeacons = { AppController.getInstance().StopBeaconScanning() },
                startBeacons = {
                    if (SharedPrefUtil(app).isBeaconEnabled) {
                        try {
                            AppController.getInstance().StartBeaconScanning()
                        } catch (e: RemoteException) {
                            Log.w("RoutineSideEffects", "Could not start the beacons: ${e.javaClass.simpleName}")
                        }
                    }
                },
                places = { RoutineRegistrations.placeEntries(RoutineStore.of(app).list()) },
                register = { RoutineRegistrations.register(app) {} },
                forget = { GeofenceStateStore.Prefs(app).forget(it) },
                failed = { Log.w("RoutineSideEffects", "An effect failed: ${it.javaClass.simpleName}") },
            )
        }
    }
}
