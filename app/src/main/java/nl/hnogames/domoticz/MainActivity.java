package nl.hnogames.domoticz;

import nl.hnogames.domoticz.app.AppController;
import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.billing.EntitlementRepository;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.StrictMode;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import android.util.TypedValue;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.SearchView;
import androidx.appcompat.widget.Toolbar;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.MenuItemCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.github.zagum.speechrecognitionview.RecognitionProgressView;
import com.github.zagum.speechrecognitionview.adapters.RecognitionListenerAdapter;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.RequestConfiguration;
import com.google.android.gms.analytics.HitBuilders;
import com.google.android.gms.analytics.Tracker;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.snackbar.Snackbar;
import com.mikepenz.google_material_typeface_library.GoogleMaterial;
import com.mikepenz.materialdrawer.AccountHeader;
import com.mikepenz.materialdrawer.AccountHeaderBuilder;
import com.mikepenz.materialdrawer.Drawer;
import com.mikepenz.materialdrawer.DrawerBuilder;
import com.mikepenz.materialdrawer.model.DividerDrawerItem;
import com.mikepenz.materialdrawer.model.PrimaryDrawerItem;
import com.mikepenz.materialdrawer.model.ProfileDrawerItem;
import com.mikepenz.materialdrawer.model.SecondaryDrawerItem;
import com.mikepenz.materialdrawer.model.interfaces.IDrawerItem;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.Executors;

import hotchemi.android.rate.AppRate;
import nl.hnogames.domoticz.app.AppCompatAssistActivity;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.LocalNetwork;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.permissions.PermissionManager;
import nl.hnogames.domoticz.app.DomoticzCardFragment;
import nl.hnogames.domoticz.app.DomoticzDashboardFragment;
import nl.hnogames.domoticz.app.DomoticzRecyclerFragment;
import nl.hnogames.domoticz.app.RefreshFragment;
import nl.hnogames.domoticz.containers.QRCodeInfo;
import nl.hnogames.domoticz.containers.SpeechInfo;
import nl.hnogames.domoticz.fragments.Cameras;
import nl.hnogames.domoticz.fragments.Logs;
import nl.hnogames.domoticz.fragments.Temperature;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.service.WifiReceiver;
import nl.hnogames.domoticz.service.WifiReceiverManager;
import nl.hnogames.domoticz.ui.PasswordDialog;
import nl.hnogames.domoticz.ui.SortDialog;
import nl.hnogames.domoticz.utils.GCMUtils;
import nl.hnogames.domoticz.utils.FirebaseConfigHelper;
import nl.hnogames.domoticz.utils.GeoUtils;
import nl.hnogames.domoticz.utils.InsetsUtil;
import nl.hnogames.domoticz.utils.SerializableManager;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.TalkBackUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticz.utils.WidgetUtils;
import nl.hnogames.domoticz.widgets.WidgetUpdateHelper;
import nl.hnogames.domoticz.onboarding.OnboardingActivity;
import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Containers.LoginInfo;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Containers.UserInfo;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Interfaces.ConfigReceiver;
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver;
import nl.hnogames.domoticzapi.Interfaces.LoginReceiver;
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver;

public class MainActivity extends AppCompatAssistActivity {
    private PermissionManager permissionManager;
    public static final int ADS_IDX = AdSlot.ADS_IDX;
    public static boolean fromSettings = false;
    private static TalkBackUtil oTalkBackUtil;
    private final int iQRResultCode = 775;
    private final int iWelcomeResultCode = 885;
    private final int iSettingsResultCode = 995;
    private final String TAG = MainActivity.class.getSimpleName();
    public Exception configException;
    public FrameLayout frameLayout;
    public FloatingActionButton fabSort;
    private SharedPrefUtil mSharedPrefs;
    private SearchView searchViewAction;
    private CollapsingToolbarLayout toolbarLayout;
    private Toolbar toolbar;
    private ArrayList<String> stackFragments = new ArrayList<>();
    private Timer cameraRefreshTimer = null;
    private Timer autoRefreshTimer = null;
    private Fragment latestFragment = null;
    private Drawer drawer;
    private AccountHeader accountHeader;
    // System bar + cutout insets from the last dispatch (null until the first one arrives)
    private Insets lastBarInsets;
    // Fragment whose own bottom bar already extends under the navigation bar (MainPager, TemperatureMainPager)
    private Fragment bottomBarOwner;
    private SpeechRecognizer speechRecognizer;
    private RecognitionProgressView recognitionProgressView;
    private RecognitionListenerAdapter recognitionListener;
    private boolean listeningSpeechRecognition = false;
    private boolean fromShortcut = false;
    private ConfigInfo mConfigInfo;
    private BiometricPrompt biometricPrompt;
    private BiometricPrompt.PromptInfo promptInfo;

    public ConfigInfo getConfig() {
        return mConfigInfo;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        permissionManager = PermissionManager.forActivity(this, this::onPermissionResult);
        // Only honoured in the same process: after process death askedThisSession is false and no request is in flight
        localNetworkStartPending = savedInstanceState != null && savedInstanceState.getBoolean(STATE_LOCAL_NETWORK_PENDING, false)
                && LocalNetwork.askedThisSession;

        configException = null;
        try {
            Method m = StrictMode.class.getMethod("disableDeathOnFileUriExposure");
            m.invoke(null);
        } catch (Exception e) {
            e.printStackTrace();
        }

        InitBiometric();
        mSharedPrefs = new SharedPrefUtil(this);

        setContentView(R.layout.activity_newmain_paid);

        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        toolbarLayout = findViewById(R.id.collapsingToolbar);
        fabSort = findViewById(R.id.fabSort);
        fabSort.setOnClickListener(v -> {
            Fragment f = latestFragment;
            if (f instanceof DomoticzRecyclerFragment) {
                ((DomoticzRecyclerFragment) f).toggleBackDrop();
            } else if (f instanceof DomoticzDashboardFragment) {
                ((DomoticzDashboardFragment) f).toggleBackDrop();
            }
        });

        TypedValue typedValue = new TypedValue();
        getTheme().resolveAttribute(R.attr.toolbarTextColor, typedValue, true);
        @ColorInt int color = typedValue.data;
        toolbarLayout.setCollapsedTitleTextColor(color);
        toolbarLayout.setExpandedTitleColor(color);

        frameLayout = findViewById(R.id.main);
        if (!UsefulBits.checkPlayServicesAvailable(this))
            this.finish();

        if (mSharedPrefs.isFirstStart()) {
            mSharedPrefs.setNavigationDefaults();
            Intent welcomeWizard = new Intent(this, OnboardingActivity.class);
            startActivityForResult(welcomeWizard, iWelcomeResultCode);
            mSharedPrefs.setFirstStart(false);
        } else {
            new GeoUtils(this, this).AddGeofences();
            resetWorkerThreads();
            initScreen();

            if (mSharedPrefs.showOldVersionDialog()) {
                UsefulBits.ShowOldVersionDialog(this);
                mSharedPrefs.OldVersionDialogShown();
            }
        }

        handleShortcutAction(getIntent());
        fromSettings = false;

        // applyWindowInsets ran inside setContentView, before toolbar and drawer existed: dispatch again
        View insetsContent = findViewById(R.id.main);
        if (insetsContent != null) ViewCompat.requestApplyInsets(insetsContent);
    }


    /**
     * MainActivity layout: CoordinatorLayout with a collapsing AppBarLayout (handles the top inset itself),
     * a FrameLayout (R.id.main) holding the fragments, which scroll themselves, a FAB anchored to the app bar, plus the materialdrawer.
     * <ul>
     * <li>Content gets the left/right cutout inset; the bottom inset is applied exactly once: by the list
     * (see {@link InsetsUtil#padBottomForHostedList}) when the fragment has no bottom bar, otherwise by the fragment's BottomNavigationView
     * (see {@link #setBottomBarOwner}).</li>
     * <li>The toolbar gets the side inset as well (its parent CollapsingToolbarLayout consumes insets).</li>
     * <li>The drawer header and list get the real status bar / navigation bar insets instead of the
     * library's fixed status bar height.</li>
     * </ul>
     */
    @Override
    protected void applyWindowInsets() {
        com.google.android.material.appbar.AppBarLayout appBar = findViewById(R.id.appBar);
        InsetsUtil.applyTopToAppBar(appBar);
        InsetsUtil.marginBottomForFab(findViewById(R.id.fabSort), false);

        View content = findViewById(R.id.main);
        ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            int bars = WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout();
            Insets sides = insets.getInsets(bars);
            lastBarInsets = sides;
            ((ViewGroup) v).setClipToPadding(false);
            v.setPadding(sides.left, v.getPaddingTop(), sides.right, 0);
            View switcherSlot = findViewById(R.id.appbar_switcher_slot);
            if (switcherSlot != null) {
                int pad = getResources().getDimensionPixelSize(R.dimen.dz_space_l);
                switcherSlot.setPadding(sides.left + pad, switcherSlot.getPaddingTop(), sides.right + pad, switcherSlot.getPaddingBottom());
            }
            if (toolbar != null) {
                toolbar.setPadding(sides.left, toolbar.getPaddingTop(), sides.right, toolbar.getPaddingBottom());
            }
            applyDrawerInsets();
            return insets;
        });
        ViewCompat.requestApplyInsets(content);
    }

    /**
     * A fragment with its own bottom bar (BottomNavigationView) tells the activity that it handles the
     * navigation bar inset, so the content area does not add it a second time.
     */
    public void setBottomBarOwner(Fragment owner) {
        bottomBarOwner = owner;
        View content = findViewById(R.id.main);
        if (content != null) ViewCompat.requestApplyInsets(content);
    }

    public boolean hasBottomBarOwner() {
        return bottomBarOwner != null;
    }

    /** One entry of the top switcher: label plus icon (taken from the bottom navigation menu). */
    public static class SwitcherItem {
        public final CharSequence title;
        public final android.graphics.drawable.Drawable icon;

        public SwitcherItem(CharSequence title, android.graphics.drawable.Drawable icon) {
            this.title = title;
            this.icon = icon;
        }
    }

    private Object topSwitcherOwner;
    private com.google.android.material.button.MaterialButtonToggleGroup topSwitcherGroup;
    private boolean topSwitcherSyncing;

    /**
     * Shows a single-selection segmented toggle group pinned below the collapsing title (wide screens
     * use it instead of the bottom bar). [cb] receives the position of a user selection.
     */
    public void showTopSwitcher(List<SwitcherItem> items, int selected, java.util.function.IntConsumer cb) {
        showTopSwitcher(null, items, selected, cb);
    }

    /** Same, remembering the [owner] so that its onDestroyView only hides its own switcher. */
    public void showTopSwitcher(Object owner, List<SwitcherItem> items, int selected, java.util.function.IntConsumer cb) {
        ViewGroup slot = findViewById(R.id.appbar_switcher_slot);
        if (slot == null || items == null || items.isEmpty()) return;
        slot.removeAllViews();
        topSwitcherOwner = owner;

        android.content.Context ctx = slot.getContext();
        com.google.android.material.button.MaterialButtonToggleGroup group =
                new com.google.android.material.button.MaterialButtonToggleGroup(ctx);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        group.setSaveEnabled(false); // the ViewPager restore drives the selection, not stale view state on generated ids
        group.setContentDescription(getString(R.string.view_switcher));

        int onSecondary = com.google.android.material.color.MaterialColors.getColor(slot,
                com.google.android.material.R.attr.colorOnSecondaryContainer);
        int onSurface = com.google.android.material.color.MaterialColors.getColor(slot,
                com.google.android.material.R.attr.colorOnSurface);
        int secondary = com.google.android.material.color.MaterialColors.getColor(slot,
                com.google.android.material.R.attr.colorSecondaryContainer);
        int[][] states = {{android.R.attr.state_checked}, {}};
        android.content.res.ColorStateList content = new android.content.res.ColorStateList(states, new int[]{onSecondary, onSurface});
        android.content.res.ColorStateList fill = new android.content.res.ColorStateList(states, new int[]{secondary, android.graphics.Color.TRANSPARENT});
        int hPad = getResources().getDimensionPixelSize(R.dimen.dz_space_l);

        for (int i = 0; i < items.size(); i++) {
            SwitcherItem item = items.get(i);
            com.google.android.material.button.MaterialButton b = new com.google.android.material.button.MaterialButton(
                    ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            b.setId(View.generateViewId());
            b.setText(item.title);
            b.setAllCaps(false);
            b.setCheckable(true);
            b.setSaveEnabled(false);
            if (item.icon != null) {
                android.graphics.drawable.Drawable icon = item.icon.getConstantState() != null
                        ? item.icon.getConstantState().newDrawable().mutate() : item.icon;
                b.setIcon(icon);
                b.setIconTint(content);
                b.setIconPadding(getResources().getDimensionPixelSize(R.dimen.dz_space_s));
            }
            b.setTextColor(content);
            b.setBackgroundTintList(fill);
            b.setPadding(hPad, b.getPaddingTop(), hPad, b.getPaddingBottom());
            group.addView(b, new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        group.addOnButtonCheckedListener((g, checkedId, isChecked) -> {
            if (!isChecked || topSwitcherSyncing) return;
            int pos = g.indexOfChild(g.findViewById(checkedId));
            if (pos >= 0 && cb != null) cb.accept(pos);
        });

        android.widget.HorizontalScrollView scroller = new android.widget.HorizontalScrollView(ctx);
        scroller.setHorizontalScrollBarEnabled(false);
        // fabSort is anchored to the bottom end of the app bar and overlaps this strip: keep the buttons clear of it
        scroller.setClipToPadding(false);
        scroller.setPaddingRelative(0, 0, getResources().getDimensionPixelSize(R.dimen.top_switcher_end_padding), 0);
        scroller.addView(group, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        slot.addView(scroller, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        topSwitcherGroup = group;
        selectTopSwitcher(owner, selected);
        slot.setVisibility(View.VISIBLE);
    }

    /** Moves the selection (e.g. when the pager was swiped) without calling the callback. Ignored unless [owner] owns the switcher. */
    public void selectTopSwitcher(Object owner, int position) {
        if (topSwitcherGroup == null || topSwitcherOwner != owner) return;
        View child = topSwitcherGroup.getChildAt(position);
        if (child == null || topSwitcherGroup.getCheckedButtonId() == child.getId()) return;
        topSwitcherSyncing = true;
        topSwitcherGroup.check(child.getId());
        topSwitcherSyncing = false;
    }

    public void hideTopSwitcher() {
        topSwitcherOwner = null;
        topSwitcherGroup = null;
        ViewGroup slot = findViewById(R.id.appbar_switcher_slot);
        if (slot != null) {
            slot.removeAllViews();
            slot.setVisibility(View.GONE);
        }
    }

    /** Hides the switcher only if it still belongs to [owner] (a new pager may already have replaced it). */
    public void hideTopSwitcher(Object owner) {
        if (topSwitcherOwner == owner) hideTopSwitcher();
    }

    public void clearBottomBarOwner(Fragment owner) {
        if (bottomBarOwner == owner) setBottomBarOwner(null);
    }

    /**
     * materialdrawer 6.1.2 pads its header with a fixed status bar height and ignores the navigation bar.
     * Replace that with the measured insets (taller with a cutout, nothing under the gesture bar).
     */
    private void applyDrawerInsets() {
        if (lastBarInsets == null || drawer == null) return;
        if (accountHeader != null && accountHeader.getView() != null) {
            View header = accountHeader.getView();
            View guide = header.findViewById(com.mikepenz.materialdrawer.R.id.material_drawer_statusbar_guideline);
            View inner = header.findViewById(com.mikepenz.materialdrawer.R.id.material_drawer_account_header);
            if (guide != null && inner != null
                    && guide.getLayoutParams() instanceof androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) {
                androidx.constraintlayout.widget.ConstraintLayout.LayoutParams glp =
                        (androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) guide.getLayoutParams();
                int delta = lastBarInsets.top - glp.guideBegin;
                if (delta != 0) {
                    glp.guideBegin = lastBarInsets.top;
                    guide.setLayoutParams(glp);
                    ViewGroup.LayoutParams ilp = inner.getLayoutParams();
                    ilp.height += delta;
                    inner.setLayoutParams(ilp);
                }
            }
        }
        RecyclerView list = drawer.getRecyclerView();
        View footer = drawer.getStickyFooter();
        if (footer != null) {
            padBottomOnce(footer, lastBarInsets.bottom);
        } else if (list != null) {
            list.setClipToPadding(false);
            padBottomOnce(list, lastBarInsets.bottom);
        }
    }

    private static void padBottomOnce(View v, int inset) {
        Object base = v.getTag(R.id.tag_insets_initial);
        int baseBottom = base instanceof Integer ? (Integer) base : v.getPaddingBottom();
        v.setTag(R.id.tag_insets_initial, baseBottom);
        v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), baseBottom + inset);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleShortcutAction(intent);
    }

    private void handleShortcutAction(Intent intent) {
        // Handle notification with device IDX - navigate to correct fragment
        if (intent != null && intent.hasExtra("TARGETIDX")) {
            int deviceIdx = intent.getIntExtra("TARGETIDX", -1);
            if (deviceIdx > 0) {
                Log.d(TAG, "Notification clicked with device IDX: " + deviceIdx);
                navigateToDeviceFragment(deviceIdx);
                // Remove the extra to prevent re-triggering on orientation change
                intent.removeExtra("TARGETIDX");
                return;
            }
        }

        // Handle shortcuts
        String shortcutId = intent != null ? intent.getAction() : null;
        if (shortcutId != null) {
            switch (shortcutId) {
                case "open_dashboard":
                    fromShortcut = true;
                    changeFragment("nl.hnogames.domoticz.fragments.Dashboard", false);
                    break;
                case "open_switches":
                    fromShortcut = true;
                    changeFragment("nl.hnogames.domoticz.fragments.Switches", false);
                    break;
                case "open_utilities":
                    fromShortcut = true;
                    changeFragment("nl.hnogames.domoticz.fragments.Utilities", false);
                    break;
                case "open_temperature":
                    fromShortcut = true;
                    changeFragment("nl.hnogames.domoticz.fragments.Temperature", false);
                    break;
                // Handle other shortcuts here
            }
        }
    }

    /**
     * Navigate to the appropriate fragment based on device type
     */
    private void navigateToDeviceFragment(int deviceIdx) {
        // Fetch device info to determine correct fragment
        StaticHelper.getDomoticz(MainActivity.this).getDevice(new nl.hnogames.domoticzapi.Interfaces.DevicesReceiver() {
            @Override
            public void onReceiveDevice(nl.hnogames.domoticzapi.Containers.DevicesInfo device) {
                if (device == null) {
                    Log.w(TAG, "Device not found for idx: " + deviceIdx);
                    // Default to dashboard
                    changeFragment("nl.hnogames.domoticz.fragments.Dashboard", false);
                    return;
                }

                Log.d(TAG, "Device found: " + device.getName() + ", type: " + device.getType() +
                        ", subType: " + device.getSubType() + ", switchType: " + device.getSwitchTypeVal());

                String fragmentName = getFragmentForDeviceType(device);
                Log.d(TAG, "Navigating to fragment: " + fragmentName);

                fromShortcut = true;
                changeFragment(fragmentName, false);
            }

            @Override
            public void onReceiveDevices(java.util.ArrayList<nl.hnogames.domoticzapi.Containers.DevicesInfo> devices) {
                // Not used
            }

            @Override
            public void onError(Exception error) {
                Log.e(TAG, "Error fetching device for navigation", error);
                // Default to dashboard on error
                changeFragment("nl.hnogames.domoticz.fragments.Dashboard", false);
            }
        }, deviceIdx, false);
    }

    /**
     * Determine which fragment to show based on device type
     */
    private String getFragmentForDeviceType(nl.hnogames.domoticzapi.Containers.DevicesInfo device) {
        String type = device.getType();
        String subType = device.getSubType();
        int switchType = device.getSwitchTypeVal();

        if (type == null) {
            return "nl.hnogames.domoticz.fragments.Dashboard";
        }

        // Scenes and Groups
        if (type.equals(nl.hnogames.domoticzapi.DomoticzValues.Scene.Type.SCENE) ||
            type.equals(nl.hnogames.domoticzapi.DomoticzValues.Scene.Type.GROUP)) {
            return "nl.hnogames.domoticz.fragments.Scenes";
        }

        // Temperature/Humidity sensors
        if (type.contains("Temp") || type.contains("Humidity") ||
            (subType != null && (subType.contains("Temp") || subType.contains("Humidity")))) {
            return "nl.hnogames.domoticz.fragments.Temperature";
        }

        // Weather devices
        if (type.equals("Wind") || type.equals("Rain") || type.equals("UV") ||
            (subType != null && (subType.contains("Weather") || subType.equals("Solar Radiation")))) {
            return "nl.hnogames.domoticz.fragments.Weather";
        }

        // Utility devices (power, gas, water, etc.)
        if (type.equals("P1 Smart Meter") || type.equals("YouLess Meter") ||
            type.equals("General") && (subType != null &&
                (subType.contains("kWh") || subType.contains("Gas") ||
                 subType.contains("Water") || subType.contains("Counter") ||
                 subType.contains("Energy") || subType.contains("Percentage") ||
                 subType.equals("Custom Sensor") || subType.equals("Managed Counter")))) {
            return "nl.hnogames.domoticz.fragments.Utilities";
        }

        // Switches, lights, and other toggleable devices
        if (switchType > 0 || type.equals("Lighting 1") || type.equals("Lighting 2") ||
            type.equals("Lighting 3") || type.equals("Lighting 4") ||
            type.equals("Lighting 5") || type.equals("Lighting 6") ||
            type.equals("Light/Switch") || type.equals("Color Switch") ||
            type.equals("Thermostat") || type.equals("Radiator") ||
            type.contains("RFY") || type.contains("ASA")) {
            return "nl.hnogames.domoticz.fragments.Switches";
        }

        // Default to dashboard for unknown types
        return "nl.hnogames.domoticz.fragments.Dashboard";
    }

    public void resetWorkerThreads() {
        if (mSharedPrefs.isWifiEnabled()) {
            try {
                WorkManager.getInstance(getApplicationContext()).cancelAllWorkByTag(WifiReceiver.workTag);
                WorkManager.getInstance(getApplicationContext()).cancelAllWorkByTag(WifiReceiverManager.workTag);
                OneTimeWorkRequest workRequest = new OneTimeWorkRequest
                        .Builder(WifiReceiverManager.class)
                        .addTag(WifiReceiverManager.workTag)
                        .build();
                WorkManager.getInstance(this).enqueue(workRequest);
            } catch (Exception ex) {
                Log.e(TAG, ex.getMessage());
            }
        }
    }

    public void setActionbar(String title) {
        if (toolbarLayout != null) {
            toolbarLayout.setTitle(title);
            toolbarLayout.animate();
        }
    }

    private void InitBiometric() {
        biometricPrompt = new BiometricPrompt(this, Executors.newSingleThreadExecutor(), new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                super.onAuthenticationError(errorCode, errString);
                if (errorCode == 13) {
                    runOnUiThread(() -> FallbackSecurity());
                } else MainActivity.this.finish();
            }

            @Override
            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                super.onAuthenticationSucceeded(result);
            }

            @Override
            public void onAuthenticationFailed() {
                super.onAuthenticationFailed();
            }
        });

        promptInfo = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.app_name_domoticz))
                .setSubtitle(getString(R.string.fingerprint_make_sure))
                .setDescription(getString(R.string.fingerprint_dialog_description))
                .setNegativeButtonText(getString(R.string.security_password_fallback))
                .setConfirmationRequired(false)
                .build();
    }

    private void FallbackSecurity() {
        PasswordDialog passwordDialog = new PasswordDialog(MainActivity.this, null);
        passwordDialog.show();
        passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
            @Override

            public void onDismiss(String password) {
                if (UsefulBits.isEmpty(password)) {
                    UsefulBits.showSnackbar(MainActivity.this, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                    Talk(R.string.security_wrong_code);
                } else {
                    if (password.equals(StaticHelper.getDomoticz(MainActivity.this).getUserCredentials(Domoticz.Authentication.PASSWORD)))
                        return;
                    else {
                        UsefulBits.showSnackbar(MainActivity.this, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                        Talk(R.string.security_wrong_code);
                    }
                }
                FallbackSecurity();
            }

            @Override
            public void onCancel() {
                biometricPrompt.authenticate(promptInfo);
            }
        });
    }

    public void initTalkBack() {
        if (mSharedPrefs.isTalkBackEnabled()) {
            oTalkBackUtil = new TalkBackUtil();
            if (!UsefulBits.isEmpty(mSharedPrefs.getDisplayLanguage())) {
                oTalkBackUtil.Init(this, new Locale(mSharedPrefs.getDisplayLanguage()), status -> {
                });
            } else {
                oTalkBackUtil.Init(this, status -> {
                });
            }
        }
    }

    public void Talk(String message) {
        if (mSharedPrefs.isTalkBackEnabled() && oTalkBackUtil != null)
            oTalkBackUtil.Talk(message);
    }

    public void Talk(int message) {
        Talk(this.getString(message));
    }

    public void initScreen() {
        if (mSharedPrefs.isWelcomeWizardSuccess()) {
            ShowLoading();
            appRate();
            initTalkBack();
            applyLanguage();

            startAuthAndConfig();
            if (!fromSettings && mSharedPrefs.isStartupSecurityEnabled()) {
                biometricPrompt.authenticate(promptInfo);
            }
            drawNavigationMenu(null);
        } else {
            Intent welcomeWizard = new Intent(this, OnboardingActivity.class);
            startActivityForResult(welcomeWizard, iWelcomeResultCode);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
    }

    private boolean localNetworkStartPending = false;
    private boolean localNetworkLookupRunning = false;
    private Boolean localNetworkWasUsable = null;
    private static final String STATE_LOCAL_NETWORK_PENDING = "localNetworkStartPending";

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        // askedThisSession means the request was actually made, so a sheet (and its result) is on its way
        outState.putBoolean(STATE_LOCAL_NETWORK_PENDING, localNetworkStartPending && LocalNetwork.askedThisSession);
    }

    /** On Android 17+ a LAN server needs the local network permission before the first request. */
    private void startAuthAndConfig() {
        localNetworkWasUsable = nl.hnogames.domoticz.permissions.PermissionGate.isUsable(this, Feature.LOCAL_NETWORK);
        if (localNetworkStartPending) {
            // Recreated while the permission flow is running: its result listener starts the load, once.
            // If the flow is gone (nothing in flight) fall through and load, pending must never hang.
            if (!localNetworkWasUsable && !permissionManager.isIdle())
                return;
            localNetworkStartPending = false;
        }
        if (Build.VERSION.SDK_INT < 37 || localNetworkWasUsable || LocalNetwork.askedThisSession) {
            GetDomoticzAuthAndConfig();
            return;
        }
        localNetworkStartPending = true;
        localNetworkLookupRunning = true;
        // A lookup that times out counts as "not needed": the load proceeds without a prompt. The worker still
        // caches the late answer, so if the host turns out to be local, onResume's check asks then.
        LocalNetwork.usesLocalNetworkAsync(StaticHelper.getServerUtil(this).getActiveServer(), needed -> {
            localNetworkLookupRunning = false;
            if (isFinishing() || isDestroyed())
                return;
            if (needed && !LocalNetwork.askedThisSession) {
                LocalNetwork.askedThisSession = true;
                permissionManager.request(Feature.LOCAL_NETWORK);
            } else {
                localNetworkStartPending = false;
                GetDomoticzAuthAndConfig();
            }
        });
    }

    /** The local network permission became usable after the first requests may have failed: load again. */
    private void onLocalNetworkUsable() {
        if (Boolean.TRUE.equals(localNetworkWasUsable))
            return;
        localNetworkWasUsable = true;
        if (!mSharedPrefs.isWelcomeWizardSuccess())
            return;
        configException = null;
        mConfigInfo = null;
        // A shortcut launch keeps its target fragment: FinishedGettingConfig/the error path do not add a
        // fragment when fromShortcut, so showing Loading here would never be replaced. The fragment was
        // created before the grant and is stuck in its failed state, so create it again.
        if (!recreateShortcutFragment())
            ShowLoading();
        GetDomoticzAuthAndConfig();
    }

    /** Shortcut launch: recreate the target fragment (made before the grant). False when not a shortcut launch. */
    private boolean recreateShortcutFragment() {
        if (!fromShortcut)
            return false;
        if (latestFragment != null)
            changeFragment(latestFragment.getClass().getName(), false);
        return true;
    }

    private void showPausedNotice() {
        if (frameLayout == null)
            return;
        // Post: the drawer and the fragment transaction have to be done, or the snackbar is detached again
        frameLayout.post(() -> {
            if (isFinishing() || isDestroyed())
                return;
            // Consume only now, so a notice that could not be shown is kept for the next screen
            String pausedNotice = nl.hnogames.domoticz.permissions.PermissionReconciler.consumePausedNotice(this);
            if (pausedNotice == null)
                return;
            Snackbar.make(frameLayout, pausedNotice, Snackbar.LENGTH_LONG)
                    .setAction(R.string.perm_fix, v -> startActivity(new Intent(this, nl.hnogames.domoticz.permissions.PermissionsSettingsActivity.class)))
                    .show();
        });
    }

    private void GetDomoticzAuthAndConfig() {
        // Refresh login token
        StaticHelper.getDomoticz(MainActivity.this, true).checkLogin(new LoginReceiver() {
            @Override
            public void OnReceive(LoginInfo logInfo) {
                StaticHelper.getDomoticz(MainActivity.this).getUserAuthenticationRights(new LoginReceiver() {
                    @Override
                    public void OnReceive(LoginInfo mLoginInfo) {
                        GetServerConfig(mLoginInfo);
                    }

                    @Override
                    public void onError(Exception error) {
                        configException = error;
                        addFragment(true);
                        showPausedNotice();
                    }
                });
            }

            @Override
            public void onError(Exception error) {
                configException = error;
                addFragment(true);
                showPausedNotice();
            }
        });
    }

    private void FinishedGettingConfig() {
        drawNavigationMenu(mConfigInfo);
        if (!fromShortcut)
            addFragment(false);
        else
            fromShortcut = false; // shortcut consumed: later reloads (server switch) behave normally
        showPausedNotice();
        setupMobileDevice();
        setScheduledTasks();

        // Ensure widgets reflect the newly loaded server/config selection and latest state
        try {
            WidgetUpdateHelper.requestImmediateReload(this);
        } catch (Exception e) {
            Log.w(TAG, "Failed requesting widget reload in FinishedGettingConfig", e);
        }
    }

    private void GetServerConfig(LoginInfo mLoginInfo) {
        SerializableManager.readSerializedObject(MainActivity.this, "ConfigInfo", ConfigInfo.class, settings -> {
            if (settings != null) {
                if (MainActivity.this.mConfigInfo == null || !MainActivity.this.mConfigInfo.toString().equals(settings.toString())) {
                    MainActivity.this.mConfigInfo = settings;
                    FinishedGettingConfig();
                }
            } else {
                UsefulBits.getServerConfigForActiveServer(MainActivity.this, mLoginInfo, new ConfigReceiver() {
                    @Override
                    public void onReceiveConfig(ConfigInfo settings) {
                        if (MainActivity.this.mConfigInfo == null || settings == null || !MainActivity.this.mConfigInfo.toString().equals(settings.toString())) {
                            MainActivity.this.mConfigInfo = settings;
                            SerializableManager.saveSerializable(MainActivity.this, settings, "ConfigInfo");
                            FinishedGettingConfig();
                        }
                    }

                    @Override
                    public void onError(Exception error) {
                        configException = error;
                        if (!fromShortcut)
                            addFragment(true);
                        showPausedNotice();
                    }
                }, mConfigInfo);
            }
        });
    }

    public void ShowLoading() {
        changeFragment("nl.hnogames.domoticz.fragments.Loading", false);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (data != null && resultCode == RESULT_OK) {
            switch (requestCode) {
                case iWelcomeResultCode:
                    Bundle res = data.getExtras();
                    if (res != null && !res.getBoolean("RESULT", false))
                        this.finish();
                    else
                        this.recreate();
                    SerializableManager.cleanAllSerializableObjects(this);
                    break;
                case iSettingsResultCode:
                    fromSettings = true;
                    this.recreate();
                    SerializableManager.cleanAllSerializableObjects(this);
                    break;
                case iQRResultCode:
                    String QR_ID = data.getStringExtra("QRCODE");
                    if (mSharedPrefs.isQRCodeEnabled()) {
                        ArrayList<QRCodeInfo> qrList = mSharedPrefs.getQRCodeList();
                        QRCodeInfo foundQRCode = null;
                        Log.i(TAG, "QR Code ID Found: " + QR_ID);

                        if (qrList != null && qrList.size() > 0) {
                            for (QRCodeInfo n : qrList) {
                                if (n.getId().equals(QR_ID))
                                    foundQRCode = n;
                            }
                        }

                        if (foundQRCode != null && foundQRCode.isEnabled()) {
                            handleSwitch(foundQRCode.getSwitchIdx(), foundQRCode.getSwitchPassword(), -1, foundQRCode.getValue(), foundQRCode.isSceneOrGroup());
                            Toast.makeText(MainActivity.this, getString(R.string.qrcode) + " " + foundQRCode.getName(), Toast.LENGTH_SHORT).show();
                        } else {
                            if (foundQRCode == null)
                                Toast.makeText(MainActivity.this, getString(R.string.qrcode_new_found), Toast.LENGTH_SHORT).show();
                            else
                                Toast.makeText(MainActivity.this, getString(R.string.qr_code_disabled), Toast.LENGTH_SHORT).show();
                        }
                    }
                    break;
            }
        } else if (resultCode == 789) {
            //reload settings
            startActivityForResult(new Intent(this, SettingsActivity.class), iSettingsResultCode);
            SerializableManager.cleanAllSerializableObjects(this);
        } else {
            switch (requestCode) {
                case iWelcomeResultCode:
                    this.finish();
                    break;
            }
        }

        super.onActivityResult(requestCode, resultCode, data);
    }

    private void handleSwitch(final int idx, final String password, final int inputJSONAction, final String value, final boolean isSceneOrGroup) {
        StaticHelper.getDomoticz(MainActivity.this).getDevice(new DevicesReceiver() {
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
                    if (inputJSONAction < 0) {
                        if (mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.BLINDS ||
                                mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.BLINDSTOP ||
                                mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.BLINDPERCENTAGE ||
                                mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP) {
                            if (!mDevicesInfo.getStatusBoolean()) {
                                jsonAction = DomoticzValues.Device.Switch.Action.OFF;
                                if (!UsefulBits.isEmpty(value)) {
                                    jsonAction = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL;
                                    jsonValue = 0;
                                }
                            } else {
                                jsonAction = DomoticzValues.Device.Switch.Action.ON;
                                if (!UsefulBits.isEmpty(value)) {
                                    jsonAction = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL;
                                    jsonValue = getSelectorValue(mDevicesInfo, value);
                                }
                            }
                        } else {
                            if (!mDevicesInfo.getStatusBoolean()) {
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
                                }
                            }
                        }
                    } else {
                        if (mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.BLINDS ||
                                mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.BLINDSTOP ||
                                mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.BLINDPERCENTAGE ||
                                mDevicesInfo.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP) {
                            if (inputJSONAction == 1) {
                                jsonAction = DomoticzValues.Device.Switch.Action.OFF;
                                if (!UsefulBits.isEmpty(value)) {
                                    jsonAction = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL;
                                    jsonValue = 0;
                                }
                            } else {
                                jsonAction = DomoticzValues.Device.Switch.Action.ON;
                                if (!UsefulBits.isEmpty(value)) {
                                    jsonAction = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL;
                                    jsonValue = getSelectorValue(mDevicesInfo, value);
                                }
                            }
                        } else {
                            if (inputJSONAction == 1) {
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
                                }
                            }
                        }
                    }

                    switch (mDevicesInfo.getSwitchTypeVal()) {
                        case DomoticzValues.Device.Type.Value.PUSH_ON_BUTTON:
                            jsonAction = DomoticzValues.Device.Switch.Action.ON;
                            break;
                        case DomoticzValues.Device.Type.Value.PUSH_OFF_BUTTON:
                            jsonAction = DomoticzValues.Device.Switch.Action.OFF;
                            break;
                    }
                } else {
                    jsonUrl = DomoticzValues.Json.Url.Set.SCENES;
                    if (inputJSONAction < 0) {
                        if (!mDevicesInfo.getStatusBoolean()) {
                            jsonAction = DomoticzValues.Scene.Action.ON;
                        } else
                            jsonAction = DomoticzValues.Scene.Action.OFF;
                    } else {
                        if (inputJSONAction == 1) {
                            jsonAction = DomoticzValues.Scene.Action.ON;
                        } else
                            jsonAction = DomoticzValues.Scene.Action.OFF;
                    }

                    if (mDevicesInfo.getType().equals(DomoticzValues.Scene.Type.SCENE))
                        jsonAction = DomoticzValues.Scene.Action.ON;
                }

                StaticHelper.getDomoticz(MainActivity.this).setAction(idx, jsonUrl, jsonAction, jsonValue, password, new setCommandReceiver() {
                    @Override
                    public void onReceiveResult(String result) {
                        Log.d(TAG, result);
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


    public void refreshFragment() {
        Fragment f = latestFragment;
        if (f instanceof DomoticzRecyclerFragment) {
            ((DomoticzRecyclerFragment) f).refreshFragment();
        } else if (f instanceof DomoticzCardFragment)
            ((DomoticzCardFragment) f).refreshFragment();
        else if (f instanceof DomoticzDashboardFragment)
            ((DomoticzDashboardFragment) f).refreshFragment();
        else if (f instanceof RefreshFragment)
            ((RefreshFragment) f).RefreshFragment();
    }


    public void removeFragmentStack(String fragment) {
        if (stackFragments != null) {
            stackFragments.remove(fragment);
        }
    }


    public void clearFragmentStack() {
        if (stackFragments != null) {
            stackFragments.clear();
        }
    }


    public void addFragmentStack(String fragment) {
        if (fragment.equals(mSharedPrefs.getStartupScreenFragment())) {
            stackFragments = new ArrayList<>();
            stackFragments.add(fragment);
        } else {
            if (stackFragments == null)
                stackFragments = new ArrayList<>();

            if (!stackFragments.contains(fragment)) {
                if (stackFragments.size() > 1)
                    stackFragments.remove(stackFragments.size() - 1);
                stackFragments.add(fragment);
            }
        }
    }

    private void setScreenAlwaysOn() {
        if (mSharedPrefs.getAlwaysOn())
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override

    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        Fragment f = latestFragment;
        if ((f instanceof DomoticzDashboardFragment)) {
            ((DomoticzDashboardFragment) f).setGridViewLayout();
        } else if (f instanceof DomoticzRecyclerFragment) {
            ((DomoticzRecyclerFragment) f).setGridViewLayout();
        }
    }


    public void changeFragment(String fragment, boolean keepInStack) {
        try {
            FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
            latestFragment = Fragment.instantiate(MainActivity.this, fragment);
            tx.replace(R.id.main, latestFragment);
            tx.commitAllowingStateLoss();
            com.google.android.material.appbar.AppBarLayout appBar = findViewById(R.id.appBar);
            if (appBar != null)
                appBar.setExpanded(true, false);
            if (keepInStack)
                addFragmentStack(fragment);
            saveScreenToAnalytics(fragment);
            invalidateOptionsMenu();
        } catch (Exception e) {
            Log.e("Fragment", e.getMessage());
        }
    }

    private void addFragment(boolean exception) {
        if (!exception) {
            if (!isFinishing()) {
                changeFragment(mSharedPrefs.getStartupScreenFragment(), true);
            }
        } else {
            changeFragment("nl.hnogames.domoticz.fragments.Error", false);
        }
    }

    private void saveScreenToAnalytics(String screen) {
        try {
            AppController application = (AppController) getApplication();
            Tracker mTracker = application.getDefaultTracker();
            mTracker.setScreenName(screen);
            mTracker.send(new HitBuilders.ScreenViewBuilder().build());
        } catch (Exception ignored) {
        }
    }

    private void setupAutoRefresh() {
        if (mSharedPrefs.getAutoRefresh() && autoRefreshTimer == null) {
            long refreshPeriodMs = mSharedPrefs.getAutoRefreshTimer() * 1000L;
            if (refreshPeriodMs <= 0L) {
                refreshPeriodMs = 5000L;
            }
            autoRefreshTimer = new Timer("autorefresh", true);
            autoRefreshTimer.scheduleAtFixedRate(new TimerTask() {
                @Override

                public void run() {
                    runOnUiThread(() -> autoRefreshFragment());
                }
            }, 0, refreshPeriodMs);
        }
    }

    private void autoRefreshFragment() {
        Fragment f = latestFragment;
        if (f instanceof DomoticzRecyclerFragment) {
            ((DomoticzRecyclerFragment) f).isAutoRefresh = true;
            ((DomoticzRecyclerFragment) f).refreshFragment();
            ((DomoticzRecyclerFragment) f).isAutoRefresh = false;
        } else if (f instanceof DomoticzCardFragment) {
            ((DomoticzCardFragment) f).isAutoRefresh = true;
            ((DomoticzCardFragment) f).refreshFragment();
            ((DomoticzCardFragment) f).isAutoRefresh = false;
        } else if (f instanceof DomoticzDashboardFragment) {
            ((DomoticzDashboardFragment) f).isAutoRefresh = true;
            ((DomoticzDashboardFragment) f).refreshFragment();
            ((DomoticzDashboardFragment) f).isAutoRefresh = false;
        } else if (f instanceof RefreshFragment) {
            ((RefreshFragment) f).RefreshFragment();
        }
    }

    private void applyLanguage() {
        if (!UsefulBits.isEmpty(mSharedPrefs.getDisplayLanguage())) {
            // User has set a language in settings
            UsefulBits.setDisplayLanguage(this, mSharedPrefs.getDisplayLanguage());
        }
    }

    private void setupMobileDevice() {
        if (mSharedPrefs.hasFirebaseConfig())
            GetFirebaseToken();
    }

    private void GetFirebaseToken() {
        if (!FirebaseConfigHelper.initializeFirebase(this, mSharedPrefs)) {
            Log.w(TAG, "Firebase is not initialized; skipping token refresh");
            return;
        }

        FirebaseConfigHelper.getFirebaseToken(this, new FirebaseConfigHelper.TestCallback() {
            @Override
            public void onSuccess(String token) {
                Log.d("Firebase id login", "Refreshed token: " + token);
                GCMUtils.sendRegistrationIdToBackend(MainActivity.this, token);
            }

            @Override
            public void onError(String error) {
                Log.w(TAG, "getFirebaseToken failed: " + error);
            }
        });
    }

    private void appRate() {
        if (!BuildConfig.DEBUG) {
            AppRate.with(this)
                    .setInstallDays(0) // default 10, 0 means install day.
                    .setLaunchTimes(3) // default 10
                    .setRemindInterval(2) // default 1
                    .monitor();

            // Show a dialog if meets conditions
            AppRate.showRateDialogIfMeetsConditions(this);
        }
    }


    public void drawNavigationMenu(final ConfigInfo mConfig) {
        ConfigInfo config = mConfig;
        List<String> allUsers = new ArrayList<>();

        if (config == null)
            config = StaticHelper.getServerUtil(this).getActiveServer().getConfigInfo(this);

        ProfileDrawerItem loggedinAccount = new ProfileDrawerItem()
                .withName("Logged in")
                .withEmail(StaticHelper.getDomoticz(MainActivity.this).getUserCredentials(Domoticz.Authentication.USERNAME))
                .withIcon(R.mipmap.ic_launcher);
        allUsers.add(StaticHelper.getDomoticz(MainActivity.this).getUserCredentials(Domoticz.Authentication.USERNAME));

        TypedValue typedValue = new TypedValue();
        Resources.Theme theme = getTheme();
        theme.resolveAttribute(R.attr.graphTextColor, typedValue, true);

        // Create the AccountHeader
        final ConfigInfo finalConfig = config;
        AccountHeader headerResult = accountHeader = new AccountHeaderBuilder()
                .withActivity(this)
                .addProfiles(loggedinAccount)
                .withTextColor(typedValue.data)
                .withOnlyMainProfileImageVisible(true)
                .withOnAccountHeaderListener((view, profile, current) -> {
                    if (!current) {
                        if (!EntitlementRepository.isPremium()) {
                            if (frameLayout != null) {
                                Snackbar.make(frameLayout, getString(R.string.category_account) + " " + getString(R.string.premium_feature), Snackbar.LENGTH_LONG)
                                        .setAction(R.string.upgrade, view1 -> UsefulBits.openPremiumAppStore(MainActivity.this, premium -> recreate()))
                                        .show();
                            }
                            return false;
                        } else {
                            PasswordDialog passwordDialog = new PasswordDialog(MainActivity.this, null);
                            passwordDialog.show();
                            passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
                                @Override
                                public void onDismiss(String password) {
                                    if (UsefulBits.isEmpty(password)) {
                                        UsefulBits.showSnackbar(MainActivity.this, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                                        Talk(R.string.security_wrong_code);
                                        drawNavigationMenu(finalConfig);
                                    } else {
                                        for (UserInfo user : finalConfig.getUsers()) {
                                            if (user.getUsername().equals(profile.getEmail().getText())) {
                                                String md5Pass = UsefulBits.getMd5String(password);
                                                if (md5Pass.equals(user.getPassword())) {
                                                    StaticHelper.getDomoticz(MainActivity.this).LogOff();
                                                    StaticHelper.getDomoticz(MainActivity.this).setUserCredentials(user.getUsername(), password);
                                                    initScreen();
                                                } else {
                                                    UsefulBits.showSnackbar(MainActivity.this, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                                                    drawNavigationMenu(finalConfig);
                                                }
                                            }
                                        }
                                    }
                                }

                                @Override
                                public void onCancel() {
                                }
                            });
                        }

                        drawNavigationMenu(finalConfig);
                    }
                    return false;
                })
                .build();

        if (config != null && config.getUsers() != null) {
            for (UserInfo user : config.getUsers()) {
                if (!allUsers.contains(user.getUsername())) {
                    ProfileDrawerItem profile = new ProfileDrawerItem().withName(user.getRightsValue(this)
                            ).withEmail(user.getUsername())
                            .withIcon(nl.hnogames.domoticzapi.R.drawable.users)
                            .withEnabled(user.isEnabled());
                    allUsers.add(user.getUsername());
                    headerResult.addProfiles(profile);
                }
            }
        }
        drawer = new DrawerBuilder()
                .withActivity(this)
                .withActionBarDrawerToggle(true)
                .withAccountHeader(headerResult)
                .withToolbar(toolbar)
                .withSelectedItem(-1)
                .withDrawerItems(getDrawerItems())
                .withOnDrawerItemClickListener((view, position, drawerItem) -> {
                    if (drawerItem != null) {
                        if (searchViewAction != null) {
                            searchViewAction.setQuery("", false);
                            searchViewAction.clearFocus();
                        }
                        if (drawerItem.getTag() != null && String.valueOf(drawerItem.getTag()).equals("Settings")) {
                            OpenSettings();
                        } else if (drawerItem.getTag() != null) {
                            changeFragment(String.valueOf(drawerItem.getTag()), true);
                            stopCameraTimer();
                            invalidateOptionsMenu();
                        }
                    }
                    return false;
                })
                .build();
        drawer.addStickyFooterItem(createSecondaryDrawerItem(this.getString(R.string.action_settings), "gmd_settings", "Settings"));
        applyDrawerInsets();
    }

    public void OpenSettings() {
        stopCameraTimer();
        startActivityForResult(new Intent(MainActivity.this, SettingsActivity.class), iSettingsResultCode);
    }

    private List<IDrawerItem> getDrawerItems() {
        List<IDrawerItem> drawerItems = new ArrayList<>();
        if (mConfigInfo == null)
            return drawerItems;

        String[] drawerActions = mSharedPrefs.getNavigationActions();
        String[] fragments = mSharedPrefs.getNavigationFragments();
        String[] ICONS = mSharedPrefs.getNavigationIcons();

        UserInfo user = null;
        try {
            if (mConfigInfo != null && mConfigInfo.getUsers() != null) {
                for (UserInfo u : mConfigInfo.getUsers()) {
                    if (u.getUsername().equals(StaticHelper.getDomoticz(MainActivity.this).getUserCredentials(Domoticz.Authentication.USERNAME)))
                        user = u;
                }
            }
        } catch (Exception ignored) {
        }

        // Groups are separated by dividers, but only between groups that actually have items
        List<List<IDrawerItem>> groups = new ArrayList<>();

        List<IDrawerItem> group = new ArrayList<>();
        for (int i = 0; i < drawerActions.length; i++)
            if (fragments[i].contains("fragments.Dashboard") ||
                    (fragments[i].contains("fragments.Switch") && (mConfigInfo != null && mConfigInfo.isEnableTabLights())) ||
                    (fragments[i].contains("fragments.Scene") && (mConfigInfo != null && mConfigInfo.isEnableTabScenes())))
                group.add(createPrimaryDrawerItem(drawerActions[i], ICONS[i], fragments[i]));
        groups.add(group);

        group = new ArrayList<>();
        for (int i = 0; i < drawerActions.length; i++)
            if ((fragments[i].contains("fragments.Temperature") && (mConfigInfo != null && mConfigInfo.isEnableTabTemp())) ||
                    (fragments[i].contains("fragments.Weather") && (mConfigInfo != null && mConfigInfo.isEnableTabWeather())))
                group.add(createPrimaryDrawerItem(drawerActions[i], ICONS[i], fragments[i]));
        groups.add(group);

        group = new ArrayList<>();
        for (int i = 0; i < drawerActions.length; i++) {
            if ((fragments[i].contains("fragments.Plans")) ||
                    (fragments[i].contains("fragments.Utilities") && (mConfigInfo != null && mConfigInfo.isEnableTabUtility())))
                group.add(createPrimaryDrawerItem(drawerActions[i], ICONS[i], fragments[i]));
        }
        groups.add(group);

        group = new ArrayList<>();
        try {
            if (user != null && user.getRights() >= 2) {
                for (int i = 0; i < drawerActions.length; i++) {
                    if (fragments[i].contains("fragments.Camera"))
                        group.add(createPrimaryDrawerItem(drawerActions[i], ICONS[i], fragments[i]));
                }
            }
        } catch (Exception ex) {
        }
        groups.add(group);

        for (List<IDrawerItem> g : groups) {
            if (g.isEmpty())
                continue;
            if (!drawerItems.isEmpty())
                drawerItems.add(new DividerDrawerItem());
            drawerItems.addAll(g);
        }
        return drawerItems;
    }

    private SecondaryDrawerItem createSecondaryDrawerItem(String title, String icon, String fragmentID) {
        SecondaryDrawerItem item = new SecondaryDrawerItem();
        item.withName(title)
                .withIcon(GoogleMaterial.Icon.valueOf(icon))
                .withTag(fragmentID);
        return item;
    }

    private PrimaryDrawerItem createPrimaryDrawerItem(String title, String icon, String fragmentID) {
        PrimaryDrawerItem item = new PrimaryDrawerItem();
        item.withName(title)
                .withIcon(GoogleMaterial.Icon.valueOf(icon))
                .withTag(fragmentID);
        return item;
    }

    @Override

    public boolean onCreateOptionsMenu(Menu menu) {
        Fragment f = latestFragment;

        MenuItem speechMenuItem;
        if ((f instanceof nl.hnogames.domoticz.fragments.Error)) {
            getMenuInflater().inflate(R.menu.menu_error, menu);
        } else if ((f instanceof Cameras)) {
            if (cameraRefreshTimer != null)
                getMenuInflater().inflate(R.menu.menu_camera_pause, menu);
            else
                getMenuInflater().inflate(R.menu.menu_camera, menu);
        } else if ((f instanceof DomoticzDashboardFragment) || (f instanceof DomoticzRecyclerFragment) || (f instanceof RefreshFragment)) {
            if ((f instanceof Temperature))
                getMenuInflater().inflate(R.menu.menu_temperature, menu);
            else
                getMenuInflater().inflate(R.menu.menu_main, menu);

            MenuItem searchMenuItem = menu.findItem(R.id.search);
            searchViewAction = (SearchView) MenuItemCompat.getActionView(searchMenuItem);
            searchViewAction.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                @Override

                public boolean onQueryTextSubmit(String query) {
                    return false;
                }

                @Override

                public boolean onQueryTextChange(String newText) {
                    Fragment n = latestFragment;
                    if (n instanceof DomoticzDashboardFragment) {
                        ((DomoticzDashboardFragment) n).Filter(newText);
                    } else if (n instanceof DomoticzRecyclerFragment) {
                        ((DomoticzRecyclerFragment) n).Filter(newText);
                    } else if (n instanceof RefreshFragment) {
                        ((RefreshFragment) n).Filter(newText);
                    }
                    return false;
                }
            });
        } else {
            getMenuInflater().inflate(R.menu.menu_simple, menu);
        }

        if (mSharedPrefs.isMultiServerEnabled()) {
            //set multi server actionbar item
            MenuItem searchMenuItem = menu.findItem(R.id.action_switch_server);
            if (searchMenuItem != null && StaticHelper.getServerUtil(this) != null && StaticHelper.getServerUtil(this).getEnabledServerList() != null && StaticHelper.getServerUtil(this).getEnabledServerList().size() > 1) {
                searchMenuItem.setVisible(true);
            } else if (searchMenuItem != null)
                searchMenuItem.setVisible(false);
        }

        if (mSharedPrefs.isQRCodeEnabled()) {
            MenuItem searchMenuItem = menu.findItem(R.id.action_scan_qrcode);
            if (searchMenuItem != null && mSharedPrefs != null && mSharedPrefs.getQRCodeList() != null && mSharedPrefs.getQRCodeList().size() > 0) {
                searchMenuItem.setVisible(true);
            } else if (searchMenuItem != null)
                searchMenuItem.setVisible(false);
        }

        if (mSharedPrefs.isSpeechEnabled()) {
            speechMenuItem = menu.findItem(R.id.action_speech);
            if (speechMenuItem != null && mSharedPrefs != null && mSharedPrefs.getSpeechList() != null && mSharedPrefs.getSpeechList().size() > 0) {
                speechMenuItem.setVisible(true);
            } else if (speechMenuItem != null)
                speechMenuItem.setVisible(false);
        }

        return super.onCreateOptionsMenu(menu);
    }

    @SuppressWarnings("SimplifiableIfStatement")
    @Override

    public boolean onOptionsItemSelected(MenuItem item) {
        try {
            int itemId = item.getItemId();
            if (itemId == R.id.action_refresh) {
                refreshFragment();
                return true;
            } else if (itemId == R.id.action_speech) {
                    if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                        Toast.makeText(this, R.string.speech_not_available, Toast.LENGTH_SHORT).show();
                        return true;
                    }
                    if (speechRecognizer == null)
                        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
                    if (recognitionProgressView == null)
                        recognitionProgressView = findViewById(R.id.recognition_view);
                    if (recognitionListener == null) {
                        recognitionListener = new RecognitionListenerAdapter() {
                            @Override
                            public void onResults(Bundle results) {
                                showSpeechResults(results);
                                stopRecognition();
                            }

                            @Override
                            public void onError(int error) {
                                // stopRecognition() clears the flag first, so errors fired by cancel()/destroy() are ignored
                                if (!listeningSpeechRecognition)
                                    return;
                                stopRecognition();
                                if (error == SpeechRecognizer.ERROR_NO_MATCH
                                        || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                                        || error == SpeechRecognizer.ERROR_NETWORK
                                        || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT)
                                    Toast.makeText(MainActivity.this, R.string.speech_no_result, Toast.LENGTH_SHORT).show();
                            }
                        };
                    }
                    int[] colors = {
                            ContextCompat.getColor(this, R.color.material_amber_600),
                            ContextCompat.getColor(this, R.color.material_blue_600),
                            ContextCompat.getColor(this, R.color.material_deep_purple_600),
                            ContextCompat.getColor(this, R.color.material_green_600),
                            ContextCompat.getColor(this, R.color.material_orange_600)
                    };
                    recognitionProgressView.setColors(colors);
                    recognitionProgressView.setSpeechRecognizer(speechRecognizer);
                    recognitionProgressView.setRecognitionListener(recognitionListener);
                    recognitionProgressView.postDelayed(() -> startRecognition(), 50);

                return true;
            } else if (itemId == R.id.action_camera_play) {
                    if (cameraRefreshTimer == null) {
                        cameraRefreshTimer = new Timer("camera", true);
                        cameraRefreshTimer.scheduleAtFixedRate(new TimerTask() {
                            @Override
                            public void run() {
                                runOnUiThread(() -> {
                                    //call refresh fragment
                                    Fragment f = latestFragment;
                                    if (f instanceof Cameras) {
                                        ((Cameras) f).refreshFragment();
                                    } else {
                                        //we're not at the camera fragment? stop timer!
                                        stopCameraTimer();
                                        invalidateOptionsMenu();
                                    }
                                });
                            }
                        }, 0, 10000);//schedule in 10 seconds
                    }
                invalidateOptionsMenu();//set pause button
                return true;
            } else if (itemId == R.id.action_scan_qrcode) {
                    if (PermissionGate.isUsable(this, Feature.QR_SCAN))
                        startQrScanner();
                    else
                        permissionManager.request(Feature.QR_SCAN);
                return true;
            } else if (itemId == R.id.action_camera_pause) {
                stopCameraTimer();
                invalidateOptionsMenu();//set pause button
                return true;
            } else if (itemId == R.id.action_sort) {
                    SortDialog infoDialog = (latestFragment instanceof Logs) ?
                            new SortDialog(
                                    this,
                                    R.layout.dialog_switch_logs,
                                    new String[]{getString(R.string.filter_all), getString(R.string.filter_normal), getString(R.string.filter_status), getString(R.string.filter_error)}) :
                            new SortDialog(
                                    this,
                                    R.layout.dialog_switch_logs, null);
                    infoDialog.onDismissListener(selectedSort -> {
                        Log.i(TAG, "Sorting: " + selectedSort);
                        Fragment f = latestFragment;
                        if (f instanceof DomoticzRecyclerFragment) {
                            ((DomoticzRecyclerFragment) f).sortFragment(selectedSort);
                        } else if (f instanceof DomoticzDashboardFragment) {
                            ((DomoticzDashboardFragment) f).sortFragment(selectedSort);
                        } else if (f instanceof RefreshFragment) {
                            ((RefreshFragment) f).sortFragment(selectedSort);
                        }
                    });
                infoDialog.show();
                return true;
            } else if (itemId == R.id.action_switch_server) {
                showServerDialog();
                return true;
            } else if (itemId == R.id.action_graph) {
                Intent tempGraphs = new Intent(this, TempGraphsActivity.class);
                startActivity(tempGraphs);
                return true;
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }
        return super.onOptionsItemSelected(item);
    }

    private void playRecognitionAnimation() {
        (findViewById(R.id.main)).setVisibility(View.GONE);
        recognitionProgressView.setVisibility(View.VISIBLE);
        recognitionProgressView.play();
    }

    private void stopRecognitionAnimation() {
        (findViewById(R.id.main)).setVisibility(View.VISIBLE);
        recognitionProgressView.setVisibility(View.GONE);
        recognitionProgressView.stop();
    }


    private void showSpeechResults(Bundle results) {
        ArrayList<String> matches = results
                .getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (matches == null)
            return;
        int jsonAction = -1;
        String actionFound = "Toggle";
        String SPEECH_ID = matches.get(0).toLowerCase().trim();
        if (mSharedPrefs.isSpeechEnabled()) {
            ArrayList<SpeechInfo> qrList = mSharedPrefs.getSpeechList();
            SpeechInfo foundSPEECH = null;
            if (qrList != null && qrList.size() > 0) {
                for (SpeechInfo n : qrList) {
                    if (n.getId().equals(SPEECH_ID))
                        foundSPEECH = n;
                }
            }
            if (foundSPEECH == null) {
                if (SPEECH_ID.endsWith(getString(R.string.button_state_off).toLowerCase())) {
                    actionFound = getString(R.string.button_state_off);
                    SPEECH_ID = SPEECH_ID.replace(getString(R.string.button_state_off).toLowerCase(), "").trim();
                    jsonAction = 0;
                } else if (SPEECH_ID.endsWith(getString(R.string.button_state_on).toLowerCase())) {
                    actionFound = getString(R.string.button_state_on);
                    SPEECH_ID = SPEECH_ID.replace(getString(R.string.button_state_on).toLowerCase(), "").trim();
                    jsonAction = 1;
                }

                if (qrList != null && qrList.size() > 0) {
                    for (SpeechInfo n : qrList) {
                        if (n.getId().equals(SPEECH_ID))
                            foundSPEECH = n;
                    }
                }
            }

            if (foundSPEECH != null && foundSPEECH.isEnabled()) {
                handleSwitch(foundSPEECH.getSwitchIdx(), foundSPEECH.getSwitchPassword(), jsonAction, foundSPEECH.getValue(), foundSPEECH.isSceneOrGroup());
                Toast.makeText(MainActivity.this, getString(R.string.Speech) + ": " + SPEECH_ID + " - " + actionFound, Toast.LENGTH_SHORT).show();
            } else {
                if (foundSPEECH == null)
                    Toast.makeText(MainActivity.this, getString(R.string.Speech_found) + ": " + SPEECH_ID, Toast.LENGTH_SHORT).show();
                else
                    Toast.makeText(MainActivity.this, getString(R.string.Speech_disabled) + ": " + SPEECH_ID, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void startRecognition() {
        if (PermissionGate.isUsable(this, Feature.SPEECH)) {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());

            speechRecognizer.startListening(intent);
            listeningSpeechRecognition = true;
            playRecognitionAnimation();
        } else {
            permissionManager.request(Feature.SPEECH);
        }
    }

    private void stopRecognition() {
        listeningSpeechRecognition = false;
        if (speechRecognizer != null) {
            speechRecognizer.stopListening();
            speechRecognizer.cancel();
            speechRecognizer.destroy();
            speechRecognizer = null;
        }
        stopRecognitionAnimation();
        listeningSpeechRecognition = false;
    }

    public void showServerDialog() {
        int count = 0;
        int selectionId = -1;

        for (ServerInfo s : StaticHelper.getServerUtil(this).getEnabledServerList()) {
            if (StaticHelper.getServerUtil(this).getActiveServer() != null &&
                    StaticHelper.getServerUtil(this).getActiveServer().getServerName().equals(s.getServerName()))
                selectionId = count;
            count++;
        }

        //show dialog with servers
        final java.util.List<CharSequence> serverItems = new java.util.ArrayList<>();
        for (ServerInfo s : StaticHelper.getServerUtil(this).getEnabledServerList())
            serverItems.add(s.getServerName() != null ? s.getServerName() : getString(R.string.unknown));
        DialogFactory.singleChoice(this, getString(R.string.choose_server), serverItems, selectionId,
                getString(R.string.ok), null, which -> {
                    try {
                        CharSequence text = serverItems.get(which);
                        for (ServerInfo s : StaticHelper.getServerUtil(MainActivity.this).getEnabledServerList()) {
                            if (s.getServerName() != null && s.getServerName().contentEquals(text)) {
                                String message = String.format(getString(R.string.switch_to_server), s.getServerName());
                                showSnackbar(message);
                                StaticHelper.getServerUtil(MainActivity.this).setActiveServer(s);
                                StaticHelper.getDomoticz(MainActivity.this).getSessionUtil().clearSessionCookie();

                                fromSettings = true;
                                MainActivity.this.recreate();
                            }
                        }
                    } catch (Exception ex) {
                    }
                });
    }

    /**
     * Starts the scheduled tasks service via GCM Network manager
     * Automatically detects if this has been done before
     */
    private void setScheduledTasks() {
        UsefulBits.setScheduledTasks(this);
    }

    private void showSnackbar(String message) {
        if (frameLayout != null)
            UsefulBits.showSnackbar(this, frameLayout, message, Snackbar.LENGTH_SHORT);
        else
            Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show();
    }

    private void stopCameraTimer() {
        if (cameraRefreshTimer != null) {
            cameraRefreshTimer.cancel();
            cameraRefreshTimer.purge();
            cameraRefreshTimer = null;
        }
    }

    private void stopAutoRefreshTimer() {
        if (autoRefreshTimer != null) {
            autoRefreshTimer.cancel();
            autoRefreshTimer.purge();
            autoRefreshTimer = null;
        }
    }

    @Override
    public void onResume() {
        super.onResume();

        setScreenAlwaysOn();
        if (listeningSpeechRecognition) {
            startRecognition();
        }
        setupAutoRefresh();
        if (localNetworkStartPending && !localNetworkLookupRunning && permissionManager.isIdle()) {
            // Pending with nothing in flight (a result got lost): never stay stuck, load now
            localNetworkStartPending = false;
            localNetworkWasUsable = nl.hnogames.domoticz.permissions.PermissionGate.isUsable(this, Feature.LOCAL_NETWORK);
            if (!fromShortcut)
                ShowLoading();
            GetDomoticzAuthAndConfig();
        }
        if (!localNetworkStartPending) {
            checkLocalNetworkPermission();
            if (localNetworkWasUsable != null) {
                // Track revokes too, so a re-grant reloads. A reload does not pause this activity, so no loop.
                if (nl.hnogames.domoticz.permissions.PermissionGate.isUsable(this, Feature.LOCAL_NETWORK))
                    onLocalNetworkUsable();
                else
                    localNetworkWasUsable = false;
            }
        }
        nl.hnogames.domoticz.permissions.PermissionReconciler.onResume(this);

        // Ensure widgets are reloaded when the app is opened/resumed so they reflect
        // the current server/network selection and latest device states.
        nl.hnogames.domoticz.widgets.WidgetUpdateHelper.requestImmediateReload(this);
    }

    @Override
    public void onDestroy() {
        if (oTalkBackUtil != null) {
            oTalkBackUtil.Stop();
            oTalkBackUtil = null;
        }

        stopCameraTimer();
        stopAutoRefreshTimer();
        super.onDestroy();
    }

    public void clearSearch() {
        if (searchViewAction != null) {
            searchViewAction.setQuery("", false);
            searchViewAction.clearFocus();
            searchViewAction.onActionViewCollapsed();
        }
    }

    @Override

    public void onPause() {
        if (listeningSpeechRecognition) {
            stopRecognition();
        }

        if (oTalkBackUtil != null) {
            oTalkBackUtil.Stop();
            oTalkBackUtil = null;
        }

        stopAutoRefreshTimer();
        super.onPause();
    }

    public void authenticateUser() {
        if (mSharedPrefs.isStartupSecurityEnabled()) {
            biometricPrompt.authenticate(promptInfo);
        }
    }

    @Override
    public void onBackPressed() {
        if (listeningSpeechRecognition) {
            stopRecognition();
        } else {
            //handle the back press :D close the drawer first and if the drawer is closed close the activity
            if (drawer != null && drawer.isDrawerOpen()) {
                drawer.closeDrawer();
            } else {
                if (stackFragments == null || stackFragments.size() <= 1) {
                    MainActivity.super.onBackPressed();
                } else {
                    String currentFragment = stackFragments.get(stackFragments.size() - 1);
                    String previousFragment = stackFragments.get(stackFragments.size() - 2);
                    changeFragment(previousFragment, true);
                    stackFragments.remove(currentFragment);
                }

                stopCameraTimer();
                invalidateOptionsMenu();
            }
        }
    }

    /** A local (LAN) server is configured but the local network permission (Android 17+) is missing. */
    private void checkLocalNetworkPermission() {
        if (LocalNetwork.askedThisSession || !LocalNetwork.isMissing(this))
            return;
        LocalNetwork.askedThisSession = true;
        permissionManager.request(Feature.LOCAL_NETWORK);
    }

    private void startQrScanner() {
        startActivityForResult(new Intent(this, QRCodeCaptureActivity.class), iQRResultCode);
    }

    private void onPermissionResult(Feature feature, boolean granted) {
        if (feature == Feature.LOCAL_NETWORK) {
            if (localNetworkStartPending) {
                localNetworkStartPending = false;
                localNetworkWasUsable = granted;
                if (granted)
                    recreateShortcutFragment(); // before FinishedGettingConfig consumes fromShortcut
                GetDomoticzAuthAndConfig();
            } else if (granted) {
                onLocalNetworkUsable();
            }
            return;
        }
        if (!granted)
            return;
        if (feature == Feature.QR_SCAN)
            startQrScanner();
        else if (feature == Feature.SPEECH)
            startRecognition();
    }
}
