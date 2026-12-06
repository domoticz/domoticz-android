
package nl.hnogames.domoticz.utils;

import android.Manifest;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.fastaccess.permission.base.PermissionFragmentHelper;
import com.fastaccess.permission.base.PermissionHelper;

import nl.hnogames.domoticz.R;

public class PermissionsUtil {

    //these permissions are needed for Wifi scanning
    public static final String[] INITIAL_LOCATION_PERMS = {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
    };

    public static final String[] BACKGROUND_LOCATION_PERMS = {
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
    };

    //these permissions are needed for storing camera images
    public static final String[] INITIAL_STORAGE_PERMS = {
    };

    //these permissions are needed for getting device id / notifications
    public static final String[] INITIAL_DEVICE_PERMS = {
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.POST_NOTIFICATIONS
    };
    //these permissions are needed for scanning qrcodes
    public static final String[] INITIAL_CAMERA_PERMS = {
            Manifest.permission.CAMERA
    };
    //these permissions are needed for bluetooth
    public static final String[] INITIAL_BLUETOOTH_PERMS = {
            Manifest.permission.BLUETOOTH,
            Manifest.permission.BLUETOOTH_ADMIN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN
    };
    //these permissions are needed for recording audio
    public static final String[] INITIAL_AUDIO_PERMS = {
            Manifest.permission.RECORD_AUDIO
    };
    //these permissions are needed for fingerprint
    public static final String[] INITIAL_FINGERPRINT_PERMS = {
            Manifest.permission.USE_BIOMETRIC
    };
    //these permissions are needed for beacons
    public static final String[] INITIAL_BEACON_PERMS = {
            Manifest.permission.BLUETOOTH,
            Manifest.permission.BLUETOOTH_ADMIN,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
    };

    //This range is from 0 to 255!!
    public static final int INITIAL_LOCATION_REQUEST = 111;
    public static final int INITIAL_IMPORT_SETTINGS_REQUEST = 122;
    public static final int INITIAL_EXPORT_SETTINGS_REQUEST = 133;
    public static final int INITIAL_CAMERA_REQUEST = 144;
    public static final int INITIAL_DEVICE_REQUEST = 155;
    public static final int INITIAL_AUDIO_REQUEST = 166;
    public static final int INITIAL_FINGERPRINT_REQUEST = 177;

    @SuppressWarnings("unused")
    private static final String TAG = PermissionsUtil.class.getSimpleName();

    public static boolean canAccessLocation(Context context) {
        return (hasPermission(Manifest.permission.ACCESS_FINE_LOCATION, context));
    }

    public static boolean canAccessBackgroundLocation(Context context) {
        return (hasPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION, context));
    }

    public static boolean canAccessStorage(Context context) {
        return true;
    }

    public static boolean canAccessFingerprint(Context context) {
        return (hasPermission(Manifest.permission.USE_BIOMETRIC, context));
    }

    public static boolean canAccessCamera(Context context) {
        return (hasPermission(Manifest.permission.CAMERA, context));
    }

    public static boolean canAccessBluetooth(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return (hasPermission(Manifest.permission.BLUETOOTH, context)) && hasPermission(Manifest.permission.BLUETOOTH_SCAN, context) && (hasPermission(Manifest.permission.BLUETOOTH_ADMIN, context) && (hasPermission(Manifest.permission.BLUETOOTH_CONNECT, context)));
        } else {
            return (hasPermission(Manifest.permission.BLUETOOTH, context)) && (hasPermission(Manifest.permission.BLUETOOTH_ADMIN, context));
        }
    }

    /**
     * Permissions required to start the (location type) beacon foreground service:
     * location, plus BLUETOOTH_SCAN on API 31+.
     */
    public static boolean canStartBeaconScanning(Context context) {
        if (!canAccessLocation(context))
            return false;
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || hasPermission(Manifest.permission.BLUETOOTH_SCAN, context);
    }

    public static boolean canAccessDeviceState(Context context) {
        return (hasPermission(Manifest.permission.READ_PHONE_STATE, context));
    }

    public static boolean canAccessAudioState(Context context) {
        return (hasPermission(Manifest.permission.RECORD_AUDIO, context));
    }

    private static boolean hasPermission(String permission, Context context) {
        // Using ContextCompat.checkSelfPermission will work on all API versions
        return (PackageManager.PERMISSION_GRANTED
                == ContextCompat.checkSelfPermission(context, permission));
    }

    public static AlertDialog getAlertDialog(Context context, final PermissionFragmentHelper permissionFragmentHelper, String title, String description, final String[] permissions) {
        return getAlertDialog(context, permissionFragmentHelper, title, description, permissions, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
            }
        });
    }

    public static AlertDialog getAlertDialog(Context context, final PermissionFragmentHelper permissionFragmentHelper, String title, String description, final String[] permissions, DialogInterface.OnClickListener oncancel) {
        AlertDialog builder = new AlertDialog.Builder(context)
                .setTitle(title)
                .create();
        builder.setButton(DialogInterface.BUTTON_POSITIVE, context.getString(R.string.request_again), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                permissionFragmentHelper.requestAfterExplanation(permissions);
            }
        });
        builder.setButton(DialogInterface.BUTTON_NEGATIVE, context.getString(R.string.cancel), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
            }
        });
        builder.setMessage(description);
        return builder;
    }

    public static AlertDialog getAlertDialog(Context context, final PermissionFragmentHelper permissionFragmentHelper, String title, String description, final String permission) {
        AlertDialog builder = new AlertDialog.Builder(context)
                .setTitle(title)
                .create();
        builder.setButton(DialogInterface.BUTTON_POSITIVE, "Request", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                permissionFragmentHelper.requestAfterExplanation(permission);
            }
        });
        builder.setMessage(description);
        return builder;
    }


    public static AlertDialog getAlertDialog(Context context, final PermissionHelper permissionFragmentHelper, String title, String description, final String[] permissions) {
        return getAlertDialog(context, permissionFragmentHelper, title, description, permissions, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
            }
        });
    }

    public static AlertDialog getAlertDialog(Context context, final PermissionHelper permissionFragmentHelper, String title, String description, final String[] permissions, DialogInterface.OnClickListener oncancel) {
        AlertDialog builder = new AlertDialog.Builder(context)
                .setTitle(title)
                .create();
        builder.setButton(DialogInterface.BUTTON_POSITIVE, context.getString(R.string.request_again), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                permissionFragmentHelper.requestAfterExplanation(permissions);
            }
        });
        builder.setButton(DialogInterface.BUTTON_NEGATIVE, context.getString(R.string.cancel), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
            }
        });
        builder.setMessage(description);
        return builder;
    }

    public static AlertDialog getAlertDialog(Context context, final PermissionHelper permissionFragmentHelper, String title, String description, final String permission) {
        AlertDialog builder = new AlertDialog.Builder(context)
                .setTitle(title)
                .create();
        builder.setButton(DialogInterface.BUTTON_POSITIVE, "Request", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                permissionFragmentHelper.requestAfterExplanation(permission);
            }
        });
        builder.setMessage(description);
        return builder;
    }
}