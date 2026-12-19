package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import android.os.RemoteException
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.triggers.TriggerFeatureSwitch
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.utils.GeoUtils
import nl.hnogames.domoticz.utils.SharedPrefUtil

/** What a change to the trigger lists or master switches must set in motion besides the stored data. */
interface TriggerSideEffects {
    /** Called before the list of [kind] is saved. */
    fun beforeSave(kind: TriggerKind)

    /** Called after the list of [kind] was saved. */
    fun afterSave(kind: TriggerKind)

    /**
     * The master switch of [kind] was stored as [on]. No permission checks are done here: callers must run
     * [nl.hnogames.domoticz.triggers.TriggerSwitchRules.verdict] first.
     */
    fun masterChanged(kind: TriggerKind, on: Boolean)
}

/**
 * The real effects, the same as the old screens did them:
 * geofence: forget the registration and register again ([GeoUtils.AddGeofences] does nothing while geofencing is off), but only
 * when the enabled geofences, their centres or radii changed ([GeofenceResync]): registering fires ENTER again inside a zone;
 * beacon: scanning is stopped BEFORE the save (stopping reads the stored list to find the regions to drop) and started
 * again after it when the beacon switch is on, as [AppController] expects;
 * Wi-Fi master: the worker is stopped or started as [TriggerFeatureSwitch.applyWifi] does.
 */
class AndroidTriggerSideEffects(context: Context) : TriggerSideEffects {
    private val app = context.applicationContext

    private val geofenceResync = GeofenceResync({ SharedPrefUtil(app).locations }) {
        GeoUtils.geofencesAlreadyRegistered = false
        GeoUtils(app, null).AddGeofences()
    }

    override fun beforeSave(kind: TriggerKind) {
        when (kind) {
            TriggerKind.BEACON -> AppController.getInstance().StopBeaconScanning()
            TriggerKind.GEOFENCE -> geofenceResync.before()
            else -> Unit
        }
    }

    override fun afterSave(kind: TriggerKind) {
        when (kind) {
            TriggerKind.GEOFENCE -> geofenceResync.after()
            TriggerKind.BEACON -> if (SharedPrefUtil(app).isBeaconEnabled) {
                try {
                    AppController.getInstance().StartBeaconScanning()
                } catch (e: RemoteException) {
                    e.printStackTrace()
                }
            }
            else -> Unit
        }
    }

    override fun masterChanged(kind: TriggerKind, on: Boolean) {
        when (kind) {
            TriggerKind.WIFI -> TriggerFeatureSwitch.applyWifi(app, on)
            TriggerKind.BEACON -> TriggerFeatureSwitch.applyBeacon(on)
            TriggerKind.GEOFENCE -> if (on) GeoUtils(app, null).AddGeofences() else GeoUtils(app, null).RemoveGeofences()
            else -> Unit
        }
    }
}
