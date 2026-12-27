package nl.hnogames.domoticz.service;

import nl.hnogames.domoticz.routines.StarterKind;
import nl.hnogames.domoticz.ui.routines.KindMasterPrefs;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import nl.hnogames.domoticz.sensors.ActivityRegistration;
import nl.hnogames.domoticz.utils.GeoUtils;
import nl.hnogames.domoticz.utils.WidgetUtils;
import nl.hnogames.domoticz.widgets.WidgetIds;
import nl.hnogames.domoticz.widgets.WidgetRefresher;

public class UpdateReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            // Refresh your widgets here
            WidgetUtils.RefreshWidgets(context.getApplicationContext());
            // the places of routines are registered again, as at boot
            if (KindMasterPrefs.isActive(context, StarterKind.GEOFENCE)) {
                GeoUtils.geofencesAlreadyRegistered = false;
                new GeoUtils(context.getApplicationContext(), null).AddGeofences();
            }
            ActivityRegistration.again(context, false);
            // buttons drawn by an older version still point at the old component: redraw them from the cache now,
            // without waiting for the network-constrained worker
            final Context app = context.getApplicationContext();
            final int[] ids = WidgetIds.all(app);
            if (ids.length > 0) {
                final PendingResult pending = goAsync();
                // the update reset every widget to the initialLayout: draw the saved data before the entitlement lookup
                WidgetRefresher.redraw(app, ids, pending::finish, null, true);
            }
        }
    }
}