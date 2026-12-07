
package nl.hnogames.domoticz.utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.telephony.TelephonyManager;

import java.util.UUID;

import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.DomoticzValues;

public class DeviceUtils {

    //Check is a Domoticz Device is toggable by NFC, Geofences or QRCodes
    public static boolean isAutomatedToggableDevice(DevicesInfo mDeviceInfo) {
        if (mDeviceInfo.equals(null))
            return false;
        if (mDeviceInfo.getSwitchTypeVal() == 0 &&
                (mDeviceInfo.getSwitchType() == null)) {
            if ((mDeviceInfo.getSubType() != null && DomoticzValues.Device.Utility.SubType.SETPOINT.equalsIgnoreCase(mDeviceInfo.getSubType())) ||
                    (mDeviceInfo.getSubType() != null && mDeviceInfo.getSubType().equals(DomoticzValues.Device.Utility.SubType.SMARTWARES))) {
                return true;
            } else {
                switch (mDeviceInfo.getType()) {
                    case DomoticzValues.Scene.Type.GROUP:
                    case DomoticzValues.Scene.Type.SCENE:
                        return true;
                    case DomoticzValues.Device.Utility.Type.THERMOSTAT:
                        return false;
                    case DomoticzValues.Device.Utility.Type.HEATING:
                        return false;
                    default:
                        return false;
                }
            }
        } else if ((mDeviceInfo.getSwitchType() == null)) {
            return false;
        } else {
            switch (mDeviceInfo.getSwitchTypeVal()) {
                case DomoticzValues.Device.Type.Value.ON_OFF:
                case DomoticzValues.Device.Type.Value.MEDIAPLAYER:
                case DomoticzValues.Device.Type.Value.DOORLOCK:
                case DomoticzValues.Device.Type.Value.DOORCONTACT:
                    switch (mDeviceInfo.getSwitchType()) {
                        case DomoticzValues.Device.Type.Name.SECURITY:
                            return false;
                        default:
                            return true;
                    }
                case DomoticzValues.Device.Type.Value.X10SIREN:
                case DomoticzValues.Device.Type.Value.MOTION:
                case DomoticzValues.Device.Type.Value.CONTACT:
                case DomoticzValues.Device.Type.Value.DUSKSENSOR:
                case DomoticzValues.Device.Type.Value.SMOKE_DETECTOR:
                case DomoticzValues.Device.Type.Value.DOORBELL:
                case DomoticzValues.Device.Type.Value.PUSH_ON_BUTTON:
                case DomoticzValues.Device.Type.Value.PUSH_OFF_BUTTON:
                case DomoticzValues.Device.Type.Value.DIMMER:
                case DomoticzValues.Device.Type.Value.BLINDPERCENTAGE:
                case DomoticzValues.Device.Type.Value.SELECTOR:
                case DomoticzValues.Device.Type.Value.BLINDS:
                case DomoticzValues.Device.Type.Value.BLINDVENETIAN:
                case DomoticzValues.Device.Type.Value.BLINDVENETIANUS:
                    return true;
                default:
                    return false;
            }
        }
    }

    public static boolean isSupportedForExternalControl(DevicesInfo mDeviceInfo) {
        if (mDeviceInfo.equals(null))
            return false;
        if (mDeviceInfo.getSwitchTypeVal() == 0 &&
                (mDeviceInfo.getSwitchType() == null)) {
            if ((mDeviceInfo.getSubType() != null && DomoticzValues.Device.Utility.SubType.SETPOINT.equalsIgnoreCase(mDeviceInfo.getSubType())) ||
                    (mDeviceInfo.getSubType() != null && mDeviceInfo.getSubType().equals(DomoticzValues.Device.Utility.SubType.SMARTWARES))) {
                return true;
            } else {
                switch (mDeviceInfo.getType()) {
                    case DomoticzValues.Scene.Type.GROUP:
                        return true;
                    case DomoticzValues.Scene.Type.SCENE:
                        return true;
                    case DomoticzValues.Device.Utility.Type.THERMOSTAT:
                    case DomoticzValues.Device.Utility.Type.HEATING:
                        return false;
                    default:
                        return false;
                }
            }
        } else if ((mDeviceInfo.getSwitchType() == null)) {
            return false;
        } else {
            switch (mDeviceInfo.getSwitchTypeVal()) {
                case DomoticzValues.Device.Type.Value.ON_OFF:
                case DomoticzValues.Device.Type.Value.DOORLOCK:
                case DomoticzValues.Device.Type.Value.DOORCONTACT:
                    switch (mDeviceInfo.getSwitchType()) {
                        case DomoticzValues.Device.Type.Name.SECURITY:
                            return false;
                        default:
                            return true;
                    }
                case DomoticzValues.Device.Type.Value.X10SIREN:
                case DomoticzValues.Device.Type.Value.MOTION:
                case DomoticzValues.Device.Type.Value.CONTACT:
                case DomoticzValues.Device.Type.Value.DUSKSENSOR:
                case DomoticzValues.Device.Type.Value.SMOKE_DETECTOR:
                case DomoticzValues.Device.Type.Value.DOORBELL:
                case DomoticzValues.Device.Type.Value.PUSH_ON_BUTTON:
                case DomoticzValues.Device.Type.Value.PUSH_OFF_BUTTON:
                case DomoticzValues.Device.Type.Value.DIMMER:
                case DomoticzValues.Device.Type.Value.BLINDPERCENTAGE:
                case DomoticzValues.Device.Type.Value.BLINDS:
                case DomoticzValues.Device.Type.Value.BLINDVENETIAN:
                case DomoticzValues.Device.Type.Value.BLINDVENETIANUS:
                    return true;
                default:
                    return false;
            }
        }
    }

    private static final String DEVICE_ID_PREFS = "device_id_state";
    private static final String KEY_REGISTERED_DEVICE_ID = "registered_device_id";

    /**
     * get Unique ID for this device (ANDROID_ID on every Android version, no permission needed)
     *
     * @param context
     * @return unique device id, null when unavailable
     */
    @SuppressLint("HardwareIds")
    public static String getUniqueID(Context context) {
        String androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
        return UsefulBits.isEmpty(androidId) ? null : androidId;
    }

    /**
     * The id this app registered for push on the Domoticz server the last time, null when unknown.
     */
    public static String getRegisteredDeviceId(Context context) {
        return context.getApplicationContext().getSharedPreferences(DEVICE_ID_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_REGISTERED_DEVICE_ID, null);
    }

    public static void setRegisteredDeviceId(Context context, String id) {
        context.getApplicationContext().getSharedPreferences(DEVICE_ID_PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_REGISTERED_DEVICE_ID, id).apply();
    }

    /** Whether the stale registration of [id] was already removed from the server. */
    public static boolean isPreviousDeviceIdCleaned(Context context, String id) {
        return id != null && id.equals(context.getApplicationContext().getSharedPreferences(DEVICE_ID_PREFS, Context.MODE_PRIVATE)
                .getString("previous_device_id_cleaned", null));
    }

    public static void setPreviousDeviceIdCleaned(Context context, String id) {
        context.getApplicationContext().getSharedPreferences(DEVICE_ID_PREFS, Context.MODE_PRIVATE)
                .edit().putString("previous_device_id_cleaned", id).apply();
    }

    /**
     * Device id older app versions registered on Android 9 and below (IMEI/SIM based). It is only readable
     * when the phone permission was granted earlier (it is never requested any more) and is only used to
     * remove the stale registration once after the switch to ANDROID_ID.
     *
     * @return the legacy id, or null when not available
     */
    @SuppressLint({"HardwareIds", "MissingPermission"})
    public static String getLegacyDeviceId(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                || androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED)
            return null;
        try {
            final TelephonyManager tm = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
            String tmDevice = null, tmSerial = null;
            if (tm != null) {
                tmDevice = tm.getDeviceId();
                tmSerial = tm.getSimSerialNumber();
            }
            String androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
            int deviceHash = tmDevice != null ? tmDevice.hashCode() : 0;
            int serialHash = tmSerial != null ? tmSerial.hashCode() : 0;
            int idHash = androidId != null ? androidId.hashCode() : 0;
            return new UUID(idHash, ((long) deviceHash << 32) | serialHash).toString();
        } catch (SecurityException e) {
            return null;
        }
    }
}
