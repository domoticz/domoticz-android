package nl.hnogames.domoticz.service;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.Date;

import nl.hnogames.domoticz.ui.routines.StarterDisplayText;
import nl.hnogames.domoticz.routines.engine.Countdown;
import nl.hnogames.domoticz.routines.engine.RoutineStarts;
import nl.hnogames.domoticz.routines.engine.RoutineDispatcher;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.containers.NotificationInfo;
import nl.hnogames.domoticz.routines.StarterEvent;
import nl.hnogames.domoticz.sensors.SensorEvents;
import nl.hnogames.domoticz.utils.NotificationUtil;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.WidgetUtils;

public class BluetoothConnectionReceiver extends BroadcastReceiver {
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
        final StarterEvent event = BluetoothDevice.ACTION_ACL_CONNECTED.equals(action) ? StarterEvent.CONNECT
                : BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action) ? StarterEvent.DISCONNECT : null;
        if (event == null)
            return;

        // one goAsync for two things which have to be queued: the sensor run and the routines
        final BroadcastReceiver.PendingResult pending = goAsync();
        final Countdown queued = new Countdown(2, pending::finish);

        // the phone sensor follows also without a Bluetooth starter
        SensorEvents.bluetoothChanged(context, queued::done);

        BluetoothDevice bluetoothDevice = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        // Permission revoked while the feature is on: paused, resumes once granted again
        if (bluetoothDevice == null || !mSharedPrefs.isBluetoothEnabled()
                || !PermissionGate.isUsable(context, Feature.BLUETOOTH_TRIGGER)) {
            queued.done();
            return;
        }
        startDevice(context, mSharedPrefs, bluetoothDevice, event, queued);
    }

    @SuppressLint("MissingPermission")
    private void startDevice(Context context, SharedPrefUtil mSharedPrefs, BluetoothDevice device, StarterEvent event,
                             Countdown queued) {
        final boolean notify = mSharedPrefs.isBluetoothNotificationsEnabled();
        final RoutineDispatcher.Dispatched routines =
                RoutineStarts.bluetooth(context, device.getAddress(), device.getName(), event, notify);
        if (notify && !routines.getNames().isEmpty())
            notifyDevice(context, routines.getNames().get(0));
        routines.whenQueued(queued::done);
    }

    private void notifyDevice(Context context, String name) {
        NotificationUtil.sendSimpleNotification(new NotificationInfo(-1,
                context.getString(R.string.bluetooth),
                String.format(context.getString(R.string.bluetooth_event_triggered),
                        StarterDisplayText.INSTANCE.of(name, StarterDisplayText.MAX)),
                0, new Date()), context);
    }
}