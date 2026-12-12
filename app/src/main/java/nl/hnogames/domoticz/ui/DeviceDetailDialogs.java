package nl.hnogames.domoticz.ui;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.widget.Toast;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;

import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.adapters.NotificationsAdapter;
import nl.hnogames.domoticz.adapters.TimersAdapter;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;
import nl.hnogames.domoticz.ui.device.LogKind;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Containers.NotificationInfo;
import nl.hnogames.domoticzapi.Containers.SwitchLogInfo;
import nl.hnogames.domoticzapi.Containers.SwitchTimerInfo;
import nl.hnogames.domoticzapi.Interfaces.NotificationReceiver;
import nl.hnogames.domoticzapi.Interfaces.SwitchLogReceiver;
import nl.hnogames.domoticzapi.Interfaces.SwitchTimerReceiver;

/**
 * The Log, Timers and Notifications entries of the overflow menu of a device card: loads the list of one device and
 * shows it in its dialog. Shared by the pages that show device cards (Switches, Dashboard, Plan).
 */
public final class DeviceDetailDialogs {
    private DeviceDetailDialogs() {
    }

    /**
     * The log of the device: the text log or history graph of a sensor, the switch log of anything else.
     *
     * @param snackbarAnchor the view the error snackbar attaches to
     * @param activity       the host activity, which speaks the error aloud when it is the MainActivity; may be null
     */
    public static void showLogs(final Context context, final View snackbarAnchor, final Activity activity, DevicesInfo device) {
        // a sensor has no switch log (it would say "No logs found"): its text log or history graph opens instead
        LogKind sensorKind = SensorLogs.kindOf(device);
        if (sensorKind != null)
            SensorLogs.show(context, snackbarAnchor, activity, device, sensorKind);
        else
            showSwitchLogs(context, snackbarAnchor, activity, device);
    }

    /** The switch log of the device (getSwitchLogs). */
    public static void showSwitchLogs(final Context context, final View snackbarAnchor, final Activity activity, DevicesInfo device) {
        StaticHelper.getDomoticz(context).getSwitchLogs(device.getIdx(), new SwitchLogReceiver() {
            @Override
            public void onReceiveSwitches(ArrayList<SwitchLogInfo> switchesLogs) {
                if (switchesLogs == null)
                    return;
                if (switchesLogs.size() <= 0) {
                    Toast.makeText(context, "No logs found.", Toast.LENGTH_LONG).show();
                } else {
                    DialogFactory.adapterList(context, context.getString(R.string.button_status_log), DialogFactory.logAdapter(context, switchesLogs));
                }
            }

            @Override
            public void onError(Exception error) {
                error(context, snackbarAnchor, activity, R.string.error_logs);
            }
        });
    }

    public static void showTimers(final Context context, final View snackbarAnchor, final Activity activity, DevicesInfo device) {
        StaticHelper.getDomoticz(context).getSwitchTimers(device.getIdx(), new SwitchTimerReceiver() {
            @Override
            public void onReceiveSwitchTimers(ArrayList<SwitchTimerInfo> switchTimers) {
                if (switchTimers == null)
                    return;
                if (switchTimers.size() <= 0) {
                    Toast.makeText(context, "No timer found.", Toast.LENGTH_LONG).show();
                } else {
                    DialogFactory.adapterList(context, context.getString(R.string.timers), new TimersAdapter(context, switchTimers));
                }
            }

            @Override
            public void onError(Exception error) {
                error(context, snackbarAnchor, activity, R.string.error_timer);
            }
        }, false);
    }

    public static void showNotifications(final Context context, final View snackbarAnchor, final Activity activity, DevicesInfo device) {
        StaticHelper.getDomoticz(context).getNotifications(device.getIdx(), new NotificationReceiver() {
            @Override
            public void onReceiveNotifications(ArrayList<NotificationInfo> notifications) {
                if (notifications == null)
                    return;
                if (notifications.size() <= 0) {
                    Toast.makeText(context, "No notifications found.", Toast.LENGTH_LONG).show();
                } else {
                    DialogFactory.adapterList(context, context.getString(R.string.category_notification), new NotificationsAdapter(context, notifications));
                }
            }

            @Override
            public void onError(Exception error) {
                error(context, snackbarAnchor, activity, R.string.error_notifications);
            }
        });
    }

    private static void error(Context context, View snackbarAnchor, Activity activity, int message) {
        UsefulBits.showSnackbar(context, snackbarAnchor, message, Snackbar.LENGTH_SHORT);
        if (activity instanceof MainActivity)
            ((MainActivity) activity).Talk(message);
    }
}
