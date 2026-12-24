package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import nl.hnogames.domoticz.triggers.TriggerFeatureSwitch
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineRegistrations
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.utils.GeofenceStateForget
import nl.hnogames.domoticz.utils.GeofenceStateStore
import nl.hnogames.domoticz.utils.GeoUtils

/** What a change to a trigger master switch must set in motion besides the stored data. */
interface TriggerSideEffects {
    /**
     * The master switch of [kind] was stored as [on]. No permission checks are done here: callers must run
     * [nl.hnogames.domoticz.triggers.TriggerSwitchRules.verdict] first.
     */
    fun masterChanged(kind: TriggerKind, on: Boolean)
}

/**
 * The real effects, the same as the old screens did them; the Wi-Fi worker is stopped or started as
 * [TriggerFeatureSwitch.applyWifi] does.
 */
class AndroidTriggerSideEffects(context: Context) : TriggerSideEffects {
    private val app = context.applicationContext

    override fun masterChanged(kind: TriggerKind, on: Boolean) {
        when (kind) {
            TriggerKind.WIFI -> TriggerFeatureSwitch.applyWifi(app, on)
            TriggerKind.BEACON -> TriggerFeatureSwitch.applyBeacon(on)
            TriggerKind.GEOFENCE -> if (on) {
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
