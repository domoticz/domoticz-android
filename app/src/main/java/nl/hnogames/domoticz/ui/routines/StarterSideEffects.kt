package nl.hnogames.domoticz.ui.routines

import android.content.Context
import nl.hnogames.domoticz.routines.KindFeatureSwitch
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.RoutineRegistrations
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.utils.GeofenceStateForget
import nl.hnogames.domoticz.utils.GeofenceStateStore
import nl.hnogames.domoticz.utils.GeoUtils

/** What a change to a starter kind master switch must set in motion besides the stored data. */
interface StarterSideEffects {
    /**
     * The master switch of [kind] was stored as [on]. No permission checks are done here: callers must run
     * [nl.hnogames.domoticz.routines.KindSwitchRules.verdict] first.
     */
    fun masterChanged(kind: StarterKind, on: Boolean)
}

/** The one way the master switch of a kind changes: the pref is stored, then what that sets in motion. */
object KindMaster {
    /** No permission checks, see [StarterSideEffects.masterChanged]. */
    @JvmStatic
    fun set(context: Context, kind: StarterKind, on: Boolean) =
        set(kind, on, { k, v -> KindMasterPrefs.set(context, k, v) }, AndroidStarterSideEffects(context))

    internal fun set(kind: StarterKind, on: Boolean, store: (StarterKind, Boolean) -> Unit, effects: StarterSideEffects) {
        store(kind, on)
        effects.masterChanged(kind, on)
    }
}

/**
 * The real effects, the same as the old screens did them; the Wi-Fi worker is stopped or started as
 * [KindFeatureSwitch.applyWifi] does.
 */
class AndroidStarterSideEffects(context: Context) : StarterSideEffects {
    private val app = context.applicationContext

    override fun masterChanged(kind: StarterKind, on: Boolean) {
        when (kind) {
            StarterKind.WIFI -> KindFeatureSwitch.applyWifi(app, on)
            StarterKind.BEACON -> KindFeatureSwitch.applyBeacon(on)
            StarterKind.GEOFENCE -> if (on) {
                // what was remembered is from before the switch was off; registering reports the state again
                GeofenceStateForget.forget(
                    GeofenceStateStore.Prefs(app),
                    RoutineRegistrations.placeEntries(RoutineStore.of(app).list()), null,
                )
                GeoUtils(app, null).AddGeofences()
            } else GeoUtils(app, null).RemoveGeofences()
            else -> Unit
        }
    }
}
