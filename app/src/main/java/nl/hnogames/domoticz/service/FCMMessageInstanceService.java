package nl.hnogames.domoticz.service;

import static android.text.TextUtils.isDigitsOnly;

import android.util.Log;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.net.URLDecoder;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.containers.NotificationInfo;
import nl.hnogames.domoticz.utils.GCMUtils;
import nl.hnogames.domoticz.utils.NotificationPolicy;
import nl.hnogames.domoticz.utils.NotificationUtil;
import nl.hnogames.domoticz.utils.UsefulBits;

public class FCMMessageInstanceService extends FirebaseMessagingService {
    private static final String TAG = "FCMMessageInstanceService";

    @Override
    public void onCreate() {
        super.onCreate();
    }

    @Override
    public void onMessageReceived(RemoteMessage remoteMessage) {
        Log.d(TAG, "Received onMessageReceived()");
        if (remoteMessage == null)
            return;

        Map data = remoteMessage.getData();

        if (data.containsKey("message") || data.containsKey("subject") || data.containsKey("body")) {
            String subject = decode(data.containsKey("subject") ? data.get("subject").toString() : "");
            String body = decode(data.containsKey("body") ? data.get("body").toString() : "");

            // If subject and body are the same, set the app name as subject
            if (!UsefulBits.isEmpty(subject) && subject.equals(body)) {
                subject = decode(data.containsKey("Name") ? data.get("Name").toString() : this.getString(R.string.app_name_domoticz));
            }

            // Determine priority
            int prio = NotificationPolicy.priority(data.containsKey("priority")
                    ? decode(data.get("priority").toString()) : null);

        // Determine device ID
        String deviceId = decode(data.containsKey("deviceid") ? data.get("deviceid").toString() : "");
        int deviceIdInt = -1;

        // First try to get device ID from 'deviceid' field
        if (!UsefulBits.isEmpty(deviceId) && isDigitsOnly(deviceId) && Integer.valueOf(deviceId) > 0) {
            deviceIdInt = Integer.valueOf(deviceId);
            Log.d(TAG, "Device ID found in 'deviceid' field: " + deviceIdInt);
        }

        // If not found, check 'extradata' field for "|Device=<idx>" format
        if (deviceIdInt == -1 && data.containsKey("extradata")) {
            String extraData = decode(data.get("extradata").toString());
            if (!UsefulBits.isEmpty(extraData)) {
                // Check for "|Device=<idx>" format
                if (extraData.contains("|Device=")) {
                    String[] parts = extraData.split("\\|");
                    for (String part : parts) {
                        if (part.startsWith("Device=")) {
                            String deviceIdStr = part.substring(7); // Skip "Device="
                            if (isDigitsOnly(deviceIdStr) && Integer.valueOf(deviceIdStr) > 0) {
                                deviceIdInt = Integer.valueOf(deviceIdStr);
                                Log.d(TAG, "Device ID found in extradata: " + deviceIdInt);
                                break;
                            }
                        }
                    }
                }
                // Also handle plain device ID in extradata (legacy support)
                else if (isDigitsOnly(extraData) && Integer.valueOf(extraData) > 0) {
                    deviceIdInt = Integer.valueOf(extraData);
                    Log.d(TAG, "Device ID found in extradata (plain): " + deviceIdInt);
                }
            }
        }

        Log.d(TAG, "Final device ID: " + deviceIdInt);

            // Send notification
            CountDownLatch alarm = RingtonePlayingService.expectAlarm();
            if (NotificationUtil.sendSimpleNotification(new NotificationInfo(deviceIdInt, subject, body, prio, new Date()), this))
                RingtonePlayingService.awaitAlarm(alarm);
        }
    }

    private String decode(String str) {
        if (str != null) {
            try {
                return URLDecoder.decode(str, "UTF-8");
            } catch (Exception e) {
                Log.i(TAG, "A push text could not be decoded");
            }
        }
        return str;
    }

    @Override
    public void onNewToken(String token) {
        super.onNewToken(token);
        GCMUtils.sendRegistrationIdToBackend(this, token);
    }
}
