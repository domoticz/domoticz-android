package nl.hnogames.domoticz.service;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.isupatches.wisefy.WiseFy;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import nl.hnogames.domoticz.triggers.routine.RoutineStarts;
import nl.hnogames.domoticz.triggers.routine.WifiRun;
import nl.hnogames.domoticz.triggers.routine.WifiSend;
import nl.hnogames.domoticz.triggers.routine.RoutineDispatcher;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.containers.NotificationInfo;
import nl.hnogames.domoticz.containers.WifiInfo;
import nl.hnogames.domoticz.triggers.TriggerEvent;
import nl.hnogames.domoticz.triggers.TriggerKind;
import nl.hnogames.domoticz.triggers.TriggerOutcome;
import nl.hnogames.domoticz.triggers.WifiTransition;
import nl.hnogames.domoticz.utils.NotificationUtil;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.widgets.WidgetDeadline;
import nl.hnogames.domoticz.widgets.WidgetUpdateHelper;

public class WifiReceiver extends Worker {
    private static final String TAG = "WifiReceiver";
    public static String workTag = "wifiscanner";
    private final WorkerParameters params;
    private final Context context;

    public WifiReceiver(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
        this.params = params;
        this.context = context;
    }

    /** The network now, as the check would see it; null when that cannot be told. */
    // guarded by PermissionGate
    @SuppressLint("MissingPermission")
    public static String currentSsid(Context context) {
        try {
            if (!PermissionGate.isUsable(context, Feature.WIFI_TRIGGER)) return null;
            WiseFy wisefy = new WiseFy.Brains(context).getSmarts();
            android.net.wifi.WifiInfo info = wisefy.getCurrentNetwork();
            return info == null ? null
                    : WifiTransition.currentSsid(info.getSSID(), wisefy.isDeviceConnectedToWifiNetwork());
        } catch (Exception e) {
            return null;
        }
    }

    @NonNull
    // guarded by PermissionGate
    @SuppressLint("MissingPermission")
    @Override
    public Result doWork() {
        SharedPrefUtil mSharedPrefs = new SharedPrefUtil(context);
        if (!mSharedPrefs.isWifiEnabled()) {
            return Result.failure();
        }

        WiseFy wisefy = new WiseFy.Brains(context).logging(true).getSmarts();
        if (!mSharedPrefs.isWifiEnabled()) {
            return Result.success();
        }

        // Permission revoked while the feature is on: paused, resumes once granted again
        if (!PermissionGate.isUsable(context, Feature.WIFI_TRIGGER)) {
            Log.i("WiseFyReceiver", "Wi-Fi trigger paused: location permission missing");
            return Result.success();
        }

        final List<CountDownLatch> pending = new ArrayList<>();
        try {
            android.net.wifi.WifiInfo info = wisefy.getCurrentNetwork();
            String connectedSSID = info == null ? null
                    : WifiTransition.currentSsid(info.getSSID(), wisefy.isDeviceConnectedToWifiNetwork());
            if (connectedSSID == null) {
                Log.i("WiseFyReceiver", "Current SSID is unknown");
                if (info != null)
                    wisefy.dump();
                return Result.success();
            }

            final String ssid = connectedSSID;
            startNetwork(mSharedPrefs, ssid, pending);
        } catch (Exception ignored) {
        }
        // The work is not done until the server has answered (or the executor gave up)
        try {
            for (CountDownLatch latch : pending)
                latch.await(WidgetDeadline.TOTAL_MS + 2000L, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return Result.success();
    }

    /** A change of network. */
    private void startNetwork(SharedPrefUtil mSharedPrefs, String ssid, List<CountDownLatch> pending) {
        final boolean notify = mSharedPrefs.isWifiNotificationsEnabled();
        final WifiRun run = RoutineStarts.wifi(context, ssid, notify);
        await(run.getLeave(), pending);
        await(run.getJoin(), pending);
        if (notify && run.getNoticeName() != null)
            notifyNetwork(-1, run.getNoticeName(), run.getJoined());
        for (WifiSend off : run.getOff())
            send(TriggerEvent.DISCONNECT, off.getIdx(), off.getPassword(), off.getValue(), off.isSceneOrGroup(),
                    off.getServerId(), off.getServerName(), pending);
    }

    private void await(RoutineDispatcher.Dispatched routines, List<CountDownLatch> pending) {
        if (routines == null)
            return;
        final CountDownLatch queued = new CountDownLatch(1);
        pending.add(queued);
        routines.whenQueued(queued::countDown);
    }

    private void notifyNetwork(int id, String name, boolean connected) {
        NotificationUtil.sendSimpleNotification(new NotificationInfo(id,
                String.format(context.getString(connected ? R.string.wifi_connected_to : R.string.wifi_disconnected_to), name),
                context.getString(connected ? R.string.wifi_connected_to_text : R.string.wifi_disconnected_to_text),
                0, new Date()), context);
    }

    private void send(TriggerEvent event, int idx, String password, String value, boolean isSceneOrGroup, String serverId,
                      String serverName, List<CountDownLatch> pending) {
        Log.i("WiseFyReceiver", "Requesting device " + event);
        final CountDownLatch done = new CountDownLatch(1);
        pending.add(done);
        TriggerFire.run(context, TriggerKind.WIFI, event, idx, password,
                value, isSceneOrGroup, serverId, serverName,
                WidgetDeadline.TOTAL_MS, outcome -> {
                    Log.i("WiseFyReceiver", "Wifi trigger " + event + ": " + outcome);
                    if (outcome != TriggerOutcome.NOTHING_TO_SEND && outcome != TriggerOutcome.SERVER_MISSING) {
                        // Request a widget reload so widgets reflect the changed device state after a Wifi-triggered toggle
                        try {
                            WidgetUpdateHelper.requestImmediateReload(context);
                        } catch (Exception e) {
                            Log.w(TAG, "Failed requesting widget reload from WifiReceiver", e);
                        }
                    }
                    done.countDown();
                });
    }
}