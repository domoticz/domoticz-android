
package nl.hnogames.domoticz.utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.TypedArray;
import android.database.Cursor;
import android.net.Uri;
import android.preference.PreferenceManager;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.util.Log;
import android.widget.Toast;

import com.google.android.gms.location.Geofence;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.EnumSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import nl.hnogames.domoticz.triggers.routine.FiringPath;
import nl.hnogames.domoticz.triggers.routine.RoutineSideEffects;
import nl.hnogames.domoticz.triggers.routine.RoutineStarts;
import nl.hnogames.domoticz.triggers.routine.TodaysStarts;
import nl.hnogames.domoticz.BuildConfig;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.containers.BeaconInfo;
import nl.hnogames.domoticz.containers.BluetoothInfo;
import nl.hnogames.domoticz.containers.LocationInfo;
import nl.hnogames.domoticz.containers.NFCInfo;
import nl.hnogames.domoticz.containers.NotificationInfo;
import nl.hnogames.domoticz.containers.QRCodeInfo;
import nl.hnogames.domoticz.containers.SpeechInfo;
import nl.hnogames.domoticz.containers.WifiInfo;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.navigation.NavSelectionMigration;
import nl.hnogames.domoticz.triggers.TriggerJson;
import nl.hnogames.domoticz.triggers.TriggerKind;
import nl.hnogames.domoticz.triggers.ServerScoped;
import nl.hnogames.domoticz.triggers.TriggerMigration;
import nl.hnogames.domoticz.triggers.TriggerPrefs;
import nl.hnogames.domoticz.triggers.TriggerStamp;
import nl.hnogames.domoticz.triggers.TriggerStore;
import nl.hnogames.domoticz.triggers.routine.LostCodes;
import nl.hnogames.domoticz.triggers.routine.RoutineRepairs;
import nl.hnogames.domoticz.triggers.routine.RoutineStore;
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters;
import nl.hnogames.domoticzapi.Containers.Language;
import nl.hnogames.domoticzapi.Containers.ServerUpdateInfo;
import nl.hnogames.domoticzapi.Interfaces.LanguageReceiver;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

@SuppressWarnings("SpellCheckingInspection")
public class SharedPrefUtil {

    private final EnumSet<LostCodes> lostCodes = EnumSet.noneOf(LostCodes.class);
    private static final String PREF_ADS_COUNTER = "adsCounter";

    private static final int NR_OF_HISTORY = 100;
    private static final String PREF_MULTI_SERVER = "enableMultiServers";
    private static final String PREF_STARTUP_PROTECTION_ENABLED = "enableSecurity";
    private static final String PREF_CUSTOM_WEAR = "enableWearItems";
    private static final String PREF_CUSTOM_AUTOLIST = "enableAutoItems";
    private static final String PREF_CUSTOM_AUTO = "enableAutoNotifications";
    private static final String PREF_ENABLE_NFC = "enableNFC";
    private static final String PREF_ENABLE_Bluetooth = "enableBluetooth";
    private static final String PREF_ENABLE_WIFI = "enableWifi";
    private static final String PREF_ENABLE_BEACON = "enableBeacon";
    private static final String PREF_CUSTOM_WEAR_ITEMS = "wearItems";
    private static final String PREF_CUSTOM_AUTO_ITEMS = "autolistItems";
    private static final String PREF_AUTO_DASHBOARD_ITEMS = "autoDashboardItems";
    private static final String PREF_AUTO_SWITCHES_ITEMS = "autoSwitchesItems";
    private static final String PREF_AUTO_TEMPERATURE_ITEMS = "autoTemperatureItems";
    private static final String PREF_AUTO_WEATHER_ITEMS = "autoWeatherItems";
    private static final String PREF_AUTO_UTILITIES_ITEMS = "autoUtilitiesItems";
    private static final String PREF_AUTO_SCENES_ITEMS = "autoScenesItems";
    private static final String PREF_ALWAYS_ON = "alwayson";
    private static final String PREF_AUTO_REFRESH = "autorefresh";
    private static final String PREF_AUTO_REFRESH_TIMER = "autorefreshTimer";
    private static final String PREF_NOTIFICATION_VIBRATE = "notification_vibrate";
    private static final String PREF_NOTIFICATION_SOUND = "notification_sound";
    private static final String PREF_DISPLAY_LANGUAGE = "displayLanguage";
    private static final String PREF_SAVED_LANGUAGE = "savedLanguage";
    private static final String PREF_SAVED_LANGUAGE_DATE = "savedLanguageDate";
    private static final String PREF_STARTUP_SCREEN = "startup_nav";
    private static final String PREF_TASK_SCHEDULED = "task_scheduled";
    private static final String PREF_NAVIGATION_ITEMS = "show_nav_items";
    private static final String PREF_NFC_TAGS = "nfc_tags";
    private static final String PREF_BLUETOOTH = "bluetooth";
    private static final String PREF_WIFI = "wifi";
    private static final String PREF_LAST_WIFI = "lastWifiConnection";
    private static final String PREF_BEACON = "beacon";
    private static final String PREF_QR_CODES = "qr_codes";
    private static final String PREF_SPEECH_COMMANDS = "speech_commands";
    private static final String PREF_GEOFENCE_LOCATIONS = "geofence_locations";
    private static final String PREF_GEOFENCE_ENABLED = "geofence_enabled";
    private static final String PREF_GEOFENCE_NOTIFICATIONS_ENABLED = "geofence_notifications_enabled";
    private static final String PREF_BLUETOOTH_NOTIFICATIONS_ENABLED = "bluetooth_notifications_enabled";
    private static final String PREF_WIFI_NOTIFICATIONS_ENABLED = "wifi_notifications_enabled";
    private static final String PREF_BEACON_NOTIFICATIONS_ENABLED = "beacon_notifications_enabled";
    private static final String PREF_SPEECH_ENABLED = "enableSpeech";
    private static final String PREF_SPEECH_TEMPLATES = "speechTemplates";
    private static final String PREF_QRCODE_ENABLED = "enableQRCode";
    private static final String PREF_GEOFENCE_STARTED = "geofence_started";
    private static final String PREF_ADVANCED_SETTINGS_ENABLED = "advanced_settings_enabled";
    private static final String PREF_SAVED_LANGUAGE_STRING = "savedLanguageString";
    private static final String PREF_FIRST_START = "isFirstStart";
    private static final String PREF_WELCOME_SUCCESS = "welcomeSuccess";
    private static final String PREF_ENABLE_NOTIFICATIONS = "enableNotifications";
    private static final String PREF_OVERWRITE_NOTIFICATIONS = "overwriteNotifications";
    private static final String PREF_SUPPRESS_NOTIFICATIONS = "suppressNotifications";
    private static final String PREF_ALARM_NOTIFICATIONS = "alarmNotifications";
    private static final String PREF_RECEIVED_NOTIFICATIONS = "receivedNotifications";
    private static final String PREF_RECEIVED_NOTIFICATIONS_LOG = "receivedNotificationsLogv3";
    private static final String PREF_TALK_BACK = "talkBack";
    private static final String PREF_ALARM_TIMER = "alarmNotificationTimer";
    private static final String PREF_TEMP_MIN = "tempMinValue";
    private static final String PREF_TEMP_MAX = "tempMaxValue";
    private static final String PREF_SORT_LIST = "customSortList";
    private static final String PREF_DASHBOARD_CLOCK = "dashboardShowClock";
    private static final String PREF_DASHBOARD_PLANS = "dashboardShowPlans";
    private static final String PREF_DASHBOARD_CAMERA = "dashboardShowCamera";
    private static final String PREF_SHOW_RANGE_BARS = "showRangeBars";
    private static final String PREF_NAV_SIDEBAR_EXPANDED = "navSidebarExpanded";
    private static final String PREF_OLD_VERIONS_DIALOG_SHOWN = "oldVersion";

    // Firebase Configuration
    private static final String PREF_FCM_PROJECT_ID = "fcm_project_id";
    private static final String PREF_FCM_APP_ID = "fcm_app_id";
    private static final String PREF_FCM_API_KEY = "fcm_api_key";
    private static final String PREF_FCM_SENDER_ID = "fcm_sender_id";

    private static final String PREF_WIZARD_REMOVED_MIGRATED = "wizard_removed_migrated";
    private static final String PREF_ENERGY_NAV_ADDED_MIGRATED = "energy_nav_added_migrated";
    // Every localized value the (removed) wizard drawer item has ever been stored under.
    private static final String[] LEGACY_WIZARD_TITLES = {
            "Welcome Wizard", "Welkom Wizard", "Anṣuf ɣer Wizard", "Asistente de bienvenida",
            "Assistant d'accueil", "Assistente de boas-vindas", "Auxiliar de benvinguda",
            "Beállítási Varázsló", "Installazione guidata", "Introduction", "Kreator powitalny",
            "Ohjattu käyttöönotto", "Startguide", "Uvítací sprievodca", "Velkomst guiden",
            "Velkomstveiviseren", "Vítá vás Průvodce", "Willkommensassistent",
            "Čarobnjak dobrodošlice", "Čarovnik ob dobrodošlici", "Добре дошли в съветника",
            "Майстер налаштуваннь", "Установщик приветствия", "欢迎向导"
    };
    private final String TAG = "Shared Pref util";
    @SuppressWarnings("FieldCanBeLocal")
    private final String PREF_SORT_CUSTOM = "sortCustom";
    @SuppressWarnings("FieldCanBeLocal")
    private final String PREF_LOCK_SORT_CUSTOM = "lockSortCustom";
    @SuppressWarnings("FieldCanBeLocal")
    private final Context mContext;
    private final SharedPreferences prefs;
    private final SharedPreferences.Editor editor;
    private final Gson gson;
    private final TriggerStore triggerStore;

    @SuppressLint("CommitPrefEdits")
    public SharedPrefUtil(Context mContext) {
        this.mContext = mContext;
        prefs = PreferenceManager.getDefaultSharedPreferences(mContext);
        editor = prefs.edit();
        gson = new Gson();
        triggerStore = new TriggerStore(new TriggerPrefs() {
            @Override
            public String getString(String key) {
                return prefs.getString(key, null);
            }

            @Override
            public void putString(String key, String value) {
                editor.putString(key, value);
                editor.commit();
            }
        }, gson);
        migrateWizardRemoval();
        migrateEnergyNav();
        migrateTriggerServers();
    }

    public boolean addPlansToDashboard() {
        return prefs.getBoolean(PREF_DASHBOARD_PLANS, true);
    }

    public boolean addClockToDashboard() {
        return prefs.getBoolean(PREF_DASHBOARD_CLOCK, true);
    }

    public boolean addCameraToDashboard() {
        return prefs.getBoolean(PREF_DASHBOARD_CAMERA, false);
    }

    /** Whether the sidebar next to the content is open on wide windows (default: the icon rail). */
    public boolean isNavSidebarExpanded() {
        return prefs.getBoolean(PREF_NAV_SIDEBAR_EXPANDED, false);
    }

    public void setNavSidebarExpanded(boolean expanded) {
        editor.putBoolean(PREF_NAV_SIDEBAR_EXPANDED, expanded).apply();
    }

    /** Whether sensor and thermostat cards show their range bar (default on). */
    public boolean showRangeBars() {
        return prefs.getBoolean(PREF_SHOW_RANGE_BARS, true);
    }

    public int getAdsCounter() {
        return prefs.getInt(PREF_ADS_COUNTER, 0);
    }

    public void setAdsCounter(int id) {
        editor.putInt(PREF_ADS_COUNTER, id).apply();
        editor.commit();
    }

    public boolean showOldVersionDialog() {
        if (BuildConfig.NEW_VERSION)
            return false;

        return prefs.getBoolean(PREF_OLD_VERIONS_DIALOG_SHOWN, true);
    }

    public void OldVersionDialogShown() {
        editor.putBoolean(PREF_OLD_VERIONS_DIALOG_SHOWN, false).apply();
        editor.commit();
    }

    public boolean isMultiServerEnabled() {
        return prefs.getBoolean(PREF_MULTI_SERVER, false);
    }

    public boolean isStartupSecurityEnabled() {
        return prefs.getBoolean(PREF_STARTUP_PROTECTION_ENABLED, false);
    }

    public void setStartupSecurityEnabled(Boolean set) {
        editor.putBoolean(PREF_STARTUP_PROTECTION_ENABLED, set).apply();
        editor.commit();
    }

    public boolean isNotificationsEnabled() {
        return prefs.getBoolean(PREF_ENABLE_NOTIFICATIONS, true);
    }

    public boolean OverWriteNotifications() {
        return prefs.getBoolean(PREF_OVERWRITE_NOTIFICATIONS, false);
    }

    public boolean enableCustomSorting() {
        return prefs.getBoolean(PREF_SORT_CUSTOM, false);
    }

    public boolean isCustomSortingLocked() {
        return prefs.getBoolean(PREF_LOCK_SORT_CUSTOM, false);
    }

    public boolean getAlwaysOn() {
        return prefs.getBoolean(PREF_ALWAYS_ON, false);
    }

    public boolean getAutoRefresh() {
        return prefs.getBoolean(PREF_AUTO_REFRESH, false);
    }

    public int getAutoRefreshTimer() {
        try {
            // a stored value under the minimum is read as the minimum, and left as it is
            Integer value = nl.hnogames.domoticz.preference.PrefBounds.readAutoRefresh(prefs.getString(PREF_AUTO_REFRESH_TIMER, "5"));
            if (value == null) {
                editor.putString(PREF_AUTO_REFRESH_TIMER, "5").apply();
                return 5;
            }
            return value;
        } catch (Exception ex) {
            editor.putString(PREF_AUTO_REFRESH_TIMER, "5").apply();
            return 5;
        }
    }

    public int getAlarmTimer() {
        try {
            String timer = prefs.getString(PREF_ALARM_TIMER, "5");
            return Integer.valueOf(timer);
        } catch (Exception ex) {
            editor.putString(PREF_ALARM_TIMER, "5").apply();
            return 5;
        }
    }

    public int getTemperatureSetMin(String tempType) {
        if (UsefulBits.isEmpty(tempType) || tempType.equals("C")) {
            try {
                int value = Integer.valueOf(prefs.getString(PREF_TEMP_MIN, "10"));
                if (value == -1) {
                    editor.putString(PREF_TEMP_MIN, "10").apply();
                    return 10;
                }
                return value;
            } catch (Exception ex) {
                editor.putString(PREF_TEMP_MIN, "10").apply();
                return 10;
            }
        } else {
            try {
                int value = Integer.valueOf(prefs.getString(PREF_TEMP_MIN, "60"));
                if (value == -1) {
                    editor.putString(PREF_TEMP_MIN, "60").apply();
                    return 60;
                }
                return value;
            } catch (Exception ex) {
                editor.putString(PREF_TEMP_MIN, "60").apply();
                return 60;
            }
        }
    }

    public int getTemperatureSetMax(String tempType) {
        if (UsefulBits.isEmpty(tempType) || tempType.equals("C")) {
            try {
                int value = Integer.valueOf(prefs.getString(PREF_TEMP_MAX, "30"));
                if (value == -1) {
                    editor.putString(PREF_TEMP_MAX, "30").apply();
                    return 30;
                }
                return value;
            } catch (Exception ex) {
                editor.putString(PREF_TEMP_MAX, "30").apply();
                return 30;
            }
        } else {
            try {
                int value = Integer.valueOf(prefs.getString(PREF_TEMP_MAX, "90"));
                if (value == -1) {
                    editor.putString(PREF_TEMP_MAX, "90").apply();
                    return 90;
                }
                return value;
            } catch (Exception ex) {
                editor.putString(PREF_TEMP_MAX, "90").apply();
                return 90;
            }
        }
    }

    public void completeCard(String cardTag) {
        editor.putBoolean("CARD" + cardTag, true).apply();
    }

    public boolean isCardCompleted(String cardTag) {
        return prefs.getBoolean("CARD" + cardTag, false);
    }

    public void savePreviousColor(int idx, int color, int position) {
        editor.putInt("COLOR" + idx, color).apply();
        editor.putInt("COLORPOSITION" + idx, position).apply();
        editor.commit();
    }

    public int getPreviousColor(int idx) {
        return prefs.getInt("COLOR" + idx, 0);
    }

    public int getPreviousColorPosition(int idx) {
        return prefs.getInt("COLORPOSITION" + idx, 0);
    }

    public boolean isFirstStart() {
        return prefs.getBoolean(PREF_FIRST_START, true);
    }

    public void setFirstStart(boolean firstStart) {
        editor.putBoolean(PREF_FIRST_START, firstStart).apply();
    }

    public boolean isWelcomeWizardSuccess() {
        return prefs.getBoolean(PREF_WELCOME_SUCCESS, false);
    }

    public void setWelcomeWizardSuccess(boolean success) {
        editor.putBoolean(PREF_WELCOME_SUCCESS, success).apply();
    }

    public List<String> getSortingList(String listName) {
        if (!prefs.contains(listName + PREF_SORT_LIST))
            return null;
        String sortString = prefs.getString(listName + PREF_SORT_LIST, null);
        if (!UsefulBits.isEmpty(sortString))
            return Arrays.asList(sortString.split(","));
        return null;
    }

    public void saveSortingList(String listName, List<String> ids) {
        if (ids != null)
            editor.putString(listName + PREF_SORT_LIST, TextUtils.join(",", ids)).apply();
        else
            editor.putString(listName + PREF_SORT_LIST, null).apply();
        editor.commit();
    }

    /**
     * Get's the users preference to vibrate on notifications
     *
     * @return true to vibrate
     */
    public boolean getNotificationVibrate() {
        return prefs.getBoolean(PREF_NOTIFICATION_VIBRATE, true);
    }

    /**
     * Get's the URL for the notification sound
     *
     * @return Notification sound URL
     */
    public String getNotificationSound() {
        return prefs.getString(PREF_NOTIFICATION_SOUND, null);
    }

    /**
     * Get's a list of suppressed notifications
     *
     * @return list of suppressed notifications
     */
    public List<String> getSuppressedNotifications() {
        if (!prefs.contains(PREF_SUPPRESS_NOTIFICATIONS)) return null;

        Set<String> notifications = prefs.getStringSet(PREF_SUPPRESS_NOTIFICATIONS, null);
        if (notifications != null) {
            List<String> notificationsValues = new ArrayList<>();
            for (String s : notifications) {
                notificationsValues.add(s);
            }
            return notificationsValues;
        } else return null;
    }

    /**
     * Get's a list of alarm notifications
     *
     * @return list of alarm notifications
     */
    public List<String> getAlarmNotifications() {
        if (!prefs.contains(PREF_ALARM_NOTIFICATIONS)) return null;

        Set<String> notifications = prefs.getStringSet(PREF_ALARM_NOTIFICATIONS, null);
        if (notifications != null) {
            List<String> notificationsValues = new ArrayList<>();

            for (String s : notifications) {
                notificationsValues.add(s);
            }
            return notificationsValues;
        } else return null;
    }

    /**
     * Get's a list of received notifications
     *
     * @return List of received notifications
     */
    public List<String> getReceivedNotifications() {
        if (!prefs.contains(PREF_RECEIVED_NOTIFICATIONS)) return null;

        Set<String> notifications = prefs.getStringSet(PREF_RECEIVED_NOTIFICATIONS, null);
        if (notifications != null) {
            List<String> notificationsValues = new ArrayList<>();

            for (String s : notifications) {
                notificationsValues.add(s);
            }
            java.util.Collections.sort(notificationsValues);
            return notificationsValues;
        } else return null;
    }

    /**
     * Get's a list of received notifications
     *
     * @return List of received notifications
     */
    public List<NotificationInfo> getLoggedNotifications() {
        if (!prefs.contains(PREF_RECEIVED_NOTIFICATIONS_LOG))
            return null;
        String json = prefs.getString(PREF_RECEIVED_NOTIFICATIONS_LOG, null);
        if (!UsefulBits.isEmpty(json)) {
            List<NotificationInfo> notifications = gson.fromJson(json, new TypeToken<List<NotificationInfo>>() {
            }.getType());
            if (notifications != null)
                Collections.sort(notifications);
            return notifications;
        } else
            return null;
    }

    /**
     * Adds the notification to the list of received notifications (only unique ones are stored)
     *
     * @param notification Notification string to add
     */
    public void addLoggedNotification(NotificationInfo notification) {
        if (notification == null)
            return;

        try {
            List<NotificationInfo> notifications = getLoggedNotifications();
            if (notifications == null)
                notifications = new ArrayList<>();

            notifications.add(notification);
            if (notifications.size() > NR_OF_HISTORY) {
                Collections.sort(notifications);
                notifications.remove(0);
            }
            editor.putString(PREF_RECEIVED_NOTIFICATIONS_LOG, gson.toJson(notifications)).apply();
        } catch (Exception ex) {
            Log.e(TAG, "Failed to save received notification: " + ex.getMessage());
        }
    }

    /**
     * Adds the notification to the list of received notifications (only unique ones are stored)
     *
     * @param notification Notification string to add
     */
    public void addUniqueReceivedNotification(String notification) {
        if (UsefulBits.isEmpty(notification))
            return;

        try {
            Set<String> notifications;
            if (!prefs.contains(PREF_RECEIVED_NOTIFICATIONS)) {
                notifications = new HashSet<>();
                notifications.add(notification);
                editor.putStringSet(PREF_RECEIVED_NOTIFICATIONS, notifications).apply();
            } else {
                notifications = prefs.getStringSet(PREF_RECEIVED_NOTIFICATIONS, null);
                if (notifications == null)
                    notifications = new HashSet<>();
                if (!notifications.contains(notification)) {
                    notifications.add(notification);
                    editor.putStringSet(PREF_RECEIVED_NOTIFICATIONS, notifications).apply();
                }
            }
        } catch (Exception ex) {
            Log.e(TAG, "Failed to save new type of notification: " + ex.getMessage());
        }
    }

    public void clearPreviousNotification() {
        editor.putStringSet(PREF_RECEIVED_NOTIFICATIONS_LOG, null).apply();
        editor.putStringSet(PREF_RECEIVED_NOTIFICATIONS, null).apply();
    }

    private static boolean isLegacyWizardTitle(String value) {
        if (value == null)
            return false;
        String trimmed = value.trim();
        for (String title : LEGACY_WIZARD_TITLES) {
            if (title.equalsIgnoreCase(trimmed))
                return true;
        }
        return false;
    }

    /** Serializes the trigger server migration across SharedPrefUtil instances. */
    private static final Object TRIGGER_MIGRATION_LOCK = new Object();

    /**
     * One-time migration: trigger entries saved before triggers were scoped to a server get the active server
     * stamped on them (serverId/serverName inside the existing lists). Without an active server nothing is
     * written and the flag stays unset so it runs again later. Unreadable lists are never touched.
     */
    private void migrateTriggerServers() {
        if (prefs.getBoolean(TriggerMigration.FLAG, false))
            return;
        synchronized (TRIGGER_MIGRATION_LOCK) {
            // re-read inside the lock: a save between the first look and the commit must not be overwritten
            if (prefs.getBoolean(TriggerMigration.FLAG, false))
                return;
            boolean pending = false;
            for (TriggerKind kind : TriggerKind.values())
                if (TriggerMigration.needsStamp(prefs.getString(kind.getPrefKey(), null)))
                    pending = true;
            if (!pending)
                return; // nothing to stamp: keep the flag unset
            // read the stored JSON only: ServerUtil's constructor writes the server list
            TriggerMigration.Server server = TriggerMigration.activeServerFromPrefs(
                    prefs.getString("active_server", null), prefs.getString("remote_servers", null));
            if (server == null || !server.getUsable())
                return;
            SharedPreferences.Editor batch = prefs.edit();
            for (TriggerKind kind : TriggerKind.values()) {
                String stamped = TriggerMigration.stamp(prefs.getString(kind.getPrefKey(), null), server);
                if (stamped != null)
                    batch.putString(kind.getPrefKey(), stamped);
            }
            batch.putBoolean(TriggerMigration.FLAG, true).commit();
        }
    }

    /**
     * One-time migration for the removed Welcome Wizard: drops it from the stored navigation
     * items and moves a saved wizard start screen to the dashboard.
     */
    private void migrateWizardRemoval() {
        if (prefs.getBoolean(PREF_WIZARD_REMOVED_MIGRATED, false))
            return;
        removeWizard();
        editor.putBoolean(PREF_WIZARD_REMOVED_MIGRATED, true).apply();
    }

    /**
     * One-time migration for the new Energy screen: a saved navigation selection gets it added (as the user may
     * have hidden items, it would otherwise never show up). Fresh installs have no selection, and an item
     * hidden later stays hidden because the flag is always set.
     */
    private void migrateEnergyNav() {
        if (prefs.getBoolean(PREF_ENERGY_NAV_ADDED_MIGRATED, false))
            return;
        Set<String> updated = NavSelectionMigration.addEntry(
                prefs.getStringSet(PREF_NAVIGATION_ITEMS, null), mContext.getString(R.string.title_energy));
        if (updated != null)
            editor.putStringSet(PREF_NAVIGATION_ITEMS, updated);
        editor.putBoolean(PREF_ENERGY_NAV_ADDED_MIGRATED, true).apply();
    }

    public void removeWizard() {
        // 1 if the start up screen is the wizard, change to dashboard
        if (isLegacyWizardTitle(prefs.getString(PREF_STARTUP_SCREEN, null)))
            editor.putString(PREF_STARTUP_SCREEN, mContext.getString(R.string.title_dashboard)).apply();

        // 2 remove the wizard from navigation
        Set<String> selections = prefs.getStringSet(PREF_NAVIGATION_ITEMS, null);
        if (selections != null) {
            Set<String> cleaned = new HashSet<>();
            for (String s : selections) {
                if (!isLegacyWizardTitle(s))
                    cleaned.add(s);
            }
            if (cleaned.size() != selections.size())
                editor.putStringSet(PREF_NAVIGATION_ITEMS, cleaned).apply();
        }
    }

    private static int indexOfIgnoreCase(String[] values, String value) {
        if (values == null || value == null)
            return -1;
        for (int i = 0; i < values.length; i++) {
            if (value.equalsIgnoreCase(values[i]))
                return i;
        }
        return -1;
    }

    private String getDefaultStartupScreen() {
        return mContext.getString(R.string.title_dashboard);
    }

    /**
     * Index of the saved start screen in R.array.startup_actions (the list shown in settings).
     */
    public int getActualStartupScreenIndex() {
        String[] startupScreenValues = mContext.getResources().getStringArray(R.array.startup_actions);
        int index = indexOfIgnoreCase(startupScreenValues, prefs.getString(PREF_STARTUP_SCREEN, null));
        if (index < 0)
            index = Math.max(0, indexOfIgnoreCase(startupScreenValues, getDefaultStartupScreen()));
        return index;
    }

    /**
     * Fully qualified fragment name of the saved start screen, looked up by title.
     * Unknown, stale or missing values fall back to the dashboard.
     */
    public String getStartupScreenFragment() {
        String saved = prefs.getString(PREF_STARTUP_SCREEN, null);
        String[] titles = mContext.getResources().getStringArray(R.array.drawer_actions);
        String[] fragments = mContext.getResources().getStringArray(R.array.drawer_fragments);

        if (saved != null) {
            int index = indexOfIgnoreCase(titles, saved);
            if (index >= 0 && index < fragments.length)
                return fragments[index];

            // Titles of the dashboard/temperature pager pages open their parent screen
            String parent = null;
            if (indexOfIgnoreCase(mContext.getResources().getStringArray(R.array.dashboard_actions), saved) >= 0)
                parent = getDefaultStartupScreen();
            else if (indexOfIgnoreCase(mContext.getResources().getStringArray(R.array.temperature_actions), saved) >= 0)
                parent = mContext.getString(R.string.title_temperature);
            index = indexOfIgnoreCase(titles, parent);
            if (index >= 0 && index < fragments.length)
                return fragments[index];

            // could not find startup screen
            editor.putString(PREF_STARTUP_SCREEN, getDefaultStartupScreen()).apply();
        }

        int index = indexOfIgnoreCase(titles, getDefaultStartupScreen());
        return (index >= 0 && index < fragments.length) ? fragments[index] : "nl.hnogames.domoticz.fragments.Dashboard";
    }

    public String getStartupScreen() {
        return prefs.getString(PREF_STARTUP_SCREEN, null);
    }

    public String[] getAutoSwitches() {
        if (!prefs.contains(PREF_CUSTOM_AUTO_ITEMS)) return null;
        Set<String> selections = prefs.getStringSet(PREF_CUSTOM_AUTO_ITEMS, null);
        if (selections != null) {
            String[] selectionValues = new String[selections.size()];

            int i = 0;
            for (String s : selections) {
                selectionValues[i] = s;
                i++;
            }
            return selectionValues;
        } else return null;
    }

    public String[] getAutoDashboardDevices() {
        if (!prefs.contains(PREF_AUTO_DASHBOARD_ITEMS)) return null;
        Set<String> selections = prefs.getStringSet(PREF_AUTO_DASHBOARD_ITEMS, null);
        if (selections != null) {
            String[] selectionValues = new String[selections.size()];
            int i = 0;
            for (String s : selections) {
                selectionValues[i] = s;
                i++;
            }
            return selectionValues;
        } else return null;
    }

    public String[] getAutoSwitchesDevices() {
        if (!prefs.contains(PREF_AUTO_SWITCHES_ITEMS)) return null;
        Set<String> selections = prefs.getStringSet(PREF_AUTO_SWITCHES_ITEMS, null);
        if (selections != null) {
            String[] selectionValues = new String[selections.size()];
            int i = 0;
            for (String s : selections) {
                selectionValues[i] = s;
                i++;
            }
            return selectionValues;
        } else return null;
    }

    public String[] getAutoScenesDevices() {
        if (!prefs.contains(PREF_AUTO_SCENES_ITEMS)) return null;
        Set<String> selections = prefs.getStringSet(PREF_AUTO_SCENES_ITEMS, null);
        if (selections != null) {
            String[] selectionValues = new String[selections.size()];
            int i = 0;
            for (String s : selections) {
                selectionValues[i] = s;
                i++;
            }
            return selectionValues;
        } else return null;
    }

    public String[] getAutoTemperatureDevices() {
        if (!prefs.contains(PREF_AUTO_TEMPERATURE_ITEMS)) return null;
        Set<String> selections = prefs.getStringSet(PREF_AUTO_TEMPERATURE_ITEMS, null);
        if (selections != null) {
            String[] selectionValues = new String[selections.size()];
            int i = 0;
            for (String s : selections) {
                selectionValues[i] = s;
                i++;
            }
            return selectionValues;
        } else return null;
    }

    public String[] getAutoWeatherDevices() {
        if (!prefs.contains(PREF_AUTO_WEATHER_ITEMS)) return null;
        Set<String> selections = prefs.getStringSet(PREF_AUTO_WEATHER_ITEMS, null);
        if (selections != null) {
            String[] selectionValues = new String[selections.size()];
            int i = 0;
            for (String s : selections) {
                selectionValues[i] = s;
                i++;
            }
            return selectionValues;
        } else return null;
    }

    public String[] getAutoUtilitiesDevices() {
        if (!prefs.contains(PREF_AUTO_UTILITIES_ITEMS)) return null;
        Set<String> selections = prefs.getStringSet(PREF_AUTO_UTILITIES_ITEMS, null);
        if (selections != null) {
            String[] selectionValues = new String[selections.size()];
            int i = 0;
            for (String s : selections) {
                selectionValues[i] = s;
                i++;
            }
            return selectionValues;
        } else return null;
    }

    public String[] getWearSwitches() {
        if (!prefs.contains(PREF_CUSTOM_WEAR_ITEMS)) return null;
        Set<String> selections = prefs.getStringSet(PREF_CUSTOM_WEAR_ITEMS, null);
        if (selections != null) {
            String[] selectionValues = new String[selections.size()];

            int i = 0;
            for (String s : selections) {
                selectionValues[i] = s;
                i++;
            }
            return selectionValues;
        } else return null;
    }

    /**
     * Stored navigation selection restricted to titles that still exist in drawer_actions.
     * Returns null when nothing is stored.
     */
    private Set<String> getValidNavigationSelections(String[] allNames) {
        Set<String> selections = prefs.getStringSet(PREF_NAVIGATION_ITEMS, null);
        if (selections == null)
            return null;
        Set<String> valid = new HashSet<>();
        List<String> known = Arrays.asList(allNames);
        for (String s : selections) {
            if (known.contains(s))
                valid.add(s);
        }
        if (valid.isEmpty()) {
            // nothing usable left (empty, removed wizard entry, unknown titles), start over with all items
            setNavigationDefaults();
            return new HashSet<>(known);
        }
        return valid;
    }

    public String[] getNavigationFragments() {
        if (!prefs.contains(PREF_NAVIGATION_ITEMS))
            setNavigationDefaults();

        String[] allValues = mContext.getResources().getStringArray(R.array.drawer_fragments);
        String[] allNames = mContext.getResources().getStringArray(R.array.drawer_actions);
        Set<String> selections = getValidNavigationSelections(allNames);

        if (selections == null)
            return allValues;

        List<String> result = new ArrayList<>();
        for (int i = 0; i < allNames.length && i < allValues.length; i++) {
            if (selections.contains(allNames[i]))
                result.add(allValues[i]);
        }
        return result.toArray(new String[0]);
    }

    public String[] getNavigationActions() {
        if (!prefs.contains(PREF_NAVIGATION_ITEMS))
            setNavigationDefaults();

        String[] allNames = mContext.getResources().getStringArray(R.array.drawer_actions);
        Set<String> selections = getValidNavigationSelections(allNames);

        if (selections == null) //default
            return allNames;

        List<String> result = new ArrayList<>();
        for (String name : allNames) {
            if (selections.contains(name))
                result.add(name);
        }
        return result.toArray(new String[0]);
    }

    public void setNavigationDefaults() {
        String[] allNames = mContext.getResources().getStringArray(R.array.drawer_actions);
        Set<String> selections = new HashSet<>(Arrays.asList(allNames));
        editor.putStringSet(PREF_NAVIGATION_ITEMS, selections).apply();
    }

    public int[] getNavigationIcons() {
        if (!prefs.contains(PREF_NAVIGATION_ITEMS)) setNavigationDefaults();
        TypedArray icons = mContext.getResources().obtainTypedArray(R.array.drawer_icons);
        String[] allNames = mContext.getResources().getStringArray(R.array.drawer_actions);
        Set<String> selections = getValidNavigationSelections(allNames);

        try {
            if (selections == null)
                return null;
            List<Integer> result = new ArrayList<>();
            for (int i = 0; i < allNames.length && i < icons.length(); i++) {
                if (selections.contains(allNames[i]))
                    result.add(icons.getResourceId(i, 0));
            }
            int[] ids = new int[result.size()];
            for (int i = 0; i < ids.length; i++)
                ids[i] = result.get(i);
            return ids;
        } finally {
            icons.recycle();
        }
    }

    public boolean isDebugEnabled() {
        return false;
    }

    public boolean isAdvancedSettingsEnabled() {
        return prefs.getBoolean(PREF_ADVANCED_SETTINGS_ENABLED, false);
    }

    public void setAdvancedSettingsEnabled(boolean enabled) {
        editor.putBoolean(PREF_ADVANCED_SETTINGS_ENABLED, enabled).apply();
    }

    public boolean showCustomWear() {
        return prefs.getBoolean(PREF_CUSTOM_WEAR, false);
    }

    public boolean showCustomAndroidAuto() {
        return prefs.getBoolean(PREF_CUSTOM_AUTOLIST, false);
    }

    public boolean showAutoNotifications() {
        return prefs.getBoolean(PREF_CUSTOM_AUTO, false);
    }

    public boolean isNFCEnabled() {
        return prefs.getBoolean(PREF_ENABLE_NFC, false);
    }

    public void setNFCEnabled(boolean enabled) {
        editor.putBoolean(PREF_ENABLE_NFC, enabled).apply();
    }

    public boolean isBluetoothEnabled() {
        return prefs.getBoolean(PREF_ENABLE_Bluetooth, false);
    }

    public void setBluetoothEnabled(boolean enabled) {
        editor.putBoolean(PREF_ENABLE_Bluetooth, enabled).apply();
    }

    public boolean isWifiEnabled() {
        return prefs.getBoolean(PREF_ENABLE_WIFI, false);
    }

    public void setWifiEnabled(boolean enabled) {
        editor.putBoolean(PREF_ENABLE_WIFI, enabled).apply();
    }

    public boolean isBeaconEnabled() {
        return prefs.getBoolean(PREF_ENABLE_BEACON, false);
    }

    public void setBeaconEnabled(boolean enabled) {
        editor.putBoolean(PREF_ENABLE_BEACON, enabled).apply();
    }

    //public boolean isServerUpdateAvailable() {
    //    return prefs.getBoolean(PREF_UPDATE_SERVER_AVAILABLE, false);
    //}

    //public String getPreviousVersionNumber() {
    //    return prefs.getString(PREF_LAST_VERSION, "");
    //}

    //public void setVersionNumber(String version) {
    //    editor.putString(PREF_LAST_VERSION, version);
    //    editor.commit();
    //}

    //public String getLastUpdateShown() {
    //    return prefs.getString(PREF_UPDATE_SERVER_SHOWN, "");
    //}

    //public void setLastUpdateShown(String revisionNb) {
    //   editor.putString(PREF_UPDATE_SERVER_SHOWN, revisionNb);
    //   editor.commit();
    //}

    public boolean isGeofenceEnabled() {
        return prefs.getBoolean(PREF_GEOFENCE_ENABLED, false);
    }

    public void setGeofenceEnabled(boolean enabled) {
        editor.putBoolean(PREF_GEOFENCE_ENABLED, enabled).apply();
        editor.commit();
    }

    public boolean isGeofenceNotificationsEnabled() {
        return prefs.getBoolean(PREF_GEOFENCE_NOTIFICATIONS_ENABLED, false);
    }

    public void setGeofenceNotificationsEnabled(boolean enabled) {
        editor.putBoolean(PREF_GEOFENCE_NOTIFICATIONS_ENABLED, enabled).apply();
        editor.commit();
    }

    public boolean isBluetoothNotificationsEnabled() {
        return prefs.getBoolean(PREF_BLUETOOTH_NOTIFICATIONS_ENABLED, false);
    }

    public void setBluetoothNotificationsEnabled(boolean enabled) {
        editor.putBoolean(PREF_BLUETOOTH_NOTIFICATIONS_ENABLED, enabled).apply();
        editor.commit();
    }

    public boolean isWifiNotificationsEnabled() {
        return prefs.getBoolean(PREF_WIFI_NOTIFICATIONS_ENABLED, false);
    }

    public void setWifiNotificationsEnabled(boolean enabled) {
        editor.putBoolean(PREF_WIFI_NOTIFICATIONS_ENABLED, enabled).apply();
        editor.commit();
    }

    public boolean isBeaconNotificationsEnabled() {
        return prefs.getBoolean(PREF_BEACON_NOTIFICATIONS_ENABLED, false);
    }

    public void setBeaconNotificationsEnabled(boolean enabled) {
        editor.putBoolean(PREF_BEACON_NOTIFICATIONS_ENABLED, enabled).apply();
        editor.commit();
    }

    public boolean isTalkBackEnabled() {
        return prefs.getBoolean(PREF_TALK_BACK, false);
    }

    public boolean isQRCodeEnabled() {
        return prefs.getBoolean(PREF_QRCODE_ENABLED, false);
    }

    public void setQRCodeEnabled(boolean enabled) {
        editor.putBoolean(PREF_QRCODE_ENABLED, enabled).apply();
    }

    public boolean isSpeechEnabled() {
        return prefs.getBoolean(PREF_SPEECH_ENABLED, false);
    }

    public void setSpeechEnabled(boolean speechEnabled) {
        editor.putBoolean(PREF_SPEECH_ENABLED, speechEnabled).apply();
    }

    public boolean isSpeechTemplatesEnabled() {
        return prefs.getBoolean(PREF_SPEECH_TEMPLATES, true);
    }

    public void setSpeechTemplatesEnabled(boolean enabled) {
        editor.putBoolean(PREF_SPEECH_TEMPLATES, enabled).apply();
    }

    /**
     * A trigger saved from a settings screen belongs to the server that is active now: entries without a server stamp
     * get it here (entries that already name a server keep it). Reads the stored server JSON only, like the
     * migration, because ServerUtil's constructor writes.
     */
    private void stampNewTriggers(List<? extends ServerScoped> items) {
        if (items == null)
            return;
        TriggerStamp.stampUnstamped(new ArrayList<ServerScoped>(items), TriggerMigration.activeServerFromPrefs(
                prefs.getString("active_server", null), prefs.getString("remote_servers", null)));
    }

    // Trigger lists live under their original keys; parsing and saving is done by TriggerStore (tolerant,
    // never writes on read). A missing key still reads as null, as callers expect; unreadable data reads as empty.

    public void saveNFCList(List<NFCInfo> list) {
        stampNewTriggers(list);
        triggerStore.save(TriggerKind.NFC, list);
    }

    public ArrayList<NFCInfo> getNFCList() {
        return loadTriggers(TriggerKind.NFC);
    }

    public void saveWifiList(List<WifiInfo> list) {
        stampNewTriggers(list);
        triggerStore.save(TriggerKind.WIFI, list);
    }

    public void saveLastWifi(WifiInfo wifi) {
        editor.putString(PREF_LAST_WIFI, gson.toJson(wifi));
        editor.commit();
    }

    public WifiInfo getLastWifi() {
        return TriggerJson.INSTANCE.parseObject(gson, prefs.getString(PREF_LAST_WIFI, null), WifiInfo.class);
    }

    public ArrayList<WifiInfo> getWifiList() {
        return loadTriggers(TriggerKind.WIFI);
    }

    public void saveBluetoothList(List<BluetoothInfo> list) {
        stampNewTriggers(list);
        triggerStore.save(TriggerKind.BLUETOOTH, list);
    }

    public ArrayList<BluetoothInfo> getBluetoothList() {
        return loadTriggers(TriggerKind.BLUETOOTH);
    }

    public void saveBeaconList(List<BeaconInfo> list) {
        stampNewTriggers(list);
        triggerStore.save(TriggerKind.BEACON, list);
    }

    public ArrayList<BeaconInfo> getBeaconList() {
        return loadTriggers(TriggerKind.BEACON);
    }

    public void saveQRCodeList(List<QRCodeInfo> list) {
        stampNewTriggers(list);
        triggerStore.save(TriggerKind.QR, list);
    }

    public ArrayList<QRCodeInfo> getQRCodeList() {
        return loadTriggers(TriggerKind.QR);
    }

    public void saveSpeechList(List<SpeechInfo> list) {
        stampNewTriggers(list);
        triggerStore.save(TriggerKind.SPEECH, list);
    }

    public ArrayList<SpeechInfo> getSpeechList() {
        return loadTriggers(TriggerKind.SPEECH);
    }

    /**
     * Saves a list of any kind like the save*List methods (entries without a server get the active one).
     * {@code carried}: raw entries removed meanwhile whose unknown fields must survive (undo of a delete).
     */
    public <T extends ServerScoped> void saveTriggerList(TriggerKind kind, List<T> list, List<JsonObject> carried) {
        ArrayList<LocationInfo> oldLocations = kind == TriggerKind.GEOFENCE ? getLocations() : null;
        stampNewTriggers(list);
        triggerStore.save(kind, list, carried);
        if (kind == TriggerKind.GEOFENCE)
            forgetGeofenceStates(oldLocations, getLocations());
    }

    /** The stored entries of {@code kind} as raw JSON objects, in stored order. */
    public List<JsonObject> getTriggerRawEntries(TriggerKind kind) {
        return triggerStore.rawEntries(kind);
    }

    public void saveLocations(List<LocationInfo> locations) {
        ArrayList<LocationInfo> old = getLocations();
        stampNewTriggers(locations);
        triggerStore.save(TriggerKind.GEOFENCE, locations);
        forgetGeofenceStates(old, getLocations());
    }

    /** A place that was deleted, moved, resized or switched has no known inside/outside state any more. */
    private void forgetGeofenceStates(List<LocationInfo> before, List<LocationInfo> after) {
        GeofenceStateForget.forget(new GeofenceStateStore.Prefs(mContext), before, after);
    }

    /**
     * All stored geofence locations, including ones that can not be turned into a Geofence (those are
     * only skipped when registering, see {@link #getEnabledGeofences()}). Null when nothing was ever saved.
     */
    public ArrayList<LocationInfo> getLocations() {
        return loadTriggers(TriggerKind.GEOFENCE);
    }

    private <T> ArrayList<T> loadTriggers(TriggerKind kind) {
        if (!triggerStore.contains(kind))
            return null;
        return new ArrayList<T>(triggerStore.<T>load(kind));
    }

    public void addLocation(LocationInfo location) {
        List<LocationInfo> locations = getLocations();
        if (locations == null)
            locations = new ArrayList<>();
        locations.add(location);
        saveLocations(locations);
    }

    public void updateLocation(LocationInfo location) {
        List<LocationInfo> locations = getLocations();
        if (locations == null)
            locations = new ArrayList<>();
        int i = 0;
        for (LocationInfo l : locations) {
            if (l.getID() == location.getID()) {
                locations.set(i, location);
            }
            i++;
        }
        saveLocations(locations);
    }

    public void removeLocation(LocationInfo location) {
        ArrayList<LocationInfo> locations = getLocations();
        ArrayList<LocationInfo> removeLocations = new ArrayList<>();
        if (locations != null) {
            for (LocationInfo l : locations) {
                if (l.getID() == location.getID())
                    removeLocations.add(l);
            }
            for (LocationInfo l : removeLocations) {
                locations.remove(l);
            }
            saveLocations(locations);
        }
    }

    public boolean saveSharedPreferencesToFile(Uri file) {
        try {
            boolean isServerUpdateAvailableValue = false;
            ServerUpdateInfo mServerUpdateInfo = StaticHelper.getServerUtil(mContext).getActiveServer().getServerUpdateInfo(mContext);

            Map<String, ?> oAllPrefs = this.prefs.getAll();
            HashMap<String, Object> oSavePrefs = new HashMap<String, Object>();
            for (Map.Entry<String, ?> entry : oAllPrefs.entrySet()) {
                if (entry.getValue() != null) {
                    //Log.d("map values", entry.getKey() + ": " + entry.getValue().toString());
                    if (entry.getKey().startsWith("WIDGET") || entry.getKey().startsWith("SMALLWIDGET") || entry.getKey().startsWith("SMALLTEMPWIDGET") || entry.getKey().startsWith("WIDGETSECURITY"))
                        Log.i("PREFS", "Skipped: " + entry.getKey());
                    else if (SettingsExport.isMessageHistory(entry.getKey()))
                        Log.i("PREFS", "Skipped: " + entry.getKey());
                    else if (TriggerStore.isBackupKey(entry.getKey()))
                        Log.i("PREFS", "Skipped: " + entry.getKey());
                    else if (RoutineRepairs.isPrivateKey(entry.getKey()))
                        Log.i("PREFS", "Skipped: " + entry.getKey());
                    else {
                        Log.i("PREFS", "Exported: " + entry.getKey());
                        oSavePrefs.put(entry.getKey(), entry.getValue());
                    }
                }
            }

            boolean written = SettingsExport.write(oSavePrefs,
                    () -> mContext.getContentResolver().openOutputStream(file),
                    () -> exportSize(file),
                    () -> removeExport(file));
            if (!written)
                return false;

            // Write original settings to preferences
            if (isServerUpdateAvailableValue)
                mServerUpdateInfo.setUpdateAvailable(true);
            return true;
        } catch (Exception ex) {
            // nothing was written yet: a file the user chose to overwrite stays
            SettingsExport.removeIfEmpty(() -> exportSize(file), () -> removeExport(file));
            return false;
        }
    }

    /**
     * The size of an export file, or null when its provider does not tell.
     */
    private Long exportSize(Uri file) {
        try (Cursor cursor = mContext.getContentResolver().query(file,
                new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0))
                return cursor.getLong(0);
        } catch (Exception ex) {
            Log.w(TAG, "Could not read the size of the export");
        }
        return null;
    }

    /**
     * Takes away a file which holds only a part of an export; when that is refused it is emptied.
     */
    private void removeExport(Uri file) {
        try {
            if (DocumentsContract.deleteDocument(mContext.getContentResolver(), file))
                return;
        } catch (Exception ex) {
            Log.w(TAG, "Could not remove the unfinished export");
        }
        try (OutputStream empty = mContext.getContentResolver().openOutputStream(file, "wt")) {
            Log.i(TAG, "Emptied the unfinished export");
        } catch (Exception ex) {
            Log.w(TAG, "Could not empty the unfinished export");
        }
    }

    /**
     * What the user has to be told after an import that removed codes of routines or switched some off; null when
     * there is nothing.
     */
    public String getImportNotice() {
        StringBuilder notice = new StringBuilder();
        for (LostCodes why : lostCodes) {
            int text;
            switch (why) {
                case SERVERS_UNREADABLE:
                    text = R.string.routine_import_codes_servers;
                    break;
                case NOT_FITTING:
                    text = R.string.routine_import_codes_other;
                    break;
                case NEWER_CODES:
                    text = R.string.routine_import_codes_newer;
                    break;
                case GUARDED_MOVED:
                    text = R.string.routine_import_guarded_moved;
                    break;
                case ROUTINES_NOT_CHANGED:
                    text = R.string.routine_import_not_changed;
                    break;
                default:
                    text = R.string.routine_import_codes_address;
                    break;
            }
            if (notice.length() > 0)
                notice.append("\n\n");
            notice.append(mContext.getString(text));
        }
        return notice.length() == 0 ? null : notice.toString();
    }

    @SuppressWarnings({"UnnecessaryUnboxing", "unchecked"})
    public boolean loadSharedPreferencesFromFile(Uri src) {
        boolean res = false;
        lostCodes.clear();
        //noinspection TryWithIdenticalCatches
        try (InputStream inputStream = mContext.getContentResolver().openInputStream(src)) {
            // the whole file is read and checked before the first key is written
            Map<String, ?> entries = SettingsImport.read(inputStream);
            // an editor of its own, so a failed import leaves nothing pending
            SharedPreferences.Editor editor = prefs.edit();
            for (Map.Entry<String, ?> entry : entries.entrySet()) {
                Object v = entry.getValue();
                String key = entry.getKey();
                if (v != null && !UsefulBits.isEmpty(key)) {
                    if (entry.getKey().startsWith("WIDGET") || entry.getKey().startsWith("SMALLWIDGET") || entry.getKey().startsWith("SMALLTEMPWIDGET") || entry.getKey().startsWith("WIDGETSECURITY"))
                        Log.i("PREFS", "Skipped: " + entry.getKey());
                    else if (SettingsExport.isMessageHistory(entry.getKey()))
                        Log.i("PREFS", "Skipped: " + entry.getKey());
                    else if (TriggerStore.isBackupKey(entry.getKey()))
                        Log.i("PREFS", "Skipped: " + entry.getKey());
                    else if (RoutineRepairs.isPrivateKey(entry.getKey()))
                        Log.i("PREFS", "Skipped: " + entry.getKey());
                    else if (RoutineStore.isWrongTypeTriggerList(key, v))
                        Log.i("PREFS", "Skipped: " + entry.getKey());
                    else if (!RoutineStore.isRoutineKey(key)) {
                        try {
                            if (v instanceof Boolean)
                                editor.putBoolean(key, ((Boolean) v).booleanValue());
                            else if (v instanceof Float)
                                editor.putFloat(key, ((Float) v).floatValue());
                            else if (v instanceof Integer)
                                editor.putInt(key, ((Integer) v).intValue());
                            else if (v instanceof Long)
                                editor.putLong(key, ((Long) v).longValue());
                            else if (v instanceof String)
                                editor.putString(key, ((String) v));
                            else if (v instanceof Set)
                                editor.putStringSet(key, ((Set<String>) v));
                            else
                                Log.v(TAG, "Could not load pref: " + key + " | " + v.getClass());
                        } catch (Exception ex) {
                        }
                    }
                }
            }
            // routines, their claims and their codes only go in together
            EnumSet<LostCodes> lost = EnumSet.noneOf(LostCodes.class);
            for (Map.Entry<String, String> entry : RoutineStore.importValues(entries,
                    prefs.getString(RoutineStore.KEY, null), prefs.getString(RoutineStore.CLAIMS_KEY, null),
                    prefs.getString(RoutineStore.CODES_KEY, null), prefs.getString("remote_servers", null),
                    prefs.getString("active_server", null), RoutineStarters.OWN_STARTERS,
                    prefs.getString("routine_wifi_last_codes", null),
                    prefs.getString("routine_wifi_last", null), lost::add).entrySet())
                editor.putString(entry.getKey(), entry.getValue());
            res = RoutineSideEffects.of(mContext).around(editor::commit);
            if (res)
                lostCodes.addAll(lost);
        } catch (FileNotFoundException e) {
            e.printStackTrace();
        } catch (IOException e) {
            e.printStackTrace();
        } catch (ClassNotFoundException e) {
            e.printStackTrace();
        } catch (Exception ex) {
        } catch (OutOfMemoryError | StackOverflowError e) {
            // a refused file: nothing was committed
            Log.w(TAG, "The settings file is too much to read");
        }
        if (res) {
            try {
                // the cached servers are from before the import
                StaticHelper.getServerUtil(mContext, true);
            } catch (Exception ex) {
                Log.w(TAG, "Could not reload the servers after the import");
            }
        }
        return res;
    }

    /**
     * Get the user prefered display language
     *
     * @return Language string
     */
    public String getDisplayLanguage() {
        return prefs.getString(PREF_DISPLAY_LANGUAGE, "");
    }

    /**
     * Get's the date (in milliseconds) when the language files where saved
     *
     * @return time in milliseconds
     */
    public long getSavedLanguageDate() {
        return prefs.getLong(PREF_SAVED_LANGUAGE_DATE, 0);
    }

    /**
     * Set's the date (in milliseconds) when the language files are saved
     *
     * @param timeInMillis time in milliseconds
     */
    public void setSavedLanguageDate(long timeInMillis) {
        editor.putLong(PREF_SAVED_LANGUAGE_DATE, timeInMillis).apply();
    }

    /**
     * Save language to shared preferences
     *
     * @param language The translated strings to save to shared preferences
     */
    public void saveLanguage(Language language) {
        if (language != null) {
            try {
                String jsonLocations = gson.toJson(language);
                editor.putString(PREF_SAVED_LANGUAGE, jsonLocations).apply();
            } catch (Exception ex) {
                ex.printStackTrace();
            }

        }
    }

    /**
     * Get the saved language from shared preferences
     *
     * @return Language with tranlated strings
     */
    public Language getSavedLanguage() {
        Language returnValue;

        if (prefs.contains(PREF_SAVED_LANGUAGE)) {
            String languageStr = prefs.getString(PREF_SAVED_LANGUAGE, null);
            if (languageStr != null) {
                try {
                    returnValue = gson.fromJson(languageStr, Language.class);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    return null;
                }
            } else return null;
        } else
            return null;

        return returnValue;
    }

    /**
     * Get's the translated strings from the server and saves them to shared preferences
     *
     * @param langToDownload Language to get from the server
     * @param server         ServerUtil
     */
    public boolean getLanguageStringsFromServer(final String langToDownload, ServerUtil server) {

        final boolean[] result = new boolean[1];
        if (!UsefulBits.isEmpty(langToDownload)) {
            StaticHelper.getDomoticz(mContext).getLanguageStringsFromServer(langToDownload, new LanguageReceiver() {
                @Override
                public void onReceiveLanguage(Language language) {
                    Log.d(TAG, "Language " + langToDownload + " downloaded from server");
                    Calendar now = Calendar.getInstance();
                    saveLanguage(language);
                    // Write to shared preferences so we can use it to check later
                    setDownloadedLanguage(langToDownload);
                    setSavedLanguageDate(now.getTimeInMillis());
                    result[0] = true;
                }

                @Override
                public void onError(Exception error) {
                    Log.e(TAG, "Unable to get the language from the server: " + langToDownload);
                    error.printStackTrace();
                    result[0] = false;
                }
            });
        } else {
            Log.d(TAG, "Aborting: Language to download not specified");
            result[0] = false;
        }
        return result[0];
    }

    public String getDownloadedLanguage() {
        return prefs.getString(PREF_SAVED_LANGUAGE_STRING, "");
    }

    public void setDownloadedLanguage(String language) {
        editor.putString(PREF_SAVED_LANGUAGE_STRING, language).apply();
    }

    public boolean getTaskIsScheduled() {
        return prefs.getBoolean(PREF_TASK_SCHEDULED, false);
    }

    public void setTaskIsScheduled(boolean isScheduled) {
        editor.putBoolean(PREF_TASK_SCHEDULED, isScheduled).apply();
    }

    public boolean isGeofencingStarted() {
        return prefs.getBoolean(PREF_GEOFENCE_STARTED, false);
    }

    public void setGeofencingStarted(boolean started) {
        editor.putBoolean(PREF_GEOFENCE_STARTED, started).apply();
    }

    public List<Geofence> getEnabledGeofences() {
        return FiringPath.pick(RoutineStarters.OWN_STARTERS,
                () -> RoutineStarts.geofences(mContext),
                () -> TodaysStarts.index(mContext, this).placeRegistrations(location -> location.toGeofence()));
    }

    // Firebase Configuration Methods

    /**
     * Save Firebase configuration
     */
    public void saveFirebaseConfig(String projectId, String appId, String apiKey, String senderId) {
        editor.putString(PREF_FCM_PROJECT_ID, projectId)
                .putString(PREF_FCM_APP_ID, appId)
                .putString(PREF_FCM_API_KEY, apiKey)
                .putString(PREF_FCM_SENDER_ID, senderId)
                .apply();
        editor.commit();
    }

    /**
     * Clear Firebase configuration
     */
    public void clearFirebaseConfig() {
        editor.remove(PREF_FCM_PROJECT_ID)
                .remove(PREF_FCM_APP_ID)
                .remove(PREF_FCM_API_KEY)
                .remove(PREF_FCM_SENDER_ID)
                .apply();
        editor.commit();
    }

    /**
     * Check if Firebase is configured
     */
    public boolean hasFirebaseConfig() {
        return !UsefulBits.isEmpty(getFcmProjectId()) &&
               !UsefulBits.isEmpty(getFcmAppId()) &&
               !UsefulBits.isEmpty(getFcmApiKey()) &&
               !UsefulBits.isEmpty(getFcmSenderId());
    }

    /**
     * Get Firebase Project ID
     */
    public String getFcmProjectId() {
        return prefs.getString(PREF_FCM_PROJECT_ID, "");
    }

    /**
     * Get Firebase App ID
     */
    public String getFcmAppId() {
        return prefs.getString(PREF_FCM_APP_ID, "");
    }

    /**
     * Get Firebase API Key
     */
    public String getFcmApiKey() {
        return prefs.getString(PREF_FCM_API_KEY, "");
    }

    /**
     * Get Firebase Sender ID (Project Number)
     */
    public String getFcmSenderId() {
        return prefs.getString(PREF_FCM_SENDER_ID, "");
    }
}
