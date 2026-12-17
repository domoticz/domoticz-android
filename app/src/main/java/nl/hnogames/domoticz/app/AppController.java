
package nl.hnogames.domoticz.app;

import android.app.Activity;
import android.app.Application;
import android.app.NotificationChannel;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.RemoteException;
import android.preference.PreferenceManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.multidex.MultiDex;
import androidx.multidex.MultiDexApplication;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.RetryPolicy;
import com.android.volley.toolbox.Volley;
import com.google.android.gms.analytics.GoogleAnalytics;
import com.google.android.gms.analytics.Tracker;
import com.revenuecat.purchases.CustomerInfo;
import com.revenuecat.purchases.Offerings;
import com.revenuecat.purchases.Purchases;
import com.revenuecat.purchases.PurchasesConfiguration;
import com.revenuecat.purchases.PurchasesError;
import com.revenuecat.purchases.interfaces.ReceiveCustomerInfoCallback;
import com.revenuecat.purchases.interfaces.ReceiveOfferingsCallback;

import org.altbeacon.beacon.BeaconConsumer;
import org.altbeacon.beacon.BeaconManager;
import org.altbeacon.beacon.BeaconParser;
import org.altbeacon.beacon.Identifier;
import org.altbeacon.beacon.Region;
import org.altbeacon.beacon.powersave.BackgroundPowerSaver;
import org.altbeacon.beacon.service.RunningAverageRssiFilter;
import org.altbeacon.beacon.startup.BootstrapNotifier;

import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.X509TrustManager;

import de.duenndns.ssl.MemorizingTrustManager;
import nl.hnogames.domoticz.BuildConfig;
import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.billing.EntitlementRepository;
import nl.hnogames.domoticz.theme.ThemeManager;
import nl.hnogames.domoticz.containers.BeaconInfo;
import nl.hnogames.domoticz.containers.NotificationInfo;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.SubscriptionsListener;
import nl.hnogames.domoticz.utils.FirebaseConfigHelper;
import nl.hnogames.domoticz.utils.NotificationUtil;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver;
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver;

public class AppController extends MultiDexApplication implements BootstrapNotifier, BeaconConsumer {
    public static final String TAG = AppController.class.getSimpleName();
    private static final String IBEACON_LAYOUT = "m:2-3=0215,i:4-19,i:20-21,i:22-23,p:24-24";
    private static final String ALTBEACON_LAYOUT = "m:2-3=beac,i:4-19,i:20-21,i:22-23,p:24-24,d:25-25";
    private static final String EDDYSTONE_LAYOUT = "x,s:0-1=feaa,m:2-2=20,d:3-3,d:4-5,d:6-7,d:8-11,d:12-15";
    private static final String EDDYSTONE2_LAYOUT = "s:0-1=feaa,m:2-2=00,p:3-3:-41,i:4-13,i:14-19";
    private static final String EDDYSTONE3_LAYOUT = "s:0-1=feaa,m:2-2=10,p:3-3:-41,i:4-20v";

    private static final String BACKGROUND_NOTIFICATION_CHANNEL_ID = "6516581";
    public static com.revenuecat.purchases.Package premiumPackage;
    public static CustomerInfo customer;
    private static AppController mInstance;
    public BeaconManager beaconManager;
    int socketTimeout = 1000 * 5;               // 5 seconds
    private RequestQueue mRequestQueue;
    private Tracker mTracker;
    private SharedPrefUtil mSharedPrefs;
    private BackgroundPowerSaver backgroundPowerSaver;
    private boolean beaconScanningStarted = false;

    public static synchronized AppController getInstance() {
        return mInstance;
    }

    public static void HandleRestoreSubscriptions(SubscriptionsListener listener) {
        Purchases.getSharedInstance().restorePurchases(new ReceiveCustomerInfoCallback() {
            @Override
            public void onReceived(@NonNull CustomerInfo customerInfo) {
                HandleCustomerInfo(customerInfo);
                if (listener != null)
                    listener.OnDone(EntitlementRepository.isPremium());
            }

            @Override
            public void onError(@NonNull PurchasesError purchasesError) {
            }
        });
    }

    private static void HandleCustomerInfo(@NonNull CustomerInfo customerInfo) {
        customer = customerInfo;
        EntitlementRepository.onCustomerInfo(customerInfo);
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // a system dark/light switch: the widget colours are baked in at draw time, so redraw them
        nl.hnogames.domoticz.widgets.WidgetNightSync.onSystemUiMode(this, newConfig.uiMode);
    }

    @Override
    public void onCreate() {
        super.onCreate();

        // CRITICAL: Initialize Firebase FIRST before anything else
        // This must happen before FirebaseInstanceIdService tries to get the default instance
        mInstance = this;
        mSharedPrefs = new SharedPrefUtil(this);
        ThemeManager.applyNightMode(this);
        initializeUserFirebase();

        registerActivityLifecycleCallbacks(new AppLifecycleTracker());
        registerActivityLifecycleCallbacks(new ThirdPartyThemeCallbacks());

        // Beacon scanning is started from AppLifecycleTracker once an activity is resumed:
        // starting a location-type foreground service from a background process start is not allowed.

        HandleSubscriptions();
    }

    public void HandleSubscriptions() {
        Purchases.setDebugLogsEnabled(BuildConfig.DEBUG);
        String key = getString(R.string.revenuecat_apikey);

        Purchases.configure(new PurchasesConfiguration.Builder(this, key).build());
        Purchases.getSharedInstance().getOfferings(new ReceiveOfferingsCallback() {
            @Override
            public void onReceived(@NonNull Offerings offerings) {
                if (offerings.getCurrent() != null) {
                    List<com.revenuecat.purchases.Package> availablePackages = offerings.getCurrent().getAvailablePackages();
                    if (availablePackages.size() > 0) {
                        premiumPackage = availablePackages.get(0);
                    }
                }
            }

            @Override
            public void onError(@NonNull PurchasesError purchasesError) {
            }
        });

        Purchases.getSharedInstance().getCustomerInfo(new ReceiveCustomerInfoCallback() {
            @Override
            public void onReceived(@NonNull CustomerInfo customerInfo) {
                HandleCustomerInfo(customerInfo);
            }

            @Override
            public void onError(@NonNull PurchasesError purchasesError) {
            }
        });
    }

    public void StopBeaconScanning() {
        beaconScanningStarted = false;
        try {
            beaconManager.removeMonitorNotifier(this);
            List<BeaconInfo> beacons = mSharedPrefs.getBeaconList();
            for (BeaconInfo b : beacons) {
                beaconManager.stopMonitoringBeaconsInRegion(new Region(b.getName(), Identifier.parse(b.getId()), Identifier.parse(String.valueOf(b.getMajor())), Identifier.parse(String.valueOf(b.getMinor()))));
            }
            beaconManager.unbind(this);
        } catch (Exception e) {
            if (e.getMessage() != null)
                Log.e("BeaconManager", e.getMessage());
        }
    }

    public void StartBeaconScanning() throws RemoteException {
        if (!PermissionGate.isUsable(this, Feature.BEACON)) {
            Log.w("BeaconManager", "Missing location/bluetooth scan permission, not starting beacon scanning");
            return;
        }
        try {
            createNotificationChannel(
                    BACKGROUND_NOTIFICATION_CHANNEL_ID,
                    R.string.beacon_scan,
                    R.string.beacon_scan_desc
            );

            beaconManager = org.altbeacon.beacon.BeaconManager.getInstanceForApplication(this);
            if (beaconManager.isBound(this)) {
                // Already set up; enableForegroundServiceScanning would throw once consumers are bound
                beaconScanningStarted = true;
                return;
            }

            NotificationCompat.Builder mBuilder = new NotificationCompat.Builder(this, BACKGROUND_NOTIFICATION_CHANNEL_ID);
            mBuilder.setSmallIcon(R.drawable.domoticz_white);
            mBuilder.setContentTitle(this.getString(R.string.beacon_scan_desc));
            Intent intent = new Intent(this, MainActivity.class);
            PendingIntent pendingIntent = PendingIntent.getActivity(
                    this, 0, intent, PendingIntent.FLAG_IMMUTABLE
            );
            mBuilder.setContentIntent(pendingIntent);

            try {
                beaconManager.enableForegroundServiceScanning(mBuilder.build(), 997755);
            } catch (Exception ex) {
                // Do not bind; leave state clean so the next resume can retry from scratch
                beaconScanningStarted = false;
                Log.e("BeaconManager", "Failed to enable foreground service scanning: " + ex.getMessage());
                return;
            }

            beaconManager.getBeaconParsers().clear();
            beaconManager.getBeaconParsers().add(new BeaconParser().setBeaconLayout(IBEACON_LAYOUT));
            beaconManager.getBeaconParsers().add(new BeaconParser().setBeaconLayout(ALTBEACON_LAYOUT));
            beaconManager.getBeaconParsers().add(new BeaconParser().setBeaconLayout(EDDYSTONE_LAYOUT));
            beaconManager.getBeaconParsers().add(new BeaconParser().setBeaconLayout(EDDYSTONE2_LAYOUT));
            beaconManager.getBeaconParsers().add(new BeaconParser().setBeaconLayout(EDDYSTONE3_LAYOUT));

            beaconManager.setEnableScheduledScanJobs(false);
            beaconManager.setForegroundScanPeriod(30000L);
            beaconManager.setForegroundBetweenScanPeriod(10000L);
            beaconManager.setBackgroundBetweenScanPeriod(10000L);
            beaconManager.setBackgroundScanPeriod(30000L);
            beaconManager.updateScanPeriods();
            backgroundPowerSaver = new BackgroundPowerSaver(this);

            BeaconManager.setRssiFilterImplClass(RunningAverageRssiFilter.class);
            RunningAverageRssiFilter.setSampleExpirationMilliseconds(10000L);
            beaconManager.bind(this);
            beaconScanningStarted = true;
            BeaconManager.setDebug(true);
        } catch (SecurityException ex) {
            beaconScanningStarted = false;
            Log.e("BeaconManager", "Not allowed to start beacon scanning: " + ex.getMessage());
        } catch (Exception ex) {
            beaconScanningStarted = false;
            if (ex.getClass().getName().endsWith("ForegroundServiceStartNotAllowedException"))
                Log.e("BeaconManager", "Foreground service start not allowed (app in background)");
            else
                Log.e("BeaconManager", "Failed to start beacon scanning: " + ex.getMessage());
        }
    }

    private void createNotificationChannel(String notification_channel, int resIdName, int resIdDescription) {
        CharSequence name = getString(resIdName);
        String description = getString(resIdDescription);
        int importance = android.app.NotificationManager.IMPORTANCE_DEFAULT;
        NotificationChannel channel = new NotificationChannel(notification_channel, name, importance);
        channel.setDescription(description);
        android.app.NotificationManager notificationManager = getSystemService(android.app.NotificationManager.class);
        notificationManager.createNotificationChannel(channel);
    }

    public RequestQueue getRequestQueue() {
        SSLContext sc;
        if (mRequestQueue == null) {
            Context context = getApplicationContext();
            try {
                Log.d(TAG, "Initializing SSL");
                MemorizingTrustManager mtm = new MemorizingTrustManager(context);
                sc = SSLContext.getInstance("TLS");
                sc.init(null, new X509TrustManager[]{mtm}, new java.security.SecureRandom());
                HttpsURLConnection.setDefaultSSLSocketFactory(sc.getSocketFactory());
                HttpsURLConnection.setDefaultHostnameVerifier(
                        mtm.wrapHostnameVerifier(HttpsURLConnection.getDefaultHostnameVerifier()));
            } catch (KeyManagementException | NoSuchAlgorithmException e) {
                e.printStackTrace();
            }
            mRequestQueue = Volley.newRequestQueue(context);
        }
        return mRequestQueue;
    }

    public <T> void addToRequestQueue(Request<T> req) {
        req.setTag(TAG);

        RetryPolicy retryPolicy = new DefaultRetryPolicy(socketTimeout,
                DefaultRetryPolicy.DEFAULT_MAX_RETRIES,
                DefaultRetryPolicy.DEFAULT_BACKOFF_MULT);

        req.setRetryPolicy(retryPolicy);
        getRequestQueue().add(req);
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        MultiDex.install(this);
    }

    /**
     * Gets the default {@link Tracker} for this {@link Application}.
     *
     * @return tracker
     */
    synchronized public Tracker getDefaultTracker() {
        if (mTracker == null) {
            GoogleAnalytics analytics = GoogleAnalytics.getInstance(this);
            mTracker = analytics.newTracker(getString(R.string.analiticsapikey));
        }
        return mTracker;
    }

    @Override
    public void onBeaconServiceConnect() {
        try {
            int counter = 0;
            beaconManager.addMonitorNotifier(this);
            List<BeaconInfo> beacons = mSharedPrefs.getBeaconList();
            if (beacons != null) {
                for (BeaconInfo b : beacons) {
                    if (b.isEnabled()) {
                        counter++;
                        beaconManager.startMonitoringBeaconsInRegion(new Region(b.getName(), Identifier.parse(b.getId()), Identifier.parse(String.valueOf(b.getMajor())), Identifier.parse(String.valueOf(b.getMinor()))));
                    }
                }
            }
            if (counter == 0)
                StopBeaconScanning();
        } catch (Exception e) {
            if (e.getMessage() != null)
                Log.e("BeaconManager", e.getMessage());
        }
    }

    @Override
    public void didEnterRegion(Region region) {
        BeaconInfo beaconFound = mSharedPrefs.getBeacon(region.getUniqueId());
        Log.d(TAG, "Triggered entering a beacon region: " + beaconFound.getName());

        if (mSharedPrefs.isBeaconNotificationsEnabled()) {
            String notificationTitle = String.format(getString(R.string.beacon_entering), beaconFound.getName());
            String notificationDescription = getString(R.string.beacon_entering_text);
            NotificationUtil.sendSimpleNotification(new NotificationInfo(-1, notificationTitle, notificationDescription, 0, new Date()), this);
        }
        if (beaconFound.getSwitchIdx() > 0)
            handleSwitch(this, beaconFound.getSwitchIdx(), beaconFound.getSwitchPassword(), true, beaconFound.getValue(), beaconFound.isSceneOrGroup());
    }

    @Override
    public void didExitRegion(Region region) {
        BeaconInfo beaconFound = mSharedPrefs.getBeacon(region.getUniqueId());
        Log.d(TAG, "Triggered leaving a beacon region: " + beaconFound.getName());

        if (mSharedPrefs.isBeaconNotificationsEnabled()) {
            String notificationTitle = String.format(
                    getString(R.string.beacon_leaving),
                    beaconFound.getName());
            String notificationDescription = getString(R.string.beacon_leaving_text);
            NotificationUtil.sendSimpleNotification(new NotificationInfo(-1, notificationTitle, notificationDescription, 0, new Date()), this);
        }
        if (beaconFound.getSwitchIdx() > 0)
            handleSwitch(this, beaconFound.getSwitchIdx(), beaconFound.getSwitchPassword(), false, beaconFound.getValue(), beaconFound.isSceneOrGroup());
    }

    @Override
    public void didDetermineStateForRegion(int state, Region region) {
        String s = state == 0 ? "Out of distance" : "In distance";
        Log.i("BeaconManager", s + " " + region.getUniqueId());
    }

    private void handleSwitch(final Context context, final int idx, final String password, final boolean checked, final String value, final boolean isSceneOrGroup) {
        StaticHelper.getDomoticz(context).getDevice(new DevicesReceiver() {
            @Override
            public void onReceiveDevices(ArrayList<DevicesInfo> mDevicesInfo) {
            }

            @Override
            public void onReceiveDevice(DevicesInfo mDevicesInfo) {
                if (mDevicesInfo == null)
                    return;

                int jsonAction;
                int jsonUrl = DomoticzValues.Json.Url.Set.SWITCHES;
                int jsonValue = 0;

                if (!isSceneOrGroup) {
                    if (checked) {
                        jsonAction = DomoticzValues.Device.Switch.Action.ON;
                        if (!UsefulBits.isEmpty(value)) {
                            jsonAction = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL;
                            jsonValue = getSelectorValue(mDevicesInfo, value);
                        }
                    } else {
                        jsonAction = DomoticzValues.Device.Switch.Action.OFF;
                        if (!UsefulBits.isEmpty(value)) {
                            jsonAction = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL;
                            jsonValue = 0;
                            if (mDevicesInfo.getStatus() != value)//before turning stuff off check if the value is still the same as the on value (else something else took over)
                                return;
                        }
                    }

                    if (mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.BLINDS ||
                            mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.BLINDPERCENTAGE ||
                            mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.DOORLOCKINVERTED) {
                        if (checked)
                            jsonAction = DomoticzValues.Device.Switch.Action.OFF;
                        else
                            jsonAction = DomoticzValues.Device.Switch.Action.ON;
                    } else if (mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.PUSH_ON_BUTTON)
                        jsonAction = DomoticzValues.Device.Switch.Action.ON;
                    else if (mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.PUSH_OFF_BUTTON)
                        jsonAction = DomoticzValues.Device.Switch.Action.OFF;
                } else {
                    jsonUrl = DomoticzValues.Json.Url.Set.SCENES;
                    if (!checked) {
                        jsonAction = DomoticzValues.Scene.Action.ON;
                    } else
                        jsonAction = DomoticzValues.Scene.Action.OFF;
                    if (mDevicesInfo.getType().equals(DomoticzValues.Scene.Type.SCENE))
                        jsonAction = DomoticzValues.Scene.Action.ON;
                }
                StaticHelper.getDomoticz(context).setAction(idx, jsonUrl, jsonAction, jsonValue, password, new setCommandReceiver() {
                    @Override
                    public void onReceiveResult(String result) {
                    }

                    @Override
                    public void onError(Exception error) {
                    }
                });
            }

            @Override
            public void onError(Exception error) {
            }

        }, idx, isSceneOrGroup);
    }

    private int getSelectorValue(DevicesInfo mDevicesInfo, String value) {
        if (mDevicesInfo == null || mDevicesInfo.getLevelNames() == null)
            return 0;

        int jsonValue = 0;
        if (!UsefulBits.isEmpty(value)) {
            ArrayList<String> levelNames = mDevicesInfo.getLevelNames();
            int counter = 0;
            for (String l : levelNames) {
                if (l.equals(value))
                    break;
                else
                    counter += 10;
            }
            jsonValue = counter;
        }
        return jsonValue;
    }

    /**
     * Initialize Firebase with user configuration if available
     * MUST be called as the first thing in onCreate() to prevent crashes
     */
    private void initializeUserFirebase() {
        if (mSharedPrefs.hasFirebaseConfig()) {
            Log.d(TAG, "Initializing Firebase with user configuration");
            FirebaseConfigHelper.initializeFirebase(this, mSharedPrefs);
        } else {
            Log.w(TAG, "No Firebase configuration found - push notifications will not work");
            Log.w(TAG, "Please configure Firebase in Settings -> Notifications -> Firebase Settings");
        }
    }

    /**
     * Restart the app
     */
    public void restartApp() {
        Intent intent = new Intent(getApplicationContext(), MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    /**
     * Activities from libraries (leku's LocationPickerActivity) do not call ThemeManager.apply themselves and
     * would stay on the launch theme. API 29+ applies the user's theme in onActivityPreCreated (before the
     * window is created); on API 26-28 there is no pre-create callback, so it is applied in onActivityCreated,
     * which runs at the end of super.onCreate, before the activity calls setContentView.
     */
    private static class ThirdPartyThemeCallbacks implements Application.ActivityLifecycleCallbacks {
        private static boolean needsTheme(Activity activity) {
            return activity instanceof com.adevinta.leku.LocationPickerActivity;
        }

        @Override
        public void onActivityPreCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            if (needsTheme(activity)) {
                ThemeManager.apply(activity);
                ThemeManager.updateStatusBarContrast(activity);
            }
        }

        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            if (android.os.Build.VERSION.SDK_INT < 29 && needsTheme(activity)) {
                ThemeManager.apply(activity);
                ThemeManager.updateStatusBarContrast(activity);
            }
        }

        @Override public void onActivityStarted(@NonNull Activity activity) { }
        @Override public void onActivityResumed(@NonNull Activity activity) { }
        @Override public void onActivityPaused(@NonNull Activity activity) { }
        @Override public void onActivityStopped(@NonNull Activity activity) { }
        @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) { }
        @Override public void onActivityDestroyed(@NonNull Activity activity) { }
    }

    private static volatile boolean appInForeground = false;

    /** Whether an activity of the app is started (the app is visible). */
    public static boolean isAppInForeground() {
        return appInForeground;
    }

    public class AppLifecycleTracker implements Application.ActivityLifecycleCallbacks {
        private int numStarted = 0;
        private boolean isInBackground = true;

        @Override
        public void onActivityStarted(@NonNull Activity activity) {
            if (numStarted == 0) {
                if (isInBackground) {
                    if (activity instanceof MainActivity && !MainActivity.fromSettings) {
                        ((MainActivity) activity).authenticateUser();
                    }
                }
                isInBackground = false;
            }
            numStarted++;
            appInForeground = true;
        }

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
            numStarted--;
            if (numStarted == 0) {
                isInBackground = true;
                appInForeground = false;
            }
        }

        @Override
        public void onActivityResumed(@NonNull Activity activity) {
            // A resumed activity means the app is in the foreground and may start the foreground service
            if (!beaconScanningStarted && mSharedPrefs != null && mSharedPrefs.isBeaconEnabled()
                    && PermissionGate.isUsable(AppController.this, Feature.BEACON)) {
                try {
                    StartBeaconScanning();
                } catch (RemoteException e) {
                    Log.e("BeaconManager", "Failed to start beacon scanning: " + e.getMessage());
                }
            }
        }

        @Override
        public void onActivityPaused(@NonNull Activity activity) {

        }

        @Override
        public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle bundle) {

        }

        @Override
        public void onActivityDestroyed(@NonNull Activity activity) {

        }

        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle bundle) {

        }
    }
}