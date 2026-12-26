
package nl.hnogames.domoticz.utils;

import nl.hnogames.domoticz.routines.StarterKind;
import nl.hnogames.domoticz.ui.routines.KindMasterPrefs;
import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.util.Log;

import androidx.core.app.ActivityCompat;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;

import java.util.List;
import java.util.function.Consumer;

import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.service.GeofenceBroadcastReceiver;

public class GeoUtils {
    public static boolean geofencesAlreadyRegistered = false;
    /** Last geofence registration error (null when the last attempt succeeded); readable by the UI. */
    public static volatile String lastGeofenceError = null;
    private final Context mContext;
    private final Activity mActivity;

    private final SharedPrefUtil mSharedPrefs;
    private final GeofencingClient mGeofencingClient;
    private PendingIntent mGeofencePendingIntent;

    public GeoUtils(Context mContext, Activity activity) {
        this.mContext = mContext;
        this.mActivity = activity;

        this.mSharedPrefs = new SharedPrefUtil(mContext);
        mGeofencePendingIntent = null;
        mGeofencingClient = LocationServices.getGeofencingClient(mActivity != null ? mActivity : mContext);
    }

    /**
     * Remove the active Geofences from the client
     */
    public void RemoveGeofences() {
        if (mGeofencingClient != null)
            mGeofencingClient.removeGeofences(getGeofencePendingIntent());
    }

    /**
     * Add the Geofences to the client
     */
    public void AddGeofences() {
        final boolean master = KindMasterPrefs.isActive(mContext, StarterKind.GEOFENCE);
        //only continue when we have the correct permissions!
        final boolean usable = master && PermissionGate.isUsable(mContext, Feature.GEOFENCE);
        final boolean fine = usable && ActivityCompat.checkSelfPermission(mContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        final List<Geofence> mGeofenceList = fine ? this.mSharedPrefs.getEnabledGeofences() : null;
        final int enabled = mGeofenceList == null ? -1 : mGeofenceList.size();
        switch (GeofenceRegistration.plan(master, usable, fine, enabled)) {
            case ADD:
                Log.i("GeoUtils", "Starting Geofences");
                if (mGeofencingClient != null) {
                    RemoveGeofences();//clear existing ones
                    try {
                        mGeofencingClient.addGeofences(getGeofencingRequest(mGeofenceList), getGeofencePendingIntent())
                                .addOnSuccessListener(v -> lastGeofenceError = null)
                                .addOnFailureListener(e -> {
                                    lastGeofenceError = String.valueOf(e.getMessage());
                                    Log.e("GeoUtils", "Adding geofences failed: " + e.getMessage());
                                });
                    } catch (SecurityException e) {
                        lastGeofenceError = String.valueOf(e.getMessage());
                        Log.e("GeoUtils", "Adding geofences not permitted: " + e.getMessage());
                    }
                }
                break;
            case REMOVE:
                //nothing enabled: a registration left over from an earlier list must not keep using location
                Log.i("GeoUtils", "No enabled Geofences, removing the registration");
                RemoveGeofences();
                lastGeofenceError = null;
                break;
            default:
                break;
        }
    }

    /**
     * Replaces the registration with [fences], none removing it. [done] is told whether Play Services took it. The
     * caller has checked the switch and the permission.
     */
    public void ReplaceGeofences(List<Geofence> fences, Consumer<Boolean> done) {
        if (mGeofencingClient == null) {
            done.accept(false);
            return;
        }
        try {
            if (fences.isEmpty()) {
                mGeofencingClient.removeGeofences(getGeofencePendingIntent())
                        .addOnSuccessListener(v -> done.accept(true))
                        .addOnFailureListener(e -> done.accept(false));
                return;
            }
            // added only when the removal is over, so that it can never take the new ones away
            mGeofencingClient.removeGeofences(getGeofencePendingIntent())
                    .addOnCompleteListener(removal -> addReplacement(fences, done));
        } catch (SecurityException e) {
            lastGeofenceError = String.valueOf(e.getMessage());
            done.accept(false);
        }
    }

    private void addReplacement(List<Geofence> fences, Consumer<Boolean> done) {
        try {
            mGeofencingClient.addGeofences(getGeofencingRequest(fences), getGeofencePendingIntent())
                    .addOnSuccessListener(v -> {
                        lastGeofenceError = null;
                        done.accept(true);
                    })
                    .addOnFailureListener(e -> {
                        lastGeofenceError = String.valueOf(e.getMessage());
                        done.accept(false);
                    });
        } catch (SecurityException e) {
            lastGeofenceError = String.valueOf(e.getMessage());
            done.accept(false);
        }
    }

    /**
     * Gets a PendingIntent to send with the request to add or remove Geofences. Location Services
     * issues the Intent inside this PendingIntent whenever a geofence transition occurs for the
     * current list of geofences.
     *
     * @return A PendingIntent for the IntentService that handles geofence transitions.
     */
    private PendingIntent getGeofencePendingIntent() {
        // Reuse the PendingIntent if we already have it.
        if (mGeofencePendingIntent != null) {
            return mGeofencePendingIntent;
        }
        Intent intent = new Intent(mContext, GeofenceBroadcastReceiver.class);
        mGeofencePendingIntent = PendingIntent.getBroadcast(mContext, 0, intent, PendingIntent.FLAG_MUTABLE);
        return mGeofencePendingIntent;
    }

    /**
     * Builds and returns a GeofencingRequest. Specifies the list of geofences to be monitored.
     * Also specifies how the geofence notifications are initially triggered.
     */
    private GeofencingRequest getGeofencingRequest(List<Geofence> mGeofenceList) {
        GeofencingRequest.Builder builder = new GeofencingRequest.Builder();
        builder.setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER | GeofencingRequest.INITIAL_TRIGGER_EXIT);
        builder.addGeofences(mGeofenceList);
        return builder.build();
    }
}