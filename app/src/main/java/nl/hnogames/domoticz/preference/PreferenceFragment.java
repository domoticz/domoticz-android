
package nl.hnogames.domoticz.preference;

import nl.hnogames.domoticz.ui.message.MessageKind;
import nl.hnogames.domoticz.ui.message.AppMessage;
import nl.hnogames.domoticz.ui.message.AppMessages;
import com.revenuecat.purchases.Purchases;
import nl.hnogames.domoticz.ui.routines.RoutinesEntry;
import nl.hnogames.domoticz.billing.EntitlementRepository;
import nl.hnogames.domoticz.billing.EntitlementRules;
import static android.content.Context.KEYGUARD_SERVICE;

import android.Manifest;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.TypedArray;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.util.Log;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.widget.Toast;

import androidx.appcompat.widget.SearchView;
import androidx.biometric.BiometricManager;
import androidx.core.view.MenuItemCompat;
import androidx.fragment.app.Fragment;
import androidx.legacy.app.ActivityCompat;
import androidx.preference.ListPreference;
import androidx.preference.MultiSelectListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreference;

import com.google.android.material.snackbar.Snackbar;

import java.util.HashSet;

import nl.hnogames.domoticz.BuildConfig;
import nl.hnogames.domoticz.EventsActivity;
import nl.hnogames.domoticz.LogsActivity;
import nl.hnogames.domoticz.NotificationSettingsActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.ui.servers.ServersActivity;
import nl.hnogames.domoticz.ui.servers.ServerEditorActivity;
import nl.hnogames.domoticz.ui.servers.ServerListModel;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Utils.ServerUtil;
import nl.hnogames.domoticz.SettingsActivity;
import nl.hnogames.domoticz.UserVariablesActivity;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.SubscriptionsListener;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticz.widgets.WidgetUpdateHelper;
import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Containers.LoginInfo;
import nl.hnogames.domoticzapi.Interfaces.ConfigReceiver;
import nl.hnogames.domoticzapi.Interfaces.LoginReceiver;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;
import nl.hnogames.domoticz.routines.engine.RoutineUpgrade;
import nl.hnogames.domoticz.ui.routines.RoutinesActivity;

public class PreferenceFragment extends PreferenceFragmentCompat implements SubscriptionsListener {
    @SuppressWarnings({"unused", "FieldCanBeLocal"})
    private final String TAG = PreferenceFragment.class.getSimpleName();

    @SuppressWarnings({"unused", "FieldCanBeLocal"})
    private final String TAG_IMPORT = "Import Settings";
    @SuppressWarnings("FieldCanBeLocal")
    private final String TAG_EXPORT = "Export Settings";
    private SharedPrefUtil mSharedPrefs;
    private Context mContext;
    private ConfigInfo mConfigInfo;
    private String filter;
    private SearchView searchViewAction;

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
        // Material 3 dialogs for the choice and number settings; every other preference keeps the stock dialog
        // no sign yet (null) while the server configuration is still loading: the router then holds the temperature dialogs back
        String tempSign = mConfigInfo != null ? mConfigInfo.getTempSign() : null;
        if (mSharedPrefs != null && PreferenceDialogRouter.show(this, preference, mSharedPrefs, tempSign))
            return;
        super.onDisplayPreferenceDialog(preference);
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        // Load the preferences from an XML resource
        setHasOptionsMenu(true);
        addPreferencesFromResource(R.xml.preferences);

        mContext = getActivity();
        mSharedPrefs = new SharedPrefUtil(mContext);
        mConfigInfo = StaticHelper.getServerUtil(getActivity()).getActiveServer().getConfigInfo(mContext);

        setIconColor();
        setPreferences();
        setStartUpScreenDefaultValue();
        handleImportExportButtons();
        handleInfoAndAbout();
        handleAdvanceButtons();
        GetVersion();
    }

    private void setIconColor() {
        int colorAttr = R.attr.preferenceIconColor;
        TypedArray ta = mContext.getTheme().obtainStyledAttributes(new int[]{colorAttr});
        int color = ta.getColor(0, 0);
        ta.recycle();
        tintIcons(getPreferenceScreen(), color);
    }

    private void setupDefaultValues() {
        nl.hnogames.domoticz.preference.EditTextIntegerPreference oTemperatureMin = findPreference("tempMinValue");
        nl.hnogames.domoticz.preference.EditTextIntegerPreference oTemperatureMax = findPreference("tempMaxValue");
        oTemperatureMin.setText(mSharedPrefs.getTemperatureSetMin(mConfigInfo.getTempSign()) + "");
        oTemperatureMax.setText(mSharedPrefs.getTemperatureSetMax(mConfigInfo.getTempSign()) + "");
        oTemperatureMax.setOnPreferenceChangeListener((preference, o) -> {
            int newMaxValue = Integer.valueOf(o + "");
            int existingMinValue = mSharedPrefs.getTemperatureSetMin(mConfigInfo.getTempSign());

            if (newMaxValue > existingMinValue)
                return true;
            else
                AppMessages.show(mContext, R.string.default_values_max_error, MessageKind.ERROR);
            return false;
        });

        oTemperatureMin.setOnPreferenceChangeListener((preference, o) -> {
            int newMinValue = Integer.valueOf(o + "");
            int existingMaxValue = mSharedPrefs.getTemperatureSetMax(mConfigInfo.getTempSign());
            if (newMinValue < existingMaxValue)
                return true;
            else
                AppMessages.show(mContext, R.string.default_values_min_error, MessageKind.ERROR);
            return false;
        });
    }

    private void applyFilter() {
        SettingsSearchKt.applySearch(getPreferenceScreen(), filter);
    }

    private void setPreferences() {
        // Screen
        PreferenceScreen preferenceScreen = findPreference("settingsscreen");

        // Categories
        PreferenceCategory old_version_category = findPreference("old_version_category");
        PreferenceCategory premiumCategory = findPreference("premium_category");
        PreferenceCategory dashboard_category = findPreference("dashboard_category");
        PreferenceCategory generic_category = findPreference("generic_category");
        PreferenceCategory defaultValues = findPreference("defaultValues");
        PreferenceCategory sorting_category = findPreference("sorting_category");
        PreferenceCategory notifications_category = findPreference("notifications_category");
        PreferenceCategory server_category = findPreference("server_category");
        PreferenceCategory triggers_category = findPreference("triggers_category");
        PreferenceCategory security_category = findPreference("security_category");
        PreferenceCategory language_category = findPreference("language_category");
        PreferenceCategory theme_category = findPreference("theme_category");
        PreferenceCategory wear_category = findPreference("wear_category");
        PreferenceCategory advanced_category = findPreference("advanced_category");
        PreferenceCategory about_category = findPreference("about_category");

        // Generic settings
        ListPreference startup_screen = findPreference("startup_nav");
        MultiSelectListPreference drawerItems = findPreference("show_nav_items");
        SwitchPreference CameraPreference = findPreference("dashboardShowCamera");
        SwitchPreference AlwaysOnPreference = findPreference("alwayson");
        SwitchPreference RefreshScreenPreference = findPreference("autorefresh");

        // Sorting settings
        SwitchPreference customSortProperty = findPreference("sortCustom");

        // Notification settings
        Preference openNotificationSettings = findPreference("openNotificationSettings");

        // Server settings
        final SwitchPreference MultiServerPreference = findPreference("enableMultiServers");
        Preference ServerSettings = findPreference("server_settings");
        Preference fetchServerConfig = findPreference("server_force_fetch_config");

        // Routines
        Preference RoutinesPreference = findPreference("triggers_settings");

        // Phone sensors: no premium gate, three of them are free
        Preference SensorsPreference = findPreference("sensors_settings");

        // Security settings
        Preference FingerPrintSettingsPreference = findPreference("SecuritySettings");
        SwitchPreference FingerPrintPreference = findPreference("enableSecurity");


        // Language settings
        ListPreference displayLanguage = findPreference("displayLanguage");
        SwitchPreference EnableTalkBackPreference = findPreference("talkBack");

        // Theme settings
        Preference ThemePreference = findPreference("darkTheme");

        // Android Wear settings
        SwitchPreference WearPreference = findPreference("enableWearItems");

        // Advanced settings
        Preference PermissionsSettings = findPreference("permissionssettings");
        Preference resetApplication = findPreference("reset_settings");

        // Premium settings
        Preference premiumPreference = findPreference("premium_settings");
        Preference restorePreference = findPreference("premium_restore");
        Preference oldVersionPreference = findPreference("old_version");

        // About settings
        Preference ReportErrorSettings = findPreference("report");
        Preference TermsPreferences = findPreference("info_terms");
        Preference PrivacyPreferences = findPreference("info_privacy");

        applyFilter();

        int defaultValue = mSharedPrefs.getActualStartupScreenIndex();
        startup_screen.setValueIndex(defaultValue);

        if (mConfigInfo == null) {
            StaticHelper.getDomoticz(mContext).checkLogin(new LoginReceiver() {
                @Override
                public void OnReceive(LoginInfo mLoginInfo) {
                    UsefulBits.getServerConfigForActiveServer(mContext, mLoginInfo, new ConfigReceiver() {
                        @Override
                        public void onReceiveConfig(ConfigInfo settings) {
                            mConfigInfo = settings;
                            setupDefaultValues();
                        }

                        @Override
                        public void onError(Exception error) {
                        }
                    }, StaticHelper.getServerUtil(mContext).getActiveServer().getConfigInfo(mContext));
                }

                @Override
                public void onError(Exception error) {
                }
            });

        } else {
            setupDefaultValues();
        }

        if (PermissionsSettings != null)
            PermissionsSettings.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(mContext, nl.hnogames.domoticz.permissions.PermissionsSettingsActivity.class));
                return true;
            });

        if (SensorsPreference != null)
            SensorsPreference.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(mContext, nl.hnogames.domoticz.ui.sensors.SensorsActivity.class));
                return true;
            });

        if (drawerItems != null)
            drawerItems.setOnPreferenceChangeListener((preference, newValue) -> {
                try {
                    final HashSet selectedDrawerItems = (HashSet) newValue;
                    if (selectedDrawerItems.size() < 1) {
                        showSnackbar(mContext.getString(R.string.error_atLeastOneItemInDrawer), MessageKind.ERROR);
                        return false;
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                    return false;
                }
                return true;
            });


        if (openNotificationSettings != null)
            openNotificationSettings.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(mContext, NotificationSettingsActivity.class));
                return true;
            });

        if (customSortProperty != null)
            customSortProperty.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!EntitlementRules.mayChange(EntitlementRepository.isPremium(), (Boolean) newValue)) {
                    showPremiumSnackbar(getString(R.string.sort_custom_on));
                    return false;
                } else {
                    return true;
                }
            });


        if (ThemePreference != null)
            ThemePreference.setOnPreferenceClickListener(preference -> {
                if (!EntitlementRepository.isPremium()) {
                    showPremiumSnackbar(getString(R.string.category_theme));
                    return false;
                } else {
                    ((SettingsActivity) getActivity()).openThemePicker();
                    return true;
                }
            });

        if (CameraPreference != null)
            CameraPreference.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!EntitlementRules.mayChange(EntitlementRepository.isPremium(), (Boolean) newValue)) {
                    showPremiumSnackbar(getString(R.string.dashboard_camera));
                    return false;
                }
                return true;
            });

        if (MultiServerPreference != null)
            MultiServerPreference.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!EntitlementRules.mayChange(EntitlementRepository.isPremium(), (Boolean) newValue)) {
                    showPremiumSnackbar(getString(R.string.multi_server));
                    return false;
                }
                return true;
            });

        if (ServerSettings != null)
            ServerSettings.setOnPreferenceClickListener(preference -> {
                // not the switch: its stored value stays on while premium has ended
                if (!mSharedPrefs.isMultiServerEnabled()) {
                    ServerUtil servers = StaticHelper.getServerUtil(mContext);
                    // without a stored server the editor adds one
                    startActivity(ServerEditorActivity.Companion.intent(mContext,
                            ServerListModel.editTarget(servers.getServerList(), servers.getActiveServer())));
                } else {
                    Intent intent = new Intent(mContext, ServersActivity.class);
                    startActivity(intent);
                }
                return true;
            });


        if (FingerPrintSettingsPreference != null)
            FingerPrintSettingsPreference.setOnPreferenceClickListener(preference -> {
                mContext.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
                return true;
            });

        if (fetchServerConfig != null)
            fetchServerConfig.setOnPreferenceClickListener(preference -> {
                StaticHelper.getDomoticz(mContext).checkLogin(new LoginReceiver() {
                    @Override
                    public void OnReceive(LoginInfo mLoginInfo) {
                        UsefulBits.getServerConfigForActiveServer(mContext, mLoginInfo, new ConfigReceiver() {
                            @Override
                            public void onReceiveConfig(ConfigInfo settings) {
                                showSnackbar(mContext.getString(R.string.fetched_server_config_success), MessageKind.SUCCESS);
                            }

                            @Override
                            public void onError(Exception error) {
                                showSnackbar(mContext.getString(R.string.fetched_server_config_failed), MessageKind.ERROR);
                            }
                        }, null);
                    }

                    @Override
                    public void onError(Exception error) {
                    }
                });
                return true;
            });

        if (displayLanguage != null)
            displayLanguage.setOnPreferenceChangeListener((preference, newValue) -> {
                showRestartMessage();
                return true;
            });

        if (RoutinesPreference != null)
            RoutinesPreference.setOnPreferenceClickListener(preference -> {
                // triggers that are not moved yet are said without premium too, on a screen with nothing else
                if (!EntitlementRepository.isPremium() && !RoutineUpgrade.isStuck()
                        && !RoutinesEntry.pausedHub(mContext)) {
                    showPremiumSnackbar(getString(R.string.routines_title));
                    return false;
                }
                startActivity(RoutinesActivity.intent(mContext));
                return true;
            });

        if (EnableTalkBackPreference != null)
            EnableTalkBackPreference.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!EntitlementRules.mayChange(EntitlementRepository.isPremium(), (Boolean) newValue)) {
                    showPremiumSnackbar(getString(R.string.category_talk_back));
                    return false;
                }
                return true;
            });

        if (WearPreference != null)
            WearPreference.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!EntitlementRules.mayChange(EntitlementRepository.isPremium(), (Boolean) newValue)) {
                    showPremiumSnackbar(getString(R.string.category_wear));
                    return false;
                }
                return true;
            });

        if (AlwaysOnPreference != null)
            AlwaysOnPreference.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!EntitlementRules.mayChange(EntitlementRepository.isPremium(), (Boolean) newValue)) {
                    showPremiumSnackbar(getString(R.string.always_on_title));
                    return false;
                }
                return true;
            });

        if (RefreshScreenPreference != null)
            RefreshScreenPreference.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!EntitlementRules.mayChange(EntitlementRepository.isPremium(), (Boolean) newValue)) {
                    showPremiumSnackbar(getString(R.string.always_auto_refresh));
                    return false;
                }
                return true;
            });

        if (EntitlementRepository.isPremium()) {
            if (preferenceScreen != null && premiumCategory != null) {
                preferenceScreen.removePreference(premiumCategory);
            }
        } else {
            if (premiumPreference != null)
                premiumPreference.setOnPreferenceClickListener(preference -> {
                    UsefulBits.openPremiumAppStore(mContext, this);
                    return true;
                });
            if (restorePreference != null)
                restorePreference.setOnPreferenceClickListener(preference -> {
                    // without a store only that is told, and this one would take its place
                    if (Purchases.isConfigured())
                        showSnackbar(mContext.getString(R.string.premium_restoring), MessageKind.INFO);
                    UsefulBits.RestoreSubscriptions(mContext, this);
                    return true;
                });
        }

        if (BuildConfig.NEW_VERSION) {
            if (preferenceScreen != null && old_version_category != null) {
                preferenceScreen.removePreference(old_version_category);
            }
        } else {
            if (oldVersionPreference != null)
                oldVersionPreference.setOnPreferenceClickListener(preference -> {
                    UsefulBits.ShowOldVersionDialog(mContext);
                    return true;
                });
        }

        if (TermsPreferences != null)
            TermsPreferences.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://hnogames.nl/domoticz_terms.html")));
                return true;
            });

        if (PrivacyPreferences != null)
            PrivacyPreferences.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://hnogames.nl/domoticz_policy.html")));
                return true;
            });

        if (ReportErrorSettings != null)
            ReportErrorSettings.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.domoticz.com/forum/")));
                return true;
            });

        if (resetApplication != null)
            resetApplication.setOnPreferenceClickListener(preference -> {
                DialogFactory.confirm(mContext, R.string.category_Reset, R.string.are_you_sure_clear_settings,
                        R.string.ok, R.string.cancel,
                        () -> ((ActivityManager) mContext.getSystemService(Context.ACTIVITY_SERVICE))
                                .clearApplicationUserData());
                return true;
            });

        if (FingerPrintPreference != null)
            FingerPrintPreference.setOnPreferenceChangeListener((preference, newValue) -> {
                if (mSharedPrefs.isStartupSecurityEnabled())
                    return true;
                if (!EntitlementRepository.isPremium()) {
                    showPremiumSnackbar(getString(R.string.category_startup_security));
                    return false;
                } else {
                    if (!checkBiometricSupport()) {
                        UsefulBits.showSimpleToast(mContext, getString(R.string.fingerprint_not_supported), Toast.LENGTH_LONG);
                        return false;
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        {
                            BiometricManager biometricManager = BiometricManager.from(mContext);
                            if (biometricManager.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS) {
                                DialogFactory.confirm(mContext, R.string.category_startup_security, R.string.fingerprint_sure,
                                        R.string.ok, R.string.cancel, () -> {
                                            mSharedPrefs.setStartupSecurityEnabled(true);
                                            // graph widgets open the graph directly only without a lock: redraw them now
                                            WidgetUpdateHelper.redrawNow(mContext);
                                            if (getActivity() != null)
                                                ((SettingsActivity) getActivity()).reloadSettings();
                                        });
                                return false;
                            } else {

                                UsefulBits.showSimpleToast(mContext, getString(R.string.fingerprint_not_setup_in_android), Toast.LENGTH_LONG);
                            }
                        }
                    }
                }
                return false;
            });
    }

    private void GetVersion() {
        androidx.preference.Preference appVersion = findPreference("version");
        PackageInfo pInfo = null;
        try {
            pInfo = mContext
                    .getPackageManager()
                    .getPackageInfo(mContext
                            .getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
        }
        String appVersionStr = mContext.getString(R.string.unknown);
        if (pInfo != null) appVersionStr = pInfo.versionName;
        if (appVersion != null && !UsefulBits.isEmpty(appVersionStr))
            appVersion.setSummary(appVersionStr);
    }

    private Boolean checkBiometricSupport() {
        KeyguardManager keyguardManager = (KeyguardManager) mContext.getSystemService(KEYGUARD_SERVICE);
        PackageManager packageManager = mContext.getPackageManager();
        if (keyguardManager == null || !keyguardManager.isKeyguardSecure()) {
            AppMessages.show(mContext, R.string.lock_screen_not_set, MessageKind.ERROR, true);
            return false;
        }
        if (ActivityCompat.checkSelfPermission(mContext,
                Manifest.permission.USE_BIOMETRIC) !=
                PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        if (packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT))
            return true;
        return true;
    }

    private void showRestartMessage() {
        DialogFactory.confirm(mContext, R.string.restart_required_title,
                mContext.getString(R.string.restart_required_msg)
                        + UsefulBits.newLine()
                        + UsefulBits.newLine()
                        + mContext.getString(R.string.restart_now),
                R.string.yes, R.string.no, () -> {
                    // MainActivity reloads when it gets the result back: displayLanguage is part of SettingsSnapshot
                    if (getActivity() != null)
                        getActivity().finish();
                });
    }

    private void handleInfoAndAbout() {
        androidx.preference.Preference about = findPreference("info_about");
        if (about != null)
            about.setOnPreferenceClickListener(preference -> {
                DialogFactory.message(mContext, R.string.info_about,
                        mContext.getString(R.string.welcome_info_domoticz) + UsefulBits.newLine() + UsefulBits.newLine()
                                + mContext.getString(R.string.credits_material_symbols),
                        android.R.string.ok, null, true);
                return true;
            });
    }

    private void handleAdvanceButtons() {
        androidx.preference.Preference logsButton = findPreference("logs_settings");
        androidx.preference.Preference eventsButton = findPreference("events_settings");
        androidx.preference.Preference varsButton = findPreference("vars_settings");

        if (logsButton != null) {
            logsButton.setOnPreferenceClickListener(preference -> {
                Intent intent = new Intent(mContext, LogsActivity.class);
                startActivity(intent);
                return true;
            });
        }
        if (eventsButton != null) {
            eventsButton.setOnPreferenceClickListener(preference -> {
                Intent intent = new Intent(mContext, EventsActivity.class);
                startActivity(intent);
                return true;
            });
        }
        if (varsButton != null) {
            varsButton.setOnPreferenceClickListener(preference -> {
                Intent intent = new Intent(mContext, UserVariablesActivity.class);
                startActivity(intent);
                return true;
            });
        }
    }

    private void handleImportExportButtons() {
        androidx.preference.Preference exportButton = findPreference("export_settings");
        androidx.preference.Preference importButton = findPreference("import_settings");

        // Both use the system file picker, no storage permission needed
        if (exportButton != null)
            exportButton.setOnPreferenceClickListener(preference -> {
                ((SettingsActivity) getActivity()).exportSettings();
                return false;
            });

        if (importButton != null)
            importButton.setOnPreferenceClickListener(preference -> {
                ((SettingsActivity) getActivity()).importSettings();
                return false;
            });
    }

    private void setStartUpScreenDefaultValue() {
    }

    private void showPremiumSnackbar(final String category) {
        try {
            new Handler().postDelayed(() -> {
                if (getView() != null) {
                    AppMessages.show(getContext(), new AppMessage(category + " " + getString(R.string.premium_feature),
                            MessageKind.INFO, true, getString(R.string.upgrade),
                            () -> UsefulBits.openPremiumAppStore(mContext, this)));
                }
            }, (300));
        } catch (Exception ex) {
            Log.e(TAG, "No Snackbar shown: " + ex.getMessage());
        }
    }

    public void showSnackbar(final String text, final MessageKind kind) {
        try {
            new Handler().postDelayed(() -> {
                if (getView() != null) {
                    AppMessages.show(getContext(), new AppMessage(text, kind, true));
                }
            }, (300));
        } catch (Exception ex) {
            Log.e(TAG, "No Snackbar shown: " + ex.getMessage());
        }
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        inflater.inflate(R.menu.menu_preferences, menu);
        MenuItem searchMenuItem = menu.findItem(R.id.search);
        searchViewAction = (SearchView) MenuItemCompat.getActionView(searchMenuItem);
        searchViewAction.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                return false;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                // Filter on preferences
                filter = newText;
                if (!UsefulBits.isEmpty(filter))
                    filter = filter.toLowerCase();
                applyFilter();
                return false;
            }
        });
        super.onCreateOptionsMenu(menu, inflater);
    }

    @Override
    public void OnDone(boolean IsPremiumEnabled) {
        try {
            ((SettingsActivity) getActivity()).recreate();
        } catch (Exception ex) {
        }
    }
}