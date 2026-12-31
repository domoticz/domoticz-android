
package nl.hnogames.domoticz.app;

import nl.hnogames.domoticz.widgets.data.WidgetStore;
import nl.hnogames.domoticz.utils.StoredHashes;
import nl.hnogames.domoticz.ui.message.MessageKind;
import nl.hnogames.domoticz.sensors.ForegroundRun;
import nl.hnogames.domoticz.sensors.SensorEvents;
import nl.hnogames.domoticz.sensors.SensorState;
import nl.hnogames.domoticz.sensors.SensorStore;
import nl.hnogames.domoticz.billing.PremiumChange;
import nl.hnogames.domoticz.routines.StarterKind;
import nl.hnogames.domoticz.ui.routines.KindMasterPrefs;
import nl.hnogames.domoticz.ui.connection.ConnectionMonitor;
import nl.hnogames.domoticz.ui.message.AppMessages;
import android.app.Activity;
import android.app.Application;
import android.app.NotificationChannel;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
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
import com.revenuecat.purchases.CacheFetchPolicy;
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
import org.altbeacon.beacon.Region;
import org.altbeacon.beacon.powersave.BackgroundPowerSaver;
import org.altbeacon.beacon.service.RunningAverageRssiFilter;
import org.altbeacon.beacon.startup.BootstrapNotifier;

import java.io.File;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.Date;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import kotlin.Pair;
import kotlin.Unit;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.X509TrustManager;

import de.duenndns.ssl.MemorizingTrustManager;
import nl.hnogames.domoticz.ui.routines.StarterDisplayText;
import nl.hnogames.domoticz.routines.engine.BeaconRegions;
import nl.hnogames.domoticz.routines.engine.BeaconRegistration;
import nl.hnogames.domoticz.routines.engine.RoutineStarts;
import nl.hnogames.domoticz.routines.engine.RoutineUpgrade;
import nl.hnogames.domoticz.routines.engine.RoutineDispatcher;
import nl.hnogames.domoticz.BuildConfig;
import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.security.AppLock;
import nl.hnogames.domoticz.security.NotTheApp;
import nl.hnogames.domoticz.billing.EntitlementRepository;
import nl.hnogames.domoticz.billing.EntitlementRules;
import nl.hnogames.domoticz.billing.PrefsEntitlementStore;
import nl.hnogames.domoticz.theme.ThemeManager;
import nl.hnogames.domoticz.containers.NotificationInfo;
import nl.hnogames.domoticz.interfaces.SubscriptionsListener;
import nl.hnogames.domoticz.routines.StarterEvent;
import nl.hnogames.domoticz.utils.VolleyCacheCleanup;
import nl.hnogames.domoticz.utils.FirebaseConfigHelper;
import nl.hnogames.domoticz.utils.NotificationUtil;
import nl.hnogames.domoticz.utils.SerializableManager;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticzapi.Utils.LoginMigration;
import nl.hnogames.domoticzapi.Utils.LogSafeHttpStack;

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
    private MemorizingTrustManager certificates;
    private Tracker mTracker;
    private SharedPrefUtil mSharedPrefs;
    private BackgroundPowerSaver backgroundPowerSaver;
    private boolean beaconScanningStarted = false;
    private static final long ENTITLEMENT_EVERY_MS = 6 * 60 * 60 * 1000L;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static synchronized AppController getInstance() {
        return mInstance;
    }

    public static void HandleRestoreSubscriptions(SubscriptionsListener listener) {
        if (!Purchases.isConfigured())
            return;
        Purchases.getSharedInstance().restorePurchases(new ReceiveCustomerInfoCallback() {
            @Override
            public void onReceived(@NonNull CustomerInfo customerInfo) {
                HandleCustomerInfo(customerInfo);
                tellRestore(EntitlementRepository.isPremium()
                        ? R.string.premium_restored : R.string.premium_restore_nothing,
                        EntitlementRepository.isPremium() ? MessageKind.SUCCESS : MessageKind.INFO);
                if (listener != null)
                    listener.OnDone(EntitlementRepository.isPremium());
            }

            @Override
            public void onError(@NonNull PurchasesError purchasesError) {
                tellRestore(R.string.premium_restore_failed, MessageKind.ERROR);
            }
        });
    }

    private static void tellRestore(int message, MessageKind kind) {
        AppMessages.show(mInstance, message, kind, true);
    }

    private static void HandleCustomerInfo(@NonNull CustomerInfo customerInfo) {
        customer = customerInfo;
        EntitlementRepository.onCustomerInfo(customerInfo);
        if (mInstance != null)
            nl.hnogames.domoticz.speech.SpeechShortcut.sync(mInstance, true);
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // a system dark/light switch: the widget colours are baked in at draw time, so redraw them
        nl.hnogames.domoticz.widgets.WidgetNightSync.onSystemUiMode(this, newConfig.uiMode);
    }

    /** Off the main thread, as this writes. Only when sensors are on. */
    private void noteSensorSilence() {
        new Thread(() -> {
            try {
                SensorStore store = SensorStore.Companion.of(this);
                SensorState state = store.state();
                if (state != null && state.getOn()) store.noteSilence(EntitlementRepository.isPaused());
            } catch (Exception e) {
                Log.w("AppController", "Could not note the sensors: " + e.getClass().getSimpleName());
            }
        }, "sensor-silence").start();
    }

    @Override
    public void onCreate() {
        super.onCreate();

        // CRITICAL: Initialize Firebase FIRST before anything else
        // This must happen before FirebaseInstanceIdService tries to get the default instance
        mInstance = this;
        mSharedPrefs = new SharedPrefUtil(this);
        // before any receiver, tile, widget or service of this process can fire
        EntitlementRepository.load(PrefsEntitlementStore.of(this));
        SensorEvents.start(this);
        noteSensorSilence();
        RoutineUpgrade.atStart(this);
        ThemeManager.applyNightMode(this);
        // before anything reads or saves the servers: older versions kept password hashes with their config
        StoredHashes.cleanPreferences(PreferenceManager.getDefaultSharedPreferences(this));
        StoredHashes.cleanConfigFiles(getFilesDir(), new File(getNoBackupFilesDir(), "config_file_hashes_removed"));
        StoredHashes.deleteOldCaches(getFilesDir());
        SerializableManager.removeUnreadCaches(this);
        SerializableManager.removeCachedUserHashes(this);
        initializeUserFirebase();

        nl.hnogames.domoticz.ui.signin.SignIn.init(this);
        // before the tracker, which tells it about every activity
        AppLock.init(this, mSharedPrefs);
        registerActivityLifecycleCallbacks(new AppLifecycleTracker());
        ConnectionMonitor.install();
        registerActivityLifecycleCallbacks(new ThirdPartyThemeCallbacks());

        // Beacon scanning is started from AppLifecycleTracker once an activity is resumed:
        // starting a location-type foreground service from a background process start is not allowed.

        HandleSubscriptions();
        // what a pause stops and a renewal starts again, now and at every later change
        EntitlementRepository.setOnPausedChange(() -> mainHandler.post(() -> PremiumChange.run(this, false)));
        mainHandler.post(() -> PremiumChange.run(this, true));

        new Thread(() -> VolleyCacheCleanup.clearOnce(getCacheDir(), new File(getNoBackupFilesDir(), "volley_cache_cleared_2")),
                "volley-cache-cleanup").start();
        // passwords which an older version stored in clear text
        LoginMigration.runLater(PreferenceManager.getDefaultSharedPreferences(this), getNoBackupFilesDir());
        // and the passcodes of the widgets
        WidgetStore.sealStoredCodes(this);
    }

    public void HandleSubscriptions() {
        // the paid flavour is premium by its build: the store is not asked, neither now nor on foreground
        if (!BuildConfig.NEW_VERSION)
            return;
        Purchases.setDebugLogsEnabled(BuildConfig.DEBUG);
        String key = getString(R.string.revenuecat_apikey);
        // a build without a key: configure would throw, and the last known state stays
        if (key.trim().isEmpty()) {
            Log.w(TAG, "No purchase service key");
            return;
        }

        Purchases.configure(new PurchasesConfiguration.Builder(this, key).build());
        // answers the SDK gets on its own, such as a renewal or an end
        Purchases.getSharedInstance().setUpdatedCustomerInfoListener(AppController::HandleCustomerInfo);
        fetchOfferings();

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

    /** What Upgrade sells. Without it, as after a start with no network, it is asked for again. */
    private static void fetchOfferings() {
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
    }

    /** When this process last asked, in elapsed time; 0 for never. */
    private static volatile long entitlementAsked;

    /** Asks the store in the background; nothing waits for it and no answer changes nothing. */
    private static void refreshEntitlement(CacheFetchPolicy policy) {
        if (!Purchases.isConfigured())
            return;
        entitlementAsked = SystemClock.elapsedRealtime();
        Purchases.getSharedInstance().getCustomerInfo(policy, new ReceiveCustomerInfoCallback() {
            @Override
            public void onReceived(@NonNull CustomerInfo customerInfo) {
                HandleCustomerInfo(customerInfo);
            }

            @Override
            public void onError(@NonNull PurchasesError purchasesError) {
            }
        });
    }

    /** For a routine or widget that runs: a process can live for days without the app being opened. */
    public static void refreshEntitlementIfOld() {
        // the paid flavour is premium by its build
        if (mInstance == null || !BuildConfig.NEW_VERSION)
            return;
        long asked = entitlementAsked;
        if (EntitlementRules.INSTANCE.shouldAsk(EntitlementRepository.INSTANCE.requestDate(), System.currentTimeMillis(),
                asked == 0 ? null : SystemClock.elapsedRealtime() - asked))
            refreshEntitlement(CacheFetchPolicy.FETCH_CURRENT);
    }

    /** While the app is on screen, also on a tablet on the wall that never leaves it. */
    private final Runnable foregroundRefresh = new Runnable() {
        @Override
        public void run() {
            refreshEntitlement(CacheFetchPolicy.NOT_STALE_CACHED_OR_CURRENT);
            if (premiumPackage == null && Purchases.isConfigured())
                fetchOfferings();
            mainHandler.postDelayed(this, ENTITLEMENT_EVERY_MS);
        }
    };

    /** The regions registered in this process. */
    private final List<Region> monitoredRegions = new ArrayList<>();
    private boolean beaconServiceConnected = false;

    public void StopBeaconScanning() {
        beaconScanningStarted = false;
        beaconServiceConnected = false;
        if (beaconManager == null)
            return;
        try {
            beaconManager.removeMonitorNotifier(this);
            // what was registered, not what is stored now
            for (Region region : monitoredRegions) {
                beaconManager.stopMonitoringBeaconsInRegion(region);
            }
            monitoredRegions.clear();
            beaconManager.unbind(this);
        } catch (Exception e) {
            if (e.getMessage() != null)
                Log.e("BeaconManager", e.getMessage());
        }
    }

    /**
     * After a change of routines: stops and starts only the regions that differ from the monitored ones. One that is
     * registered again counts as outside, so the others are left alone.
     */
    public void updateRoutineBeacons() throws RemoteException {
        final List<Region> wanted = routineRegions();
        if (wanted == null)
            return;
        if (wanted.isEmpty() || !KindMasterPrefs.isActive(this, StarterKind.BEACON)) {
            StopBeaconScanning();
            return;
        }
        if (beaconManager == null || !beaconManager.isBound(this)) {
            StartBeaconScanning();
            return;
        }
        // not connected yet: onBeaconServiceConnect reads what is stored by then
        if (!beaconServiceConnected)
            return;
        final Pair<List<Region>, List<Region>> changes = BeaconRegions.INSTANCE.changes(monitoredRegions, wanted);
        for (Region region : changes.getFirst()) {
            try {
                beaconManager.stopMonitoringBeaconsInRegion(region);
            } catch (Exception e) {
                Log.e("BeaconManager", "Could not stop a region: " + e.getClass().getSimpleName());
            }
            monitoredRegions.remove(region);
        }
        for (Region region : changes.getSecond())
            monitor(region);
    }

    private void monitor(Region region) {
        try {
            beaconManager.startMonitoringBeaconsInRegion(region);
            monitoredRegions.add(region);
            RoutineStarts.beaconRegistered(this, region.getUniqueId());
        } catch (Exception e) {
            Log.e("BeaconManager", "Could not monitor a region: " + e.getClass().getSimpleName());
        }
    }

    /** Whether the region of [beacon] is monitored as it is, so it is not reported as new. */
    public boolean isMonitoring(BeaconRegistration beacon) {
        final List<Region> wanted = BeaconRegions.INSTANCE.build(Collections.singletonList(beacon), e -> Unit.INSTANCE,
                b -> BeaconRegions.region(b.getRegion(), b.getUuid(), b.getMajor(), b.getMinor()));
        return !wanted.isEmpty() && BeaconRegions.INSTANCE.changes(monitoredRegions, wanted).getSecond().isEmpty();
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

    /** The certificates the app trusts: the system's and the ones the user accepted. */
    public synchronized MemorizingTrustManager getCertificates() {
        if (certificates == null) {
            certificates = new MemorizingTrustManager(getApplicationContext());
            certificates.setForeground(AppController::isAppInForeground);
        }
        return certificates;
    }

    public RequestQueue getRequestQueue() {
        SSLContext sc;
        if (mRequestQueue == null) {
            Context context = getApplicationContext();
            try {
                Log.d(TAG, "Initializing SSL");
                MemorizingTrustManager mtm = getCertificates();
                sc = SSLContext.getInstance("TLS");
                sc.init(null, new X509TrustManager[]{mtm}, new java.security.SecureRandom());
                HttpsURLConnection.setDefaultSSLSocketFactory(sc.getSocketFactory());
                HttpsURLConnection.setDefaultHostnameVerifier(
                        mtm.wrapHostnameVerifier(HttpsURLConnection.getDefaultHostnameVerifier()));
            } catch (KeyManagementException | NoSuchAlgorithmException e) {
                e.printStackTrace();
            }
            mRequestQueue = Volley.newRequestQueue(context, new LogSafeHttpStack());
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
            beaconManager.addMonitorNotifier(this);
            beaconServiceConnected = true;
            final List<Region> regions = routineRegions();
            // null: the routines cannot be read, what is monitored stays
            if (regions == null)
                return;
            monitoredRegions.clear();
            for (Region region : regions)
                monitor(region);
            if (regions.isEmpty())
                StopBeaconScanning();
        } catch (Exception e) {
            if (e.getMessage() != null)
                Log.e("BeaconManager", e.getMessage());
        }
    }

    private static void invalidBeacon(Exception e) {
        // without the message: it holds the UUID
        Log.e("BeaconManager", "A stored beacon cannot be monitored: " + e.getClass().getSimpleName());
    }

    private List<Region> routineRegions() {
        final List<BeaconRegistration> beacons = RoutineStarts.beacons(this);
        if (beacons == null)
            return null;
        return BeaconRegions.INSTANCE.build(beacons, e -> {
            invalidBeacon(e);
            return Unit.INSTANCE;
        }, b -> BeaconRegions.region(b.getRegion(), b.getUuid(), b.getMajor(), b.getMinor()));
    }

    private void startBeacon(Region region, StarterEvent event) {
        final boolean notify = mSharedPrefs.isBeaconNotificationsEnabled();
        final RoutineDispatcher.Dispatched routines = RoutineStarts.beacon(this, region.getUniqueId(), event, notify);
        if (notify && !routines.getNames().isEmpty())
            notifyBeacon(routines.getNames().get(0), event);
    }

    private void notifyBeacon(String name, StarterEvent event) {
        final boolean entering = event == StarterEvent.ENTER;
        String title = String.format(getString(entering ? R.string.beacon_entering : R.string.beacon_leaving),
                StarterDisplayText.INSTANCE.of(name, StarterDisplayText.MAX));
        String description = getString(entering ? R.string.beacon_entering_text : R.string.beacon_leaving_text);
        NotificationUtil.sendSimpleNotification(new NotificationInfo(-1, title, description, 0, new Date()), this);
    }

    @Override
    public void didEnterRegion(Region region) {
        startBeacon(region, StarterEvent.ENTER);
    }

    @Override
    public void didExitRegion(Region region) {
        startBeacon(region, StarterEvent.EXIT);
    }

    @Override
    public void didDetermineStateForRegion(int state, Region region) {
        String s = state == 0 ? "Out of distance" : "In distance";
        Log.i("BeaconManager", s + " " + region.getUniqueId());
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

        @Override
        public void onActivityStarted(@NonNull Activity activity) {
            AppLock.started(activity);
            if (activity instanceof NotTheApp) return;
            if (numStarted == 0) {
                ForegroundRun.start(AppController.this);
                mainHandler.removeCallbacks(foregroundRefresh);
                foregroundRefresh.run();
            }
            numStarted++;
            appInForeground = true;
        }

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
            AppMessages.INSTANCE.stopped(activity);
            AppLock.stopped(activity);
            if (activity instanceof NotTheApp) return;
            numStarted--;
            if (numStarted == 0) {
                appInForeground = false;
                mainHandler.removeCallbacks(foregroundRefresh);
            }
        }

        @Override
        public void onActivityResumed(@NonNull Activity activity) {
            AppLock.resumed(activity);
            AppMessages.INSTANCE.resumed(activity);
            // A resumed activity means the app is in the foreground and may start the foreground service
            if (!beaconScanningStarted && mSharedPrefs != null
                    && KindMasterPrefs.isActive(AppController.this, StarterKind.BEACON)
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
            AppMessages.INSTANCE.paused(activity);
        }

        @Override
        public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle bundle) {

        }

        @Override
        public void onActivityDestroyed(@NonNull Activity activity) {
            AppLock.destroyed(activity);
        }

        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle bundle) {
            AppLock.created(activity);
        }
    }
}