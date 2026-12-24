package nl.hnogames.domoticz.service;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.Date;

import nl.hnogames.domoticz.triggers.routine.FiringPath;
import nl.hnogames.domoticz.triggers.routine.RoutineStarts;
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters;
import nl.hnogames.domoticz.triggers.routine.StartIndex;
import nl.hnogames.domoticz.triggers.routine.TodaysStarts;
import nl.hnogames.domoticz.triggers.routine.Countdown;
import nl.hnogames.domoticz.triggers.routine.RoutineDispatcher;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.containers.BluetoothInfo;
import nl.hnogames.domoticz.containers.NotificationInfo;
import nl.hnogames.domoticz.triggers.TriggerEvent;
import nl.hnogames.domoticz.triggers.TriggerFire;
import nl.hnogames.domoticz.triggers.TriggerKind;
import nl.hnogames.domoticz.utils.NotificationUtil;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.WidgetUtils;

public class BluetoothConnectionReceiver extends BroadcastReceiver {
    /** Trigger deadline: under the ~10 s the system gives a goAsync receiver. */
    private static final long GOASYNC_TRIGGER_MS = 7_000L;

    private SharedPrefUtil mSharedPrefs;

    public BluetoothConnectionReceiver() {
    }

    // guarded by PermissionGate
    @SuppressLint("MissingPermission")
    @Override
    public void onReceive(Context context, Intent intent) {
        if (mSharedPrefs == null)
            mSharedPrefs = new SharedPrefUtil(context);

        final String action = intent.getAction();
        final TriggerEvent event = BluetoothDevice.ACTION_ACL_CONNECTED.equals(action) ? TriggerEvent.CONNECT
                : BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action) ? TriggerEvent.DISCONNECT : null;
        if (event == null)
            return;

        if (!mSharedPrefs.isBluetoothEnabled())
            return;

        // Permission revoked while the feature is on: paused, resumes once granted again
        if (!PermissionGate.isUsable(context, Feature.BLUETOOTH_TRIGGER))
            return;

        BluetoothDevice bluetoothDevice = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        FiringPath.run(RoutineStarters.OWN_STARTERS,
                () -> startDevice(context, mSharedPrefs, bluetoothDevice, event),
                () -> fireDevice(context, mSharedPrefs, bluetoothDevice, event));
    }

    @SuppressLint("MissingPermission")
    private void startDevice(Context context, SharedPrefUtil mSharedPrefs, BluetoothDevice device, TriggerEvent event) {
        if (device == null)
            return;
        final boolean notify = mSharedPrefs.isBluetoothNotificationsEnabled();
        final BroadcastReceiver.PendingResult pending = goAsync();
        final RoutineDispatcher.Dispatched routines =
                RoutineStarts.bluetooth(context, device.getAddress(), device.getName(), event, notify);
        if (notify && !routines.getNames().isEmpty())
            notifyDevice(context, routines.getNames().get(0));
        routines.whenQueued(pending::finish);
    }

    private void notifyDevice(Context context, String name) {
        NotificationUtil.sendSimpleNotification(new NotificationInfo(-1,
                context.getString(R.string.bluetooth),
                String.format(context.getString(R.string.bluetooth_event_triggered), name),
                0, new Date()), context);
    }

    @SuppressLint("MissingPermission")
    private void fireDevice(Context context, SharedPrefUtil mSharedPrefs, BluetoothDevice bluetoothDevice, TriggerEvent event) {
        // Matched by address; an old entry that has only a device name still matches by name (see BluetoothMatch)
        BluetoothInfo connectedDevice = bluetoothDevice == null ? null
                : TodaysStarts.index(context, mSharedPrefs).bluetooth(bluetoothDevice.getAddress(), bluetoothDevice.getName());

        if (connectedDevice != null) {
            //Toast.makeText(context, context.getString(R.string.bluetooth) + " " + connectedDevice.getName(), Toast.LENGTH_SHORT).show();
            if (mSharedPrefs.isBluetoothNotificationsEnabled()) {
                notifyDevice(context, connectedDevice.getName());
            }
            // Keep the receiver alive until the trigger is done (the executor has its own, shorter deadline: goAsync allows about 10 s)
            final BroadcastReceiver.PendingResult pending = goAsync();
            final RoutineDispatcher.Dispatched routines = RoutineDispatcher.dispatchAnnounced(context, TriggerKind.BLUETOOTH, connectedDevice.getId(), event,
                    mSharedPrefs.isBluetoothNotificationsEnabled());
            final boolean own = StartIndex.ownRuns(routines.ownMayFire(), connectedDevice.getSwitchIdx());
            // finished once the routines are queued and the device's own action, if it runs, is done
            final Countdown work = new Countdown(own ? 2 : 1, pending::finish);
            routines.whenQueued(work::done);
            if (!own)
                return;
            try {
                TriggerFire.run(context, TriggerKind.BLUETOOTH, event, connectedDevice.getSwitchIdx(), connectedDevice.getSwitchPassword(),
                        connectedDevice.getValue(), connectedDevice.isSceneOrGroup(), connectedDevice.getServerId(), connectedDevice.getServerName(), connectedDevice.getId(),
                        GOASYNC_TRIGGER_MS, outcome -> work.done());
            } catch (RuntimeException e) {
                work.done();
            }
        }
    }
}