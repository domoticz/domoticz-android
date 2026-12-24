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

import nl.hnogames.domoticz.triggers.routine.RoutineDispatcher;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.containers.NotificationInfo;
import nl.hnogames.domoticz.containers.WifiInfo;
import nl.hnogames.domoticz.triggers.TriggerEvent;
import nl.hnogames.domoticz.triggers.TriggerFire;
import nl.hnogames.domoticz.triggers.TriggerKind;
import nl.hnogames.domoticz.triggers.TriggerOutcome;
import nl.hnogames.domoticz.triggers.WifiFacts;
import nl.hnogames.domoticz.triggers.WifiPlan;
import nl.hnogames.domoticz.triggers.WifiPrimary;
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

        List<WifiInfo> connectedDevices = mSharedPrefs.getWifiList();
        if (connectedDevices == null) {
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

            List<WifiFacts> facts = new ArrayList<>();
            for (WifiInfo b : connectedDevices)
                facts.add(new WifiFacts(b.getSSID(), b.isEnabled()));
            WifiFacts matched = WifiTransition.match(facts, connectedSSID);
            WifiInfo connectedDevice = null;
            for (int i = 0; i < facts.size(); i++) {
                if (facts.get(i) == matched)
                    connectedDevice = connectedDevices.get(i);
            }

            WifiInfo lastDevice = mSharedPrefs.getLastWifi();
            WifiPlan plan = WifiTransition.plan(
                    connectedDevice == null ? null : new WifiFacts(connectedDevice.getSSID(), connectedDevice.isEnabled()),
                    lastDevice == null ? null : new WifiFacts(lastDevice.getSSID(), lastDevice.isEnabled()));
            if (plan.getTurnOffPrevious()) {
                Log.i("WiseFyReceiver", "Other device needs to be turned off");
                fire(lastDevice, TriggerEvent.DISCONNECT, pending, false);
            }
            if (plan.getForgetPrevious()) {
                // The previous network is switched off and nothing replaces it: coming back must switch it on again
                mSharedPrefs.saveLastWifi(null);
            }

            // Toggle new device
            if (plan.getPrimary() != WifiPrimary.NONE) {
                boolean turnOn = plan.getPrimary() == WifiPrimary.CURRENT_ON;
                WifiInfo device = turnOn ? connectedDevice : lastDevice;
                if (mSharedPrefs.isWifiNotificationsEnabled()) {
                    NotificationUtil.sendSimpleNotification(new NotificationInfo(device.getSwitchIdx(),
                            String.format(context.getString(turnOn ? R.string.wifi_connected_to : R.string.wifi_disconnected_to),
                                    device.getName()),
                            context.getString(turnOn ? R.string.wifi_connected_to_text : R.string.wifi_disconnected_to_text),
                            0, new Date()), context);
                }
                mSharedPrefs.saveLastWifi(turnOn ? device : null);
                fire(device, turnOn ? TriggerEvent.CONNECT : TriggerEvent.DISCONNECT, pending,
                        mSharedPrefs.isWifiNotificationsEnabled());
            }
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

    private void fire(WifiInfo device, TriggerEvent event, List<CountDownLatch> pending, boolean announced) {
        // claims go by the SSID: the stored copy used when leaving is not trusted for them
        final RoutineDispatcher.Dispatched routines = RoutineDispatcher.dispatchAnnounced(context, TriggerKind.WIFI, device.getSSID(), event, announced);
        final CountDownLatch queued = new CountDownLatch(1);
        pending.add(queued);
        routines.whenQueued(queued::countDown);
        if (!routines.ownMayFire() || device.getSwitchIdx() <= 0)
            return;
        Log.i("WiseFyReceiver", "Requesting device " + event);
        final CountDownLatch done = new CountDownLatch(1);
        pending.add(done);
        TriggerFire.run(context, TriggerKind.WIFI, event, device.getSwitchIdx(), device.getSwitchPassword(),
                device.getValue(), device.isSceneOrGroup(), device.getServerId(), device.getServerName(), device.getSSID(),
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