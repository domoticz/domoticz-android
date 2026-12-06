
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

    /**
     * get Unique ID for this device
     *
     * @param context
     * @return UUID (unique device id)
     */
    @SuppressLint({"HardwareIds", "MissingPermission"})
    public static String getUniqueID(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // We cant use the TelephonyManager anymore for getting a device id
            return Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
        } else {
            if (PermissionsUtil.canAccessDeviceState(context)) {
                final TelephonyManager tm = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);

                String tmDevice = null, tmSerial = null;
                try {
                    if (tm != null) {
                        tmDevice = tm.getDeviceId();
                        tmSerial = tm.getSimSerialNumber();
                    }
                } catch (SecurityException ignored) {
                    // permission revoked or not allowed: fall back to empty values
                }
                String androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);

                // null (e.g. no SIM) hashes as 0; non-null values keep the previous result
                int deviceHash = tmDevice != null ? tmDevice.hashCode() : 0;
                int serialHash = tmSerial != null ? tmSerial.hashCode() : 0;
                int idHash = androidId != null ? androidId.hashCode() : 0;
                UUID deviceUuid = new UUID(idHash, ((long) deviceHash << 32) | serialHash);
                return deviceUuid.toString();
            } else
                return null;
        }
    }
}