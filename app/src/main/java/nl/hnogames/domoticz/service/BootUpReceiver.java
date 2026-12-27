
package nl.hnogames.domoticz.service;

import nl.hnogames.domoticz.routines.StarterKind;
import nl.hnogames.domoticz.ui.routines.KindMasterPrefs;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import nl.hnogames.domoticz.sensors.ActivityRegistration;
import nl.hnogames.domoticz.utils.GeoUtils;
import nl.hnogames.domoticz.utils.WidgetUtils;

public class BootUpReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null)
            return;

        WidgetUtils.RefreshWidgets(context);
        startGeofenceService(context);
        ActivityRegistration.again(context, Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                || "android.intent.action.QUICKBOOT_POWERON".equals(intent.getAction()));
    }

    private void startGeofenceService(Context context) {
        if (KindMasterPrefs.isActive(context, StarterKind.GEOFENCE)) {
            GeoUtils.geofencesAlreadyRegistered = false;
            new GeoUtils(context, null).AddGeofences();
            Log.i("BOOT", "Bootup received, starting geofences");
        }
    }
}