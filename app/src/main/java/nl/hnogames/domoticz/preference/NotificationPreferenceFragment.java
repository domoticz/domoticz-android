
package nl.hnogames.domoticz.preference;

import nl.hnogames.domoticz.ui.message.MessageKind;
import nl.hnogames.domoticz.ui.message.AppMessage;
import nl.hnogames.domoticz.ui.message.AppMessages;
import android.content.Context;
import android.content.Intent;
import android.content.res.TypedArray;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.util.Log;

import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;


import java.util.List;

import nl.hnogames.domoticz.NotificationHistoryActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.permissions.PermissionManager;
import nl.hnogames.domoticz.utils.DeviceUtils;
import nl.hnogames.domoticz.utils.FirebaseConfigHelper;
import nl.hnogames.domoticz.utils.NotificationUtil;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Interfaces.MobileDeviceReceiver;

public class NotificationPreferenceFragment extends PreferenceFragmentCompat {
    @SuppressWarnings({"unused", "FieldCanBeLocal"})
    private final String TAG = NotificationPreferenceFragment.class.getSimpleName();

    @SuppressWarnings({"unused", "FieldCanBeLocal"})
    private SharedPrefUtil mSharedPrefs;
    private Context mContext;
    private ConfigInfo mConfigInfo;
    private PermissionManager permissionManager;

    private static void tintIcons(Preference preference, int color) {
        if (preference instanceof PreferenceGroup) {
            PreferenceGroup group = ((PreferenceGroup) preference);
            Drawable icon = group.getIcon();
            if (icon != null) {
                icon.setColorFilter(color, PorterDuff.Mode.SRC_IN);
            }
            for (int i = 0; i < group.getPreferenceCount(); i++) {
                tintIcons(group.getPreference(i), color);
            }
        } else {
            Drawable icon = preference.getIcon();
            if (icon != null) {
                icon.setColorFilter(color, PorterDuff.Mode.SRC_IN);
            }
        }
    }

    @Override
    public Fragment getCallbackFragment() {
        return this;
    }

    @Override
    public void onViewCreated(@androidx.annotation.NonNull android.view.View view, @androidx.annotation.Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        nl.hnogames.domoticz.utils.InsetsUtil.padBottomForHostedList(getListView());
    }

    @Override
    public void onCreate(@androidx.annotation.Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // results of the dialogs below, also one that was open over a rotation
        PreferenceDialogRouter.listen(this);
    }

    @Override
    public void onDisplayPreferenceDialog(@androidx.annotation.NonNull Preference preference) {
        // Material 3 dialogs for the notification lists and the alarm timer; every other preference keeps the stock dialog
        if (mSharedPrefs != null && PreferenceDialogRouter.show(this, preference, mSharedPrefs, null))
            return;
        super.onDisplayPreferenceDialog(preference);
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        // Load the preferences from an XML resource
        addPreferencesFromResource(R.xml.notificationpreferences);

        mContext = getActivity();
        // Notifications (Android 13+) are asked in context: when push or alarms are switched on
        permissionManager = PermissionManager.forFragment(this, (feature, granted) -> {
            if (feature == Feature.NOTIFICATIONS && !granted && isAdded())
                showSnack(getString(R.string.perm_notifications_denied), MessageKind.INFO);
        });
        mSharedPrefs = new SharedPrefUtil(mContext);
        mConfigInfo = StaticHelper.getServerUtil(getActivity()).getActiveServer().getConfigInfo(mContext);

        setIconColor();
        setPreferences();
    }

    private void setIconColor() {
        int colorAttr = R.attr.preferenceIconColor;
        TypedArray ta = mContext.getTheme().obtainStyledAttributes(new int[]{colorAttr});
        int color = ta.getColor(0, 0);
        ta.recycle();
        tintIcons(getPreferenceScreen(), color);
    }

    private void setPreferences() {
        androidx.preference.Preference NotificationLogged = findPreference("notification_show_logs");
        NotificationsMultiSelectListPreference notificationsMultiSelectListPreference = findPreference("suppressNotifications");
        NotificationsMultiSelectListPreference alarmMultiSelectListPreference = findPreference("alarmNotifications");
        final androidx.preference.Preference registrationId = findPreference("notification_registration_id");
        androidx.preference.Preference firebaseSettings = findPreference("firebase_settings");
        PreferenceCategory notificationCategory = findPreference("notificationcategory");
        androidx.preference.Preference noticiationSettings = findPreference("noticiationSettings");

        // Firebase Settings click handler
        if (firebaseSettings != null) {
            firebaseSettings.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(mContext, nl.hnogames.domoticz.FirebaseSettingsActivity.class));
                return true;
            });
        }

        androidx.preference.PreferenceCategory notificationSound = findPreference("notificationSound");
        if (notificationCategory != null && notificationSound != null)
            notificationCategory.removePreference(notificationSound);

        if (noticiationSettings != null)
            noticiationSettings.setOnPreferenceClickListener(preference -> {
                Intent intent = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS);
                intent.putExtra(Settings.EXTRA_CHANNEL_ID, NotificationUtil.CHANNEL_ID);
                intent.putExtra(Settings.EXTRA_APP_PACKAGE, mContext.getPackageName());
                startActivity(intent);
                return true;
            });

        List<String> notifications = mSharedPrefs.getReceivedNotifications();
        if (notifications == null || notifications.size() <= 0) {
            if (notificationsMultiSelectListPreference != null)
                notificationsMultiSelectListPreference.setEnabled(false);
            if (alarmMultiSelectListPreference != null)
                alarmMultiSelectListPreference.setEnabled(false);
        } else {
            if (notificationsMultiSelectListPreference != null)
                notificationsMultiSelectListPreference.setEnabled(true);
            if (alarmMultiSelectListPreference != null)
                alarmMultiSelectListPreference.setEnabled(true);
        }

        if (registrationId != null)
            registrationId.setOnPreferenceClickListener(preference -> {
                // Registering for push works without the notification permission, showing them does not
                if (!PermissionGate.isUsable(mContext, Feature.NOTIFICATIONS))
                    permissionManager.request(Feature.NOTIFICATIONS);
                pushGCMRegistrationIds();
                return true;
            });

        androidx.preference.Preference enableNotifications = findPreference("enableNotifications");
        if (enableNotifications != null)
            enableNotifications.setOnPreferenceChangeListener((preference, newValue) -> {
                if ((boolean) newValue)
                    permissionManager.request(Feature.NOTIFICATIONS);
                return true;
            });

        if (alarmMultiSelectListPreference != null)
            alarmMultiSelectListPreference.setOnPreferenceChangeListener((preference, newValue) -> {
                if (newValue instanceof java.util.Collection && !((java.util.Collection<?>) newValue).isEmpty())
                    permissionManager.request(Feature.NOTIFICATIONS);
                return true;
            });

        if (NotificationLogged != null)
            NotificationLogged.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(mContext, NotificationHistoryActivity.class));
                return true;
            });
    }

    private void showSnack(final String text, final MessageKind kind) {
        try {
            new Handler().postDelayed(() -> {
                if (getView() != null) {
                    AppMessages.show(getContext(), new AppMessage(text, kind, true));
                }
            }, (300));
        } catch (Exception ex) {
            Log.e(TAG, "No snack shown: " + ex.getMessage());
        }
    }

    private void pushGCMRegistrationIds() {
        final String UUID = DeviceUtils.getUniqueID(mContext);
        if (!mSharedPrefs.hasFirebaseConfig()) {
            showSnack(mContext.getString(R.string.firebase_config_not_configured), MessageKind.ERROR);
            return;
        }

        if (!FirebaseConfigHelper.initializeFirebase(mContext, mSharedPrefs)) {
            showSnack(mContext.getString(R.string.notification_settings_push_failed), MessageKind.ERROR);
            return;
        }

        FirebaseConfigHelper.getFirebaseToken(mContext, new FirebaseConfigHelper.TestCallback() {
            @Override
            public void onSuccess(String token) {
                pushTokenToDomoticz(UUID, token);
            }

            @Override
            public void onError(String error) {
                if (isAdded()) {
                    showSnack(mContext.getString(R.string.notification_settings_push_failed), MessageKind.ERROR);
                }
            }
        });
    }

    private void pushTokenToDomoticz(final String uuid, final String token) {
        StaticHelper.getDomoticz(mContext).CleanMobileDevice(uuid, new MobileDeviceReceiver() {
            @Override
            public void onSuccess() {
                addMobileDevice(uuid, token);
            }

            @Override
            public void onError(Exception error) {
                addMobileDevice(uuid, token);
            }
        });
    }

    private void addMobileDevice(final String uuid, final String token) {
        StaticHelper.getDomoticz(mContext).AddMobileDevice(uuid, token, new MobileDeviceReceiver() {
            @Override
            public void onSuccess() {
                DeviceUtils.setRegisteredDeviceId(mContext, uuid);
                if (isAdded())
                    showSnack(mContext.getString(R.string.notification_settings_pushed), MessageKind.SUCCESS);
            }

            @Override
            public void onError(Exception error) {
                if (isAdded())
                    showSnack(mContext.getString(R.string.notification_settings_push_failed), MessageKind.ERROR);
            }
        });
    }
}
