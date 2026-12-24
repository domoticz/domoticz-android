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

import nl.hnogames.domoticz.triggers.routine.FiringPath;
import nl.hnogames.domoticz.triggers.routine.RoutineStarts;
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters;
import nl.hnogames.domoticz.triggers.routine.StartIndex;
import nl.hnogames.domoticz.triggers.routine.TodaysStarts;
import nl.hnogames.domoticz.triggers.routine.RoutineDispatcher;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.containers.LocationInfo;
import nl.hnogames.domoticz.containers.NotificationInfo;
import nl.hnogames.domoticz.triggers.TriggerEvent;
import nl.hnogames.domoticz.triggers.TriggerFire;
import nl.hnogames.domoticz.triggers.TriggerKind;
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
        // This is the job's worker thread: keep the job alive until the triggers are done (they time out on their own).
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
                GeofenceTransitionGate gate = new GeofenceTransitionGate(new GeofenceStateStore.Prefs(context));
                if (Geofence.GEOFENCE_TRANSITION_ENTER == transitionType || Geofence.GEOFENCE_TRANSITION_DWELL == transitionType) {
                    final List<Geofence> triggering = geoFenceEvent.getTriggeringGeofences();
                    FiringPath.run(RoutineStarters.OWN_STARTERS,
                            () -> startPlaces(triggering, gate, TriggerEvent.ENTER, pending),
                            () -> {
                            for (Geofence geofence : triggering) {
                                LocationInfo locationFound =
                                        TodaysStarts.index(context, mSharedPrefs).place(Integer.parseInt(geofence.getRequestId()));
                                if (locationFound == null)
                                    continue;
                                // Registering again reports the current state: only a real change of state may fire.
                                if (!gate.shouldFire(locationFound.getID(), GeofenceTransitionRule.Transition.ENTER))
                                    continue;
                                Log.d(TAG, "Triggered entering a geofence location: "
                                        + locationFound.getName());

                                if (mSharedPrefs.isGeofenceNotificationsEnabled()) {
                                    String notificationTitle = String.format(
                                            context.getString(R.string.geofence_location_entering), locationFound.getName());
                                    String notificationDescription = context.getString(R.string.geofence_location_entering_text);
                                    NotificationUtil.sendSimpleNotification(new NotificationInfo(-1, notificationTitle, notificationDescription, 0, new Date()), context);
                                }
                                fire(locationFound, TriggerEvent.ENTER, pending);
                            }
                            });
                } else if (Geofence.GEOFENCE_TRANSITION_EXIT == transitionType) {
                    final List<Geofence> triggering = geoFenceEvent.getTriggeringGeofences();
                    FiringPath.run(RoutineStarters.OWN_STARTERS,
                            () -> startPlaces(triggering, gate, TriggerEvent.EXIT, pending),
                            () -> {
                            for (Geofence geofence : triggering) {
                                LocationInfo locationFound
                                        = TodaysStarts.index(context, mSharedPrefs).place(Integer.parseInt(geofence.getRequestId()));
                                if (locationFound == null)
                                    continue;
                                if (!gate.shouldFire(locationFound.getID(), GeofenceTransitionRule.Transition.EXIT))
                                    continue;
                                Log.d(TAG, "Triggered leaving a geofence location: "
                                        + locationFound.getName());

                                if (mSharedPrefs.isGeofenceNotificationsEnabled()) {
                                    String notificationTitle = String.format(
                                            context.getString(R.string.geofence_location_leaving),
                                            locationFound.getName());
                                    String notificationDescription = context.getString(R.string.geofence_location_leaving_text);
                                    NotificationUtil.sendSimpleNotification(new NotificationInfo(-1, notificationTitle, notificationDescription, 0, new Date()), context);
                                }
                                fire(locationFound, TriggerEvent.EXIT, pending);
                            }
                            });
                }
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    /** The places of a transition when routines own their starters. */
    private void startPlaces(List<Geofence> triggering, GeofenceTransitionGate gate, TriggerEvent event,
                             List<CountDownLatch> pending) {
        final boolean entering = event == TriggerEvent.ENTER;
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
                                routines.getNames().get(0)),
                        context.getString(entering ? R.string.geofence_location_entering_text : R.string.geofence_location_leaving_text),
                        0, new Date()), context);
        }
    }

    /** Fires the location's trigger; [pending] gets a latch that opens when the executor is done. */
    private void fire(LocationInfo location, TriggerEvent event, List<CountDownLatch> pending) {
        final RoutineDispatcher.Dispatched routines = RoutineDispatcher.dispatchAnnounced(context, TriggerKind.GEOFENCE,
                String.valueOf(location.getID()), event, mSharedPrefs.isGeofenceNotificationsEnabled());
        final CountDownLatch queued = new CountDownLatch(1);
        pending.add(queued);
        routines.whenQueued(queued::countDown);
        if (!StartIndex.ownRuns(routines.ownMayFire(), location.getSwitchIdx()))
            return;
        final CountDownLatch done = new CountDownLatch(1);
        pending.add(done);
        TriggerFire.run(context, TriggerKind.GEOFENCE, event, location.getSwitchIdx(), location.getSwitchPassword(),
                location.getValue(), location.isSceneOrGroup(), location.getServerId(), location.getServerName(), String.valueOf(location.getID()),
                WidgetDeadline.TOTAL_MS, outcome -> {
                    Log.d(TAG, "Geofence trigger " + event + ": " + outcome);
                    done.countDown();
                });
    }
}