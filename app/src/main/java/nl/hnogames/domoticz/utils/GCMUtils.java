package nl.hnogames.domoticz.utils;

import android.content.Context;
import android.util.Log;

import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticzapi.Interfaces.MobileDeviceReceiver;

/**
 * Created by heini on 08/11/2017.
 */

public class GCMUtils {
    public static void sendRegistrationIdToBackend(final Context context, final String sender_id) {
        final String UUID = DeviceUtils.getUniqueID(context);
        if (UsefulBits.isEmpty(sender_id) || UsefulBits.isEmpty(UUID))
            return;

        // The device id changed since the last registration (e.g. the switch to ANDROID_ID): remove the old
        // registration once, otherwise the server would push every message twice to this device.
        String found = DeviceUtils.getRegisteredDeviceId(context);
        if (UsefulBits.isEmpty(found))
            found = DeviceUtils.getLegacyDeviceId(context);
        final String previous = found;
        if (!UsefulBits.isEmpty(previous) && !previous.equals(UUID) && !DeviceUtils.isPreviousDeviceIdCleaned(context, previous)) {
            StaticHelper.getDomoticz(context).CleanMobileDevice(previous, new MobileDeviceReceiver() {
                @Override
                public void onSuccess() {
                    // Done once: not repeated on later registration attempts
                    DeviceUtils.setPreviousDeviceIdCleaned(context, previous);
                    cleanAndRegister(context, UUID, sender_id);
                }

                @Override
                public void onError(Exception error) {
                    cleanAndRegister(context, UUID, sender_id);
                }
            });
        } else
            cleanAndRegister(context, UUID, sender_id);
    }

    private static void cleanAndRegister(final Context context, final String UUID, final String sender_id) {
        StaticHelper.getDomoticz(context).CleanMobileDevice(UUID, new MobileDeviceReceiver() {
            @Override
            public void onSuccess() {
                // Previous id cleaned
                registerMobileForGCM(context, UUID, sender_id);
            }

            @Override
            public void onError(Exception error) {
                // Nothing to clean
                registerMobileForGCM(context, UUID, sender_id);
            }
        });
    }

    private static void registerMobileForGCM(Context context, String UUID, String senderid) {
        StaticHelper.getDomoticz(context).AddMobileDevice(UUID, senderid, new MobileDeviceReceiver() {
            @Override
            public void onSuccess() {
                Log.i("GCM", "Device registered on Domoticz");
                DeviceUtils.setRegisteredDeviceId(context, UUID);
            }

            @Override
            public void onError(Exception error) {
                if (error != null)
                    Log.i("GCM", "Device not registered on Domoticz, " + error.getClass().getSimpleName());
            }
        });
    }
}
