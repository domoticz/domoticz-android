package nl.hnogames.domoticz.service;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.JobIntentService;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import nl.hnogames.domoticz.ui.routines.StarterDisplayText;
import nl.hnogames.domoticz.routines.engine.RoutineStarts;
import nl.hnogames.domoticz.routines.engine.RoutineDispatcher;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.containers.NotificationInfo;
import nl.hnogames.domoticz.routines.StarterEvent;
import nl.hnogames.domoticz.sensors.ForegroundRun;
import nl.hnogames.domoticz.utils.GeofenceStateStore;
import nl.hnogames.domoticz.utils.GeofenceTransitionGate;
import nl.hnogames.domoticz.utils.GeofenceTransitionRule;
import nl.hnogames.domoticz.utils.NotificationUtil;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.widgets.WidgetDeadline;

public class GeofenceTransitionsIntentService extends JobIntentService {
    private static final int JOB_ID = 502;
    private final String TAG = "GEOFENCE";
    private Context context;
    private SharedPrefUtil mSharedPrefs;

    public static void enqueueWork(Context context, Intent intent) {
        enqueueWork(context, GeofenceTransitionsIntentService.class, JOB_ID, intent);
    }

    @Override
    protected void onHandleWork(@NonNull Intent intent) {
        this.context = getApplicationContext();
        if (mSharedPrefs == null)
            mSharedPrefs = new SharedPrefUtil(context);

        GeofencingEvent geoFenceEvent = GeofencingEvent.fromIntent(intent);
        if (geoFenceEvent.hasError()) {
            Log.e(TAG, "Error: " + geoFenceEvent.getErrorCode());
        } else {
            Log.d(TAG, "Received geofence event.");
            List<CountDownLatch> pending = new ArrayList<>();
            handleEnterExit(geoFenceEvent, pending);
            awaitAll(pending);
        }
    }

    private void awaitAll(List<CountDownLatch> pending) {
        // This is the job's worker thread: keep the job alive until the starters are done (they time out on their own).
        try {
            for (CountDownLatch latch : pending)
                latch.await(WidgetDeadline.TOTAL_MS + 2000L, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void handleEnterExit(GeofencingEvent geoFenceEvent, List<CountDownLatch> pending) {
        try {
            if (geoFenceEvent.hasError()) {
                int errorCode = geoFenceEvent.getErrorCode();
                Log.e(TAG, "Location Services error: " + errorCode);
            } else {
                int transitionType = geoFenceEvent.getGeofenceTransition();
                // the job also lasts until the sensors' run is queued
                final CountDownLatch sensors = new CountDownLatch(1);
                pending.add(sensors);
                ForegroundRun.placeChanged(context, sensors::countDown);
                GeofenceTransitionGate gate = new GeofenceTransitionGate(new GeofenceStateStore.Prefs(context));
                if (Geofence.GEOFENCE_TRANSITION_ENTER == transitionType || Geofence.GEOFENCE_TRANSITION_DWELL == transitionType) {
                    final List<Geofence> triggering = geoFenceEvent.getTriggeringGeofences();
                    startPlaces(triggering, gate, StarterEvent.ENTER, pending);
                } else if (Geofence.GEOFENCE_TRANSITION_EXIT == transitionType) {
                    final List<Geofence> triggering = geoFenceEvent.getTriggeringGeofences();
                    startPlaces(triggering, gate, StarterEvent.EXIT, pending);
                }
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    /** The places of a transition. */
    private void startPlaces(List<Geofence> triggering, GeofenceTransitionGate gate, StarterEvent event,
                             List<CountDownLatch> pending) {
        final boolean entering = event == StarterEvent.ENTER;
        for (Geofence geofence : triggering) {
            final int id = Integer.parseInt(geofence.getRequestId());
            if (!RoutineStarts.watches(context, id))
                continue;
            // Registering again reports the current state: only a real change of state may fire.
            if (!gate.shouldFire(id, entering ? GeofenceTransitionRule.Transition.ENTER : GeofenceTransitionRule.Transition.EXIT))
                continue;
            final boolean notify = mSharedPrefs.isGeofenceNotificationsEnabled();
            final RoutineDispatcher.Dispatched routines = RoutineStarts.place(context, id, event, notify);
            final CountDownLatch queued = new CountDownLatch(1);
            pending.add(queued);
            routines.whenQueued(queued::countDown);
            if (notify && !routines.getNames().isEmpty())
                NotificationUtil.sendSimpleNotification(new NotificationInfo(-1,
                        String.format(context.getString(entering ? R.string.geofence_location_entering : R.string.geofence_location_leaving),
                                StarterDisplayText.INSTANCE.of(routines.getNames().get(0), StarterDisplayText.MAX)),
                        context.getString(entering ? R.string.geofence_location_entering_text : R.string.geofence_location_leaving_text),
                        0, new Date()), context);
        }
    }
}