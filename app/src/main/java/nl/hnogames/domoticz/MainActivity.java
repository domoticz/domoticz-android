package nl.hnogames.domoticz;

import nl.hnogames.domoticz.utils.UserSwitchRules;
import java.util.Objects;
import nl.hnogames.domoticz.ui.message.MessageKind;
import kotlin.Unit;
import nl.hnogames.domoticz.ui.connection.ConnectionBar;
import nl.hnogames.domoticz.ui.connection.ConnectionBarModel;
import nl.hnogames.domoticz.ui.connection.ConnectionMonitor;
import nl.hnogames.domoticz.ui.connection.OfflineStart;
import nl.hnogames.domoticz.utils.ListCache;
import nl.hnogames.domoticzapi.Utils.SessionUtil;
import nl.hnogames.domoticzapi.Utils.TwoFactor;
import com.google.gson.reflect.TypeToken;
import nl.hnogames.domoticz.ui.message.AppMessage;
import nl.hnogames.domoticz.ui.message.AppMessages;
import nl.hnogames.domoticz.ui.routines.RoutinesEntry;
import nl.hnogames.domoticz.billing.PremiumChange;
import nl.hnogames.domoticz.routines.StarterKind;
import nl.hnogames.domoticz.ui.routines.KindMasterPrefs;
import nl.hnogames.domoticz.routines.engine.QrStart;
import nl.hnogames.domoticz.routines.engine.RoutineStarts;
import nl.hnogames.domoticz.ui.servers.ServerEditorActivity;
import nl.hnogames.domoticz.ui.servers.ServerListModel;
import nl.hnogames.domoticzapi.Utils.ServerUtil;
import nl.hnogames.domoticz.ui.routines.editor.RoutineEditorActivity;
import nl.hnogames.domoticz.routines.engine.TodaysStarts;
import nl.hnogames.domoticz.app.AppController;
import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.billing.EntitlementRepository;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.StrictMode;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.SearchView;
import androidx.appcompat.widget.Toolbar;
import androidx.biometric.BiometricPrompt;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.core.graphics.Insets;
import androidx.core.view.GravityCompat;
import androidx.core.view.MenuItemCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.google.android.gms.analytics.HitBuilders;
import com.google.android.gms.analytics.Tracker;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.navigation.NavigationView;
import com.google.android.material.snackbar.Snackbar;

import java.lang.reflect.Method;
import androidx.lifecycle.ViewModelProvider;
import nl.hnogames.domoticz.app.MainStateViewModel;
import nl.hnogames.domoticz.fragments.Loading;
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
import nl.hnogames.domoticz.fragments.Cameras;
import nl.hnogames.domoticz.fragments.Logs;
import nl.hnogames.domoticz.fragments.Temperature;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.speech.SpeechEntry;
import nl.hnogames.domoticz.speech.SpeechLaunch;
import nl.hnogames.domoticz.speech.SpeechShortcut;
import nl.hnogames.domoticz.speech.SpeechSheet;
import nl.hnogames.domoticz.speech.VoiceWork;
import nl.hnogames.domoticz.service.WifiReceiverManager;
import nl.hnogames.domoticz.navigation.DrawerAccounts;
import nl.hnogames.domoticz.navigation.DrawerDestinations;
import nl.hnogames.domoticz.navigation.NavCaps;
import nl.hnogames.domoticz.navigation.NavDrawer;
import nl.hnogames.domoticz.navigation.NavEntry;
import nl.hnogames.domoticz.navigation.NavSidePane;
import nl.hnogames.domoticz.navigation.PaneInsets;
import nl.hnogames.domoticz.navigation.ConfigUser;
import nl.hnogames.domoticz.navigation.ContentColumns;
import nl.hnogames.domoticz.interfaces.ContentWidthListener;
import nl.hnogames.domoticz.navigation.ServerRow;
import nl.hnogames.domoticz.navigation.UserClick;
import nl.hnogames.domoticz.navigation.UserRow;
import nl.hnogames.domoticz.ui.routines.StarterAddQr;
import nl.hnogames.domoticz.ui.routines.StarterDisplayText;
import nl.hnogames.domoticz.ui.routines.StarterQr;
import nl.hnogames.domoticz.ui.routines.RoutinesOpenGate;
import nl.hnogames.domoticz.ui.routines.RoutinesActivity;
import nl.hnogames.domoticz.ui.PasswordDialog;
import nl.hnogames.domoticz.ui.graph.CompareArgs;
import nl.hnogames.domoticz.utils.GCMUtils;
import nl.hnogames.domoticz.utils.FirebaseConfigHelper;
import nl.hnogames.domoticz.utils.GeoUtils;
import nl.hnogames.domoticz.utils.InsetsUtil;
import nl.hnogames.domoticz.utils.SerializableManager;
import nl.hnogames.domoticz.utils.SettingsSnapshot;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.TalkBackUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticz.utils.WidgetUtils;
import nl.hnogames.domoticz.ui.servers.ServerSwitcher;
import nl.hnogames.domoticz.widgets.WidgetEntitlement;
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
import nl.hnogames.domoticzapi.Interfaces.LoginReceiver;

public class MainActivity extends AppCompatAssistActivity {
    private PermissionManager permissionManager;
    public static final int ADS_IDX = AdSlot.ADS_IDX;
    public static boolean fromSettings = false;
    private static TalkBackUtil oTalkBackUtil;
    private final int iQRResultCode = 775;
    private final int iWelcomeResultCode = 885;
    private final int iSettingsResultCode = 995;
    private final int iServerEditorResultCode = 996;
    private MainStateViewModel mainState;
    // Page to show after the config loaded, set when the process died while another page was open
    private String restoreFragmentName = null;
    // True when the next recreate must load everything again (settings changed, server switched)
    private boolean fullReload = false;
    private final String TAG = MainActivity.class.getSimpleName();
    public Exception configException;
    public FrameLayout frameLayout;
    private SharedPrefUtil mSharedPrefs;
    private SearchView searchViewAction;
    private CollapsingToolbarLayout toolbarLayout;
    private Toolbar toolbar;
    // Last page title: kept for fragments that set it before the toolbar exists, and for rotation
    private String currentTitle = null;
    private ArrayList<String> stackFragments = new ArrayList<>();
    private Timer cameraRefreshTimer = null;
    private Timer autoRefreshTimer = null;
    private Fragment latestFragment = null;
    private DrawerLayout drawerLayout;
    private ActionBarDrawerToggle drawerToggle;
    private NavDrawer navDrawer;
    /** Set on wide windows, where the navigation stands next to the content and there is no drawer. */
    private NavSidePane sidePane;
    // Config the drawer was last rendered with (users of the active server)
    private ConfigInfo drawerConfig;
    // System bar + cutout insets from the last dispatch (null until the first one arrives)
    private Insets lastBarInsets;
    // Fragment whose own bottom bar already extends under the navigation bar (MainPager, TemperatureMainPager)
    private Fragment bottomBarOwner;
    private boolean fromShortcut = false;
    private ConfigInfo mConfigInfo;
    private BiometricPrompt biometricPrompt;
    private BiometricPrompt.PromptInfo promptInfo;

    public ConfigInfo getConfig() {
        return mConfigInfo;
    }

    /** The premium state this screen was built with. */
    private boolean shownPaused;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        nl.hnogames.domoticz.ui.signin.SignIn.opened(getIntent());
        getSupportFragmentManager().setFragmentResultListener(
                nl.hnogames.domoticz.ui.signin.SignInDialogFragment.RESULT, this, (key, result) -> retryConnection());
        super.onCreate(savedInstanceState);
        shownPaused = EntitlementRepository.isPaused();
        if (currentTitle == null && savedInstanceState != null)
            currentTitle = savedInstanceState.getString(STATE_TITLE);
        mainState = new ViewModelProvider(this).get(MainStateViewModel.class);
        permissionManager = PermissionManager.forActivity(this, this::onPermissionResult);
        // a command sent by the speech sheet changed a device: show it
        SpeechSheet.listen(getSupportFragmentManager(), this, this::refreshFragment);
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
        setupNavigationDrawer();

        TypedValue typedValue = new TypedValue();
        getTheme().resolveAttribute(R.attr.toolbarTextColor, typedValue, true);
        @ColorInt int color = typedValue.data;
        toolbarLayout.setCollapsedTitleTextColor(color);
        toolbarLayout.setExpandedTitleColor(color);
        if (currentTitle != null)
            toolbarLayout.setTitle(currentTitle);

        frameLayout = findViewById(R.id.main);
        if (!UsefulBits.checkPlayServicesAvailable(this))
            this.finish();

        if (mSharedPrefs.isFirstStart()) {
            mSharedPrefs.setNavigationDefaults();
            Intent welcomeWizard = new Intent(this, OnboardingActivity.class);
            startActivityForResult(welcomeWizard, iWelcomeResultCode);
            mSharedPrefs.setFirstStart(false);
        } else {
            String savedFragment = savedInstanceState != null ? savedInstanceState.getString(STATE_FRAGMENT) : null;
            boolean restore = savedFragment != null && mainState.getConfig() != null && !localNetworkStartPending && !mainState.getAuthPending()
                    && mSharedPrefs.isWelcomeWizardSuccess();
            if (restore) {
                restoreScreen(savedFragment, savedInstanceState.getStringArrayList(STATE_STACK));
            } else {
                restoreFragmentName = savedFragment;
                new GeoUtils(this, this).AddGeofences();
                resetWorkerThreads();
                initScreen();
            }
        }

        getOnBackPressedDispatcher().addCallback(this, backCallback);
        // a listen request survives a rotation or recreate until it was handled
        listenPending = savedInstanceState != null && savedInstanceState.getBoolean(STATE_LISTEN_PENDING, false);
        listenRequestedAt = savedInstanceState != null ? savedInstanceState.getLong(STATE_LISTEN_AT, 0L) : 0L;
        routinesPending = savedInstanceState != null && savedInstanceState.getBoolean(STATE_ROUTINES_PENDING, false);
        routinesFromNotice = savedInstanceState != null && savedInstanceState.getBoolean(STATE_ROUTINES_FROM_NOTICE, false);
        sensorsPending = savedInstanceState != null && savedInstanceState.getBoolean(STATE_SENSORS_PENDING, false);
        widgetUpsellPending = savedInstanceState != null && savedInstanceState.getBoolean(STATE_UPSELL_PENDING, false);
        // Order matters: initScreen() above sets authPending before handleShortcutAction() runs, and the
        // app lock gate in maybeStartListen() depends on it.
        if (savedInstanceState == null)
            handleShortcutAction(getIntent());
        fromSettings = false;

        // applyWindowInsets ran inside setContentView, before toolbar and drawer existed: dispatch again
        View insetsContent = findViewById(R.id.main);
        if (insetsContent != null) ViewCompat.requestApplyInsets(insetsContent);
    }


    /**
     * MainActivity layout: CoordinatorLayout with a collapsing AppBarLayout (handles the top inset itself),
     * a FrameLayout (R.id.main) holding the fragments, which scroll themselves, a FAB anchored to the app bar, plus the navigation drawer (DrawerLayout with a NavigationView).
     * <ul>
     * <li>Content gets the left/right cutout inset; the bottom inset is applied exactly once: by the list
     * (see {@link InsetsUtil#padBottomForHostedList}) when the fragment has no bottom bar, otherwise by the fragment's BottomNavigationView
     * (see {@link #setBottomBarOwner}).</li>
     * <li>The toolbar gets the side inset as well (its parent CollapsingToolbarLayout consumes insets).</li>
     * <li>The NavigationView gets the side cutout and navigation bar insets as padding (see {@link #applyDrawerInsets}).</li>
     * </ul>
     */
    @Override
    protected void applyWindowInsets() {
        com.google.android.material.appbar.AppBarLayout appBar = findViewById(R.id.appBar);
        InsetsUtil.applyTopToAppBar(appBar);

        View content = findViewById(R.id.main);
        ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            int bars = WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout();
            Insets sides = insets.getInsets(bars);
            lastBarInsets = sides;
            boolean rtl = ViewCompat.getLayoutDirection(v) == ViewCompat.LAYOUT_DIRECTION_RTL;
            PaneInsets split = PaneInsets.Companion.split(sides.left, sides.right, rtl, sidePane != null);
            ((ViewGroup) v).setClipToPadding(false);
            v.setPadding(split.getContentLeft(), v.getPaddingTop(), split.getContentRight(), 0);
            View switcherSlot = findViewById(R.id.appbar_switcher_slot);
            if (switcherSlot != null) {
                int pad = getResources().getDimensionPixelSize(R.dimen.dz_space_l);
                switcherSlot.setPadding(split.getContentLeft() + pad, switcherSlot.getPaddingTop(), split.getContentRight() + pad, switcherSlot.getPaddingBottom());
            }
            View connectionBar = findViewById(R.id.connection_bar);
            if (connectionBar != null) {
                int pad = getResources().getDimensionPixelSize(R.dimen.dz_space_l);
                connectionBar.setPadding(split.getContentLeft() + pad, connectionBar.getPaddingTop(), split.getContentRight() + pad, connectionBar.getPaddingBottom());
            }
            if (toolbar != null) {
                toolbar.setPadding(split.getContentLeft(), toolbar.getPaddingTop(), split.getContentRight(), toolbar.getPaddingBottom());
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
     * The NavigationView handles the status bar inset itself (top of its menu); the side cutout and the
     * navigation bar inset are added here as padding on the NavigationView, so its container colour
     * still fills the area behind the system bars.
     */
    private void applyDrawerInsets() {
        if (lastBarInsets == null) return;
        NavigationView navView = findViewById(R.id.nav_view);
        if (navView == null) return;
        boolean rtl = ViewCompat.getLayoutDirection(navView) == ViewCompat.LAYOUT_DIRECTION_RTL;
        if (sidePane != null) {
            PaneInsets split = PaneInsets.Companion.split(lastBarInsets.left, lastBarInsets.right, rtl, true);
            sidePane.setInsets(split.getPaneLeft(), split.getPaneRight(), lastBarInsets.top, lastBarInsets.bottom);
            return;
        }
        Object base = navView.getTag(R.id.tag_insets_initial);
        int[] initial = base instanceof int[] ? (int[]) base
                : new int[]{navView.getPaddingLeft(), navView.getPaddingRight(), navView.getPaddingBottom()};
        navView.setTag(R.id.tag_insets_initial, initial);
        // the drawer sits at the start edge: only that side meets a cutout
        int left = rtl ? initial[0] : initial[0] + lastBarInsets.left;
        int right = rtl ? initial[1] + lastBarInsets.right : initial[1];
        // top and bottom insets are handled by the drawer itself: the header and the pinned Settings row
        navView.setPadding(left, navView.getPaddingTop(), right, initial[2]);
        if (navDrawer != null) navDrawer.setInsets(lastBarInsets.top, lastBarInsets.bottom);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        nl.hnogames.domoticz.ui.signin.SignIn.opened(intent);
        super.onNewIntent(intent);
        handleShortcutAction(intent);
    }

    /**
     * Opens the speech sheet for a pending listen request (shortcut, tile) once it is safe: never while the
     * app lock is pending, and only when voice commands are on and premium.
     */
    private void maybeStartListen() {
        SpeechLaunch.Gate gate = SpeechLaunch.gate(listenPending, isFinishing() || isDestroyed(),
                mSharedPrefs.isWelcomeWizardSuccess(), mainState.getAuthPending(),
                getSupportFragmentManager().isStateSaved(), SystemClock.elapsedRealtime() - listenRequestedAt);
        if (gate == SpeechLaunch.Gate.DROP) {
            listenPending = false;
            return;
        }
        if (gate != SpeechLaunch.Gate.CHECK)
            return;
        // the free flavour starts unknown per process; null asks RevenueCat below
        Boolean premium = (!BuildConfig.NEW_VERSION || EntitlementRepository.isPremium()) ? Boolean.TRUE : null;
        int savedCount = TodaysStarts.index(this).phraseCount();
        SpeechLaunch.Ready ready = SpeechLaunch.readiness(premium, mSharedPrefs.isSpeechEnabled(), savedCount,
                mSharedPrefs.isSpeechTemplatesEnabled());
        switch (ready) {
            case READY:
                // consumed here: the sheet opens from onPermissionResult when the permission is granted
                listenPending = false;
                if (PermissionGate.isUsable(this, Feature.SPEECH))
                    SpeechSheet.show(getSupportFragmentManager());
                else
                    permissionManager.request(Feature.SPEECH);
                break;
            case PREMIUM_UNKNOWN:
                if (listenPremiumAsked)
                    return;
                listenPremiumAsked = true;
                WidgetEntitlement.resolve(status -> runOnUiThread(() -> {
                    listenPremiumAsked = false;
                    if (status == nl.hnogames.domoticz.widgets.WidgetPremium.PREMIUM) {
                        maybeStartListen();
                    } else {
                        listenPending = false;
                        if (status == nl.hnogames.domoticz.widgets.WidgetPremium.FREE)
                            showListenNotPremium();
                        else
                            UsefulBits.showSnackbar(this, frameLayout, R.string.speech_listen_unverified, Snackbar.LENGTH_LONG);
                    }
                }));
                break;
            case NOT_PREMIUM:
                listenPending = false;
                showListenNotPremium();
                break;
            default:
                listenPending = false;
                UsefulBits.showSnackbar(this, frameLayout, R.string.speech_listen_off, Snackbar.LENGTH_LONG);
                break;
        }
    }

    private void showListenNotPremium() {
        if (RoutinesEntry.pausedHub(this))
            AppMessages.show(this, R.string.routines_paused, MessageKind.INFO, true);
        else
            UsefulBits.showPremiumToast(this, getString(R.string.category_Speech));
    }

    /** Set by the notification about triggers that are not moved yet: open the Routines screen once unlocked. */
    public static final String EXTRA_OPEN_ROUTINES = "EXTRA_OPEN_TRIGGERS";
    private static final String STATE_ROUTINES_PENDING = "triggersPending";
    private boolean routinesPending;
    private static final String STATE_ROUTINES_FROM_NOTICE = "triggersFromNotice";
    private boolean routinesFromNotice;

    /** Set by the notification about paused sensors: open the sensors page once unlocked. */
    public static final String EXTRA_OPEN_SENSORS = "EXTRA_OPEN_SENSORS";
    private static final String STATE_SENSORS_PENDING = "sensorsPending";
    private boolean sensorsPending;

    /** Never while the app lock is pending. */
    private void maybeOpenSensors() {
        if (!RoutinesOpenGate.open(sensorsPending, isFinishing(), isDestroyed(), mainState.getAuthPending()))
            return;
        sensorsPending = false;
        startActivity(new Intent(this, nl.hnogames.domoticz.ui.sensors.SensorsActivity.class));
    }

    public boolean isAppLocked() {
        return mainState != null && mainState.getAuthPending();
    }

    /** Never while the app lock is pending. */
    private void maybeOpenRoutines() {
        if (!RoutinesOpenGate.open(routinesPending, isFinishing(), isDestroyed(), mainState.getAuthPending()))
            return;
        routinesPending = false;
        startActivity(RoutinesActivity.intent(this)
                .putExtra(RoutinesActivity.EXTRA_FROM_NOTICE, routinesFromNotice));
    }

    /** Set by the widget upsell: show the premium Snackbar. */
    public static final String EXTRA_WIDGET_UPSELL = "EXTRA_WIDGET_UPSELL";

    private static final String STATE_UPSELL_PENDING = "widgetUpsellPending";
    private boolean widgetUpsellPending;

    /** Never while the app lock is pending: no message shows over it. */
    private void maybeShowWidgetUpsell() {
        if (!RoutinesOpenGate.open(widgetUpsellPending, isFinishing(), isDestroyed(), mainState.getAuthPending()))
            return;
        widgetUpsellPending = false;
        showWidgetUpsell();
    }

    private void showWidgetUpsell() {
        if (frameLayout == null) return;
        if (EntitlementRepository.isPremium()) {
            // upgraded (or restored) since the widget was drawn
            WidgetUpdateHelper.requestImmediateReload(getApplicationContext());
            return;
        }
        AppMessages.show(this, new AppMessage(getString(R.string.widget_name) + " " + getString(R.string.premium_feature),
                MessageKind.INFO, true, getString(R.string.upgrade),
                () -> UsefulBits.openPremiumAppStore(MainActivity.this, premium -> {
                    if (premium) {
                        WidgetUpdateHelper.requestImmediateReload(getApplicationContext());
                        reloadFromScratch();
                    }
                })), frameLayout);
    }

    private void handleShortcutAction(Intent intent) {
        if (intent != null && SpeechLaunch.isListenRequest(intent.getAction(),
                intent.getComponent() != null ? intent.getComponent().getClassName() : null,
                (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0)) {
            // one-shot: not again on recreate
            intent.setAction(null);
            listenPending = true;
            listenRequestedAt = SystemClock.elapsedRealtime();
            maybeStartListen();
            return;
        }
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_ROUTINES, false)) {
            // one-shot: not again on recreate, nor when started again from the recents
            intent.removeExtra(EXTRA_OPEN_ROUTINES);
            if (RoutinesOpenGate.fromIntent(true, intent.getFlags())) {
                routinesPending = true;
                routinesFromNotice = intent.getBooleanExtra(RoutinesActivity.EXTRA_FROM_NOTICE, false);
                maybeOpenRoutines();
                return;
            }
        }
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_SENSORS, false)) {
            // one-shot: not again on recreate, nor when started again from the recents
            intent.removeExtra(EXTRA_OPEN_SENSORS);
            if (RoutinesOpenGate.fromIntent(true, intent.getFlags())) {
                sensorsPending = true;
                maybeOpenSensors();
                return;
            }
        }
        if (intent != null && intent.getBooleanExtra(EXTRA_WIDGET_UPSELL, false)) {
            // one-shot: not again on recreate
            intent.removeExtra(EXTRA_WIDGET_UPSELL);
            widgetUpsellPending = true;
            maybeShowWidgetUpsell();
            return;
        }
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
        if (KindMasterPrefs.isActive(this, StarterKind.WIFI)) {
            try {
                WifiReceiverManager.schedule(getApplicationContext());
            } catch (Exception ex) {
                Log.e(TAG, ex.getMessage());
            }
        }
    }

    public void setActionbar(String title) {
        currentTitle = title;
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
                mainState.setAuthPending(false);
                runOnUiThread(() -> {
                    AppMessages.unlocked();
                    renderConnectionBar();
                    if (reconnectWaits)
                        reconnect();
                    finishAfterUnlock();
                    maybeStartListen();
                    maybeOpenRoutines();
                    maybeShowWidgetUpsell();
                    maybeOpenSensors();
                    nl.hnogames.domoticz.ui.signin.SignIn.resumed(MainActivity.this);
                });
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
        FallbackSecurity(false);
    }

    /** A wrong code is told in the dialog: no message shows over the app lock. */
    private void FallbackSecurity(boolean wrongCode) {
        mainState.setAuthPending(true);
        PasswordDialog passwordDialog = new PasswordDialog(MainActivity.this, null);
        passwordDialog.show(wrongCode ? getString(R.string.security_wrong_code) : null);
        passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
            @Override

            public void onDismiss(String password) {
                if (!UsefulBits.isEmpty(password)
                        && password.equals(StaticHelper.getDomoticz(MainActivity.this).getUserCredentials(Domoticz.Authentication.PASSWORD))) {
                    mainState.setAuthPending(false);
                    AppMessages.unlocked();
                    renderConnectionBar();
                    if (reconnectWaits)
                        reconnect();
                    finishAfterUnlock();
                    maybeStartListen();
                    maybeOpenRoutines();
                    maybeShowWidgetUpsell();
                    maybeOpenSensors();
                    nl.hnogames.domoticz.ui.signin.SignIn.resumed(MainActivity.this);
                    return;
                }
                Talk(R.string.security_wrong_code);
                FallbackSecurity(true);
            }

            @Override
            public void onCancel() {
                mainState.setAuthPending(true);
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

    /** Recreate and load everything again: the next instance must not reuse the config or the page. */
    private void reloadFromScratch() {
        mainState.setConfig(null);
        fullReload = true;
        recreate();
    }

    /** Rotation: the fragment manager already restored the page, only the activity state is rebuilt. */
    private void restoreScreen(String fragmentName, ArrayList<String> stack) {
        initTalkBack();
        applyLanguage();
        mConfigInfo = mainState.getConfig();
        latestFragment = getSupportFragmentManager().findFragmentById(R.id.main);
        stackFragments = stack != null ? stack : new ArrayList<>();
        drawNavigationMenu(mConfigInfo);
        if (latestFragment == null || !latestFragment.getClass().getName().equals(fragmentName))
            changeFragment(fragmentName, false);
        else
            setNavSelected(latestFragment.getClass().getName());
        invalidateOptionsMenu();
        // the start-up which ran for the screen before the rotation ends nowhere
        if (mainState.getStartUp().restored())
            finishOfflineStart();
    }

    public void initScreen() {
        // a start from the beginning, as after a switch of user: nothing of an offline one is left
        mainState.getStartUp().reset();
        if (mSharedPrefs.isWelcomeWizardSuccess()) {
            initTalkBack();
            applyLanguage();
            ShowLoading();
            appRate();

            startAuthAndConfig();
            if (!fromSettings && mSharedPrefs.isStartupSecurityEnabled()) {
                mainState.setAuthPending(true);
                authPromptRequested = true;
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
    private static final String STATE_FRAGMENT = "currentFragment";
    private static final String STATE_STACK = "fragmentStack";
    private static final String STATE_TITLE = "pageTitle";
    private static final String STATE_LISTEN_PENDING = "listenPending";
    private boolean listenPending;
    private long listenRequestedAt;
    private static final String STATE_LISTEN_AT = "listenRequestedAt";
    private boolean listenPremiumAsked;

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_LISTEN_PENDING, listenPending);
        outState.putBoolean(STATE_ROUTINES_PENDING, routinesPending);
        outState.putBoolean(STATE_ROUTINES_FROM_NOTICE, routinesFromNotice);
        outState.putBoolean(STATE_SENSORS_PENDING, sensorsPending);
        outState.putBoolean(STATE_UPSELL_PENDING, widgetUpsellPending);
        outState.putLong(STATE_LISTEN_AT, listenRequestedAt);
        // askedThisSession means the request was actually made, so a sheet (and its result) is on its way
        outState.putBoolean(STATE_LOCAL_NETWORK_PENDING, localNetworkStartPending && LocalNetwork.askedThisSession);
        if (!fullReload && latestFragment != null && !(latestFragment instanceof Loading) && !(latestFragment instanceof nl.hnogames.domoticz.fragments.Error)) {
            outState.putString(STATE_FRAGMENT, latestFragment.getClass().getName());
            if (currentTitle != null)
                outState.putString(STATE_TITLE, currentTitle);
            outState.putStringArrayList(STATE_STACK, new ArrayList<>(stackFragments));
        }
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
        mainState.getStartUp().reset();
        configException = null;
        mConfigInfo = null;
        mainState.setConfig(null);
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
            // no message shows over the app lock, so it is kept while that is pending
            if (isFinishing() || isDestroyed() || isAppLocked())
                return;
            // Consume only now, so a notice that could not be shown is kept for the next screen
            String pausedNotice = nl.hnogames.domoticz.permissions.PermissionReconciler.consumePausedNotice(this);
            if (pausedNotice == null)
                return;
            AppMessages.show(this, new AppMessage(pausedNotice, MessageKind.INFO, true, getString(R.string.perm_fix),
                    () -> startActivity(new Intent(this, nl.hnogames.domoticz.permissions.PermissionsSettingsActivity.class))),
                    frameLayout);
        });
    }

    private void GetDomoticzAuthAndConfig() {
        mainState.getStartUp().began();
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
                        startFailed(error, () -> addFragment(true));
                    }
                });
            }

            @Override
            public void onError(Exception error) {
                startFailed(error, () -> addFragment(true));
            }
        });
    }

    private void FinishedGettingConfig() {
        // a screen which a rotation replaced: the new one has its own start-up
        if (isDestroyed())
            return;
        boolean offline = mainState.getStartUp().finished();
        drawNavigationMenu(mConfigInfo);
        if (offline) {
            // the same page, loaded from the server
            fromShortcut = false;
            if (latestFragment != null)
                restoreFragmentName = latestFragment.getClass().getName();
            addFragment(false);
        } else if (!fromShortcut || latestFragment instanceof nl.hnogames.domoticz.fragments.Error) {
            // also the error page of a shortcut start, which a later start replaces
            fromShortcut = false;
            addFragment(false);
        } else
            fromShortcut = false; // shortcut consumed: later reloads (server switch) behave normally
        showPausedNotice();
        setupMobileDevice();
        setScheduledTasks();

        // Ensure widgets reflect the newly loaded server/config selection and latest state
        try {
            WidgetUpdateHelper.requestReload(this);
        } catch (Exception e) {
            Log.w(TAG, "Failed requesting widget reload in FinishedGettingConfig", e);
        }
    }

    private void GetServerConfig(LoginInfo mLoginInfo) {
        String configKey = ListCache.key(this, "ConfigInfo");
        SerializableManager.readSerializedObject(MainActivity.this, configKey, ConfigInfo.class, settings -> {
            if (settings != null) {
                // a run which is not finished ends here also with the config which is in use already
                if (mainState.getStartUp().getRunning() || MainActivity.this.mConfigInfo == null || !MainActivity.this.mConfigInfo.toString().equals(settings.toString())
                        || !MainActivity.this.mConfigInfo.hasSameLocation(settings)) {
                    MainActivity.this.mConfigInfo = settings;
                    if (!fullReload)
                        mainState.setConfig(settings);
                    FinishedGettingConfig();
                }
            } else {
                UsefulBits.getServerConfigForActiveServer(MainActivity.this, mLoginInfo, new ConfigReceiver() {
                    @Override
                    public void onReceiveConfig(ConfigInfo settings) {
                        if (mainState.getStartUp().getRunning() || MainActivity.this.mConfigInfo == null || settings == null || !MainActivity.this.mConfigInfo.toString().equals(settings.toString())
                                || !MainActivity.this.mConfigInfo.hasSameLocation(settings)) {
                            MainActivity.this.mConfigInfo = settings;
                            if (!fullReload)
                                mainState.setConfig(settings);
                            SerializableManager.saveSerializable(MainActivity.this, settings, configKey);
                            FinishedGettingConfig();
                        }
                    }

                    @Override
                    public void onError(Exception error) {
                        startFailed(error, () -> addFragment(true));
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
        if (requestCode == iSettingsResultCode && resultCode != 789) {
            // Settings reports RESULT_OK on every exit path; only recreate when something relevant changed
            SettingsSnapshot before = mainState.getSettingsSnapshot();
            mainState.setSettingsSnapshot(null);
            // no snapshot means the activity was recreated while Settings was open: assume changed
            if (before == null || SettingsSnapshot.capture(this).differsFrom(before)) {
                fromSettings = true;
                reloadFromScratch();
                SerializableManager.cleanAllSerializableObjects(this);
            }
            super.onActivityResult(requestCode, resultCode, data);
            return;
        }
        // the editor returns no data; OK means the server was stored
        if (requestCode == iServerEditorResultCode) {
            if (resultCode == RESULT_OK) {
                retryConnection();
                SerializableManager.cleanAllSerializableObjects(this);
            }
            super.onActivityResult(requestCode, resultCode, data);
            return;
        }
        if (data != null && resultCode == RESULT_OK) {
            switch (requestCode) {
                case iWelcomeResultCode:
                    Bundle res = data.getExtras();
                    if (res != null && !res.getBoolean("RESULT", false))
                        this.finish();
                    else
                        reloadFromScratch();
                    SerializableManager.cleanAllSerializableObjects(this);
                    break;
                case iQRResultCode:
                    String QR_ID = data.getStringExtra("QRCODE");
                    if (mSharedPrefs.isQRCodeEnabled()) {
                        Log.i(TAG, "QR code found");
                        startCode(QR_ID);
                    }
                    break;
            }
        } else if (resultCode == 789) {
            //reload settings
            startSettings();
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

    /** A scanned code. */
    private void startCode(String code) {
        QrStart start = RoutineStarts.qr(this, code);
        switch (start.getOutcome()) {
            case STARTED:
                AppMessages.show(this, new AppMessage(getString(R.string.qrcode) + " "
                        + StarterDisplayText.INSTANCE.of(start.getName(), StarterDisplayText.MAX), MessageKind.SUCCESS));
                break;
            case OFF:
                AppMessages.show(this, R.string.qr_code_disabled, MessageKind.ERROR);
                break;
            case PAUSED:
                AppMessages.show(this, R.string.routines_paused, MessageKind.INFO, true);
                break;
            case UNREADABLE:
                AppMessages.show(this, R.string.routine_qr_unreadable, MessageKind.ERROR);
                break;
            default:
                showUnknownQrCode(code);
                break;
        }
    }

    /** The width of the pane that stands next to the content, 0 when there is a drawer instead. */
    public int getNavPaneWidthDp() {
        return sidePane != null ? sidePane.getWidthDp() : 0;
    }

    /** The width the page has. */
    public int getContentWidthDp() {
        return ContentColumns.INSTANCE.contentWidthDp(getResources().getConfiguration().screenWidthDp, getNavPaneWidthDp());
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
        if (drawerToggle != null)
            drawerToggle.onConfigurationChanged(newConfig);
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
            setNavSelected(fragment);
            tx.replace(R.id.main, latestFragment);
            tx.commitAllowingStateLoss();
            // the error page tells by itself
            renderConnectionBar();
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
                String target = restoreFragmentName != null ? restoreFragmentName : mSharedPrefs.getStartupScreenFragment();
                restoreFragmentName = null;
                changeFragment(target, true);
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

    /** Premium ended or returned while the screen is in view: its timer and always-on follow, the screen stays. */
    private final Runnable premiumChanged = () -> {
        stopAutoRefreshTimer();
        setScreenAlwaysOn();
        setupAutoRefresh();
    };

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
                GCMUtils.sendRegistrationIdToBackend(MainActivity.this, token);
            }

            @Override
            public void onError(String error) {
                // the text of the reason is not logged; the helper logs what kind of failure it was
                Log.w(TAG, "getFirebaseToken failed");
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


    private void setNavSelected(String fragment) {
        if (navDrawer != null) navDrawer.setSelected(fragment);
        if (sidePane != null) sidePane.setSelected(fragment);
    }

    /** Builds the navigation once, as a drawer or next to the content; {@link #drawNavigationMenu} only re-renders it. */
    private void setupNavigationDrawer() {
        NavigationView navView = findViewById(R.id.nav_view);
        NavDrawer.Listener listener = navigationListener();
        View pane = findViewById(R.id.nav_pane);
        if (pane != null) {
            sidePane = new NavSidePane(pane, mSharedPrefs.isNavSidebarExpanded(), expanded -> {
                mSharedPrefs.setNavSidebarExpanded(expanded);
                return kotlin.Unit.INSTANCE;
            }, () -> {
                if (latestFragment instanceof ContentWidthListener)
                    ((ContentWidthListener) latestFragment).onContentWidthChanged();
            });
            navDrawer = new NavDrawer(navView, () -> {
                sidePane.onPicked();
                return kotlin.Unit.INSTANCE;
            }, listener);
            sidePane.attach(navDrawer, listener);
            applyDrawerInsets();
            return;
        }
        drawerLayout = findViewById(R.id.drawer_layout);
        drawerToggle = new ActionBarDrawerToggle(this, drawerLayout, toolbar, R.string.drawer_open, R.string.drawer_close);
        drawerLayout.addDrawerListener(drawerToggle);
        drawerLayout.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerClosed(View drawerView) {
                if (navDrawer != null) navDrawer.onDrawerClosed();
            }
        });
        drawerToggle.syncState();
        drawerToggle.onConfigurationChanged(getResources().getConfiguration());
        navDrawer = new NavDrawer(navView, () -> {
            drawerLayout.closeDrawer(GravityCompat.START);
            return kotlin.Unit.INSTANCE;
        }, listener);
        applyDrawerInsets();
    }

    private NavDrawer.Listener navigationListener() {
        return new NavDrawer.Listener() {
            @Override
            public void onDestination(String fragment) {
                if (searchViewAction != null) {
                    searchViewAction.setQuery("", false);
                    searchViewAction.clearFocus();
                }
                changeFragment(fragment, true);
                stopCameraTimer();
            }

            @Override
            public void onSettings() {
                if (searchViewAction != null) {
                    searchViewAction.setQuery("", false);
                    searchViewAction.clearFocus();
                }
                OpenSettings();
            }

            @Override
            public void onServer(int index) {
                List<ServerInfo> enabled = drawerServers;
                if (enabled == null || index < 0 || index >= enabled.size()) return;
                ServerInfo s = enabled.get(index);
                // re-selecting the active server does nothing
                if (DrawerAccounts.onServerClick(isActiveServer(s)))
                    switchToServer(s);
            }

            @Override
            public void onUser(String username) {
                String current = StaticHelper.getDomoticz(MainActivity.this).getUserCredentials(Domoticz.Authentication.USERNAME);
                UserClick click = DrawerAccounts.onUserClick(username.equals(current), EntitlementRepository.isPremium(),
                        isConfigUserEnabled(username));
                if (click == UserClick.UPSELL) {
                    if (frameLayout != null) {
                        AppMessages.show(MainActivity.this, new AppMessage(
                                getString(R.string.category_account) + " " + getString(R.string.premium_feature),
                                MessageKind.INFO, true, getString(R.string.upgrade),
                                () -> UsefulBits.openPremiumAppStore(MainActivity.this, premium -> reloadFromScratch())),
                                frameLayout);
                    }
                } else if (click == UserClick.ASK_PASSWORD && drawerConfig != null && drawerConfig.getUsers() != null) {
                    for (UserInfo user : drawerConfig.getUsers()) {
                        if (username.equals(user.getUsername())) {
                            askPasswordAndSwitchUser(user);
                            break;
                        }
                    }
                }
            }
        };
    }

    /** An unknown QR code was scanned: say so and offer to add it as a starter (premium). [hex] is shown only through StarterDisplayText. */
    private void showUnknownQrCode(String hex) {
        if (frameLayout == null) {
            AppMessages.show(MainActivity.this, R.string.qrcode_new_found);
            return;
        }
        String shown = StarterDisplayText.INSTANCE.of(StarterQr.INSTANCE.text(hex), 40);
        AppMessages.show(this, new AppMessage(getString(R.string.qrcode_new_found_add, shown), MessageKind.INFO, true,
                getString(R.string.add), () -> {
            if (!EntitlementRepository.isPremium()) {
                AppMessages.show(MainActivity.this, new AppMessage(
                        getString(R.string.routines_title) + " " + getString(R.string.premium_feature),
                        MessageKind.INFO, true, getString(R.string.upgrade),
                        () -> UsefulBits.openPremiumAppStore(MainActivity.this, premium -> reloadFromScratch())),
                        frameLayout);
            } else if (StarterAddQr.INSTANCE.isValidId(hex)) {
                startActivity(RoutineEditorActivity.intentAddQr(MainActivity.this, hex));
            }
        }), frameLayout);
    }

    /** The enabled servers the drawer rows were drawn from; row indexes refer to this list. */
    private List<ServerInfo> drawerServers;

    /** True when [s] is the active server, by unique id or instance; a null server name does not matter. */
    private boolean isActiveServer(ServerInfo s) {
        ServerInfo active = StaticHelper.getServerUtil(this).getActiveServer();
        if (active == null || s == null) return false;
        if (active == s) return true;
        return active.getServerUniqueId() != null && active.getServerUniqueId().equals(s.getServerUniqueId());
    }

    private boolean isConfigUserEnabled(String username) {
        if (drawerConfig == null || drawerConfig.getUsers() == null) return true;
        for (UserInfo user : drawerConfig.getUsers()) {
            if (username.equals(user.getUsername())) return user.isEnabled();
        }
        return true;
    }

    public void drawNavigationMenu(final ConfigInfo mConfig) {
        ConfigInfo config = mConfig;
        if (config == null && StaticHelper.getServerUtil(this).getActiveServer() != null)
            config = StaticHelper.getServerUtil(this).getActiveServer().getConfigInfo(this);
        drawerConfig = config;
        if (navDrawer == null) return;

        String username = StaticHelper.getDomoticz(MainActivity.this).getUserCredentials(Domoticz.Authentication.USERNAME);

        // Servers: null names show as "unknown"
        List<String> serverNames = new ArrayList<>();
        int activeIndex = -1;
        List<ServerInfo> enabledServers = new ArrayList<>(StaticHelper.getServerUtil(this).getEnabledServerList());
        drawerServers = enabledServers;
        for (ServerInfo s : enabledServers) {
            if (activeIndex < 0 && isActiveServer(s))
                activeIndex = serverNames.size();
            serverNames.add(s.getServerName() != null ? s.getServerName() : getString(R.string.unknown));
        }
        ServerInfo activeServer = StaticHelper.getServerUtil(this).getActiveServer();
        String activeName = activeServer == null ? null
                : (activeServer.getServerName() != null ? activeServer.getServerName() : getString(R.string.unknown));
        List<ServerRow> servers = DrawerAccounts.servers(serverNames, activeIndex, mSharedPrefs.isMultiServerEnabled());

        // Users: the current one first, then the other config users (never with a null username)
        List<ConfigUser> configUsers = new ArrayList<>();
        if (config != null && config.getUsers() != null) {
            for (UserInfo user : config.getUsers()) {
                if (user.getUsername() == null) continue;
                configUsers.add(new ConfigUser(user.getUsername(), user.getRightsValue(this), user.isEnabled()));
            }
        }
        List<UserRow> users = DrawerAccounts.users(username, configUsers);

        List<List<NavEntry>> groups = buildDrawerDestinations(username);
        String shownName = activeName != null ? activeName : getString(R.string.unknown);
        navDrawer.render(groups, shownName, username != null ? username : "", servers, users);
        if (sidePane != null)
            sidePane.render(groups, DrawerAccounts.canSwitch(servers.size(), users.size()), shownName);
    }

    private List<List<NavEntry>> buildDrawerDestinations(String username) {
        if (mConfigInfo == null)
            return new ArrayList<>();

        String[] titles = mSharedPrefs.getNavigationActions();
        String[] fragments = mSharedPrefs.getNavigationFragments();
        int[] iconRes = mSharedPrefs.getNavigationIcons();
        if (titles == null || fragments == null || iconRes == null)
            return new ArrayList<>();

        // the last config user whose username equals the credentials decides the rights
        Integer userRights = null;
        try {
            if (mConfigInfo.getUsers() != null) {
                for (UserInfo u : mConfigInfo.getUsers()) {
                    if (u.getUsername() != null && u.getUsername().equals(username))
                        userRights = u.getRights();
                }
            }
        } catch (Exception ignored) {
            userRights = null;
        }

        List<Integer> icons = new ArrayList<>();
        for (int icon : iconRes)
            icons.add(icon);
        NavCaps caps = new NavCaps(true, mConfigInfo.isEnableTabLights(), mConfigInfo.isEnableTabScenes(),
                mConfigInfo.isEnableTabTemp(), mConfigInfo.isEnableTabWeather(), mConfigInfo.isEnableTabUtility(), userRights);
        // the arrays are already filtered by the user's selection, so every title is visible
        return DrawerDestinations.build(Arrays.asList(titles), Arrays.asList(fragments), icons,
                new java.util.HashSet<>(Arrays.asList(titles)), caps);
    }

    /** Asks for the password of [user] and logs in as that user when it matches. */
    private void askPasswordAndSwitchUser(UserInfo user) {
        if (!user.isEnabled()) return;
        final ConfigInfo finalConfig = drawerConfig;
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
                    checkAndSwitchUser(user.getUsername(), password, finalConfig);
                }
            }

            @Override
            public void onCancel() {
            }
        });
    }

    /** Counts the password checks: only the answer to the last one of a page which was not left is used. */
    private int userCheck;

    /** The server says whether [password] is right. Until it did, the present user stays signed in. */
    private void checkAndSwitchUser(String username, String password, ConfigInfo config) {
        final int asked = ++userCheck;
        final String serverId = activeServerId();
        StaticHelper.getDomoticz(this).checkPassword(username, password, result -> {
            boolean wanted = asked == userCheck && !isFinishing() && !isDestroyed()
                    && Objects.equals(serverId, activeServerId());
            switch (UserSwitchRules.step(result, wanted)) {
                case SWITCH:
                    switchUser(username, password);
                    break;
                case WRONG_PASSWORD:
                    UsefulBits.showSnackbar(this, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                    drawNavigationMenu(config);
                    break;
                case CANNOT_CHECK:
                    UsefulBits.showSnackbar(this, frameLayout, R.string.user_switch_unchecked, Snackbar.LENGTH_LONG);
                    drawNavigationMenu(config);
                    break;
                default:
                    break;
            }
        });
    }

    private String activeServerId() {
        ServerInfo server = StaticHelper.getServerUtil(this).getActiveServer();
        return server == null ? null : server.getServerUniqueId();
    }

    private void switchUser(String username, String password) {
        StaticHelper.getDomoticz(this).LogOff();
        StaticHelper.getDomoticz(this).setUserCredentials(username, password);
        // what was kept is of the user before, who may see more
        ServerInfo server = StaticHelper.getServerUtil(this).getActiveServer();
        if (server != null)
            SerializableManager.removeListCaches(MainActivity.this, server.getServerUniqueId());
        nl.hnogames.domoticz.speech.VoiceCatalogLoader.forget();
        nl.hnogames.domoticz.utils.CameraUtil.clear();
        initScreen();
    }

    /** Loads the app anew, which connects again. */
    public void retryConnection() {
        // the user is in the app already: no new unlock
        fromSettings = true;
        nl.hnogames.domoticz.ui.signin.SignIn.retry();
        reloadFromScratch();
    }

    /** Opens the server editor for the server in use. */
    public void openServerSettings() {
        stopCameraTimer();
        ServerUtil servers = StaticHelper.getServerUtil(this);
        startActivityForResult(ServerEditorActivity.Companion.intent(this,
                        ServerListModel.editTarget(servers.getServerList(), servers.getActiveServer())),
                iServerEditorResultCode);
    }

    public void OpenSettings() {
        stopCameraTimer();
        startSettings();
    }

    private void startSettings() {
        mainState.setSettingsSnapshot(SettingsSnapshot.capture(this));
        startActivityForResult(new Intent(MainActivity.this, SettingsActivity.class), iSettingsResultCode);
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
            if (searchMenuItem != null && mSharedPrefs != null && TodaysStarts.index(this).qrCount() > 0) {
                searchMenuItem.setVisible(true);
            } else if (searchMenuItem != null)
                searchMenuItem.setVisible(false);
        }

        if (mSharedPrefs.isSpeechEnabled()) {
            speechMenuItem = menu.findItem(R.id.action_speech);
            if (speechMenuItem != null) {
                int savedCount = TodaysStarts.index(this).phraseCount();
                speechMenuItem.setVisible(SpeechEntry.menuVisible(true, savedCount, mSharedPrefs.isSpeechTemplatesEnabled()));
            }
        }

        return super.onCreateOptionsMenu(menu);
    }

    @SuppressWarnings("SimplifiableIfStatement")
    @Override

    public boolean onOptionsItemSelected(MenuItem item) {
        if (drawerToggle != null && drawerToggle.onOptionsItemSelected(item))
            return true;
        try {
            int itemId = item.getItemId();
            if (itemId == R.id.action_refresh) {
                refreshFragment();
                return true;
            } else if (itemId == R.id.action_speech) {
                    if (PermissionGate.isUsable(this, Feature.SPEECH))
                        SpeechSheet.show(getSupportFragmentManager());
                    else
                        permissionManager.request(Feature.SPEECH);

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
            } else if (itemId == R.id.action_switch_server) {
                showServerDialog();
                return true;
            } else if (itemId == R.id.action_graph) {
                // the compare screen; with no devices given it opens the picker first
                Intent graphs = new Intent(this, GraphActivity.class);
                graphs.putExtra(CompareArgs.EXTRA_MODE, CompareArgs.MODE_COMPARE);
                graphs.putExtra("TYPE", "temp");
                startActivity(graphs);
                return true;
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }
        return super.onOptionsItemSelected(item);
    }

    private void switchToServer(ServerInfo s) {
        String message = String.format(getString(R.string.switch_to_server),
                s.getServerName() != null ? s.getServerName() : getString(R.string.unknown));
        // told after the screen was made again
        AppMessages.showNext(this, new AppMessage(message));
        ServerSwitcher.switchTo(MainActivity.this, s);

        fromSettings = true;
        reloadFromScratch();
    }

    public void showServerDialog() {
        final List<ServerInfo> enabled = new ArrayList<>(StaticHelper.getServerUtil(this).getEnabledServerList());
        int selectionId = -1;
        final List<CharSequence> serverItems = new ArrayList<>();
        for (int i = 0; i < enabled.size(); i++) {
            ServerInfo s = enabled.get(i);
            if (selectionId < 0 && isActiveServer(s))
                selectionId = i;
            serverItems.add(s.getServerName() != null ? s.getServerName() : getString(R.string.unknown));
        }
        DialogFactory.singleChoice(this, getString(R.string.choose_server), serverItems, selectionId,
                getString(R.string.ok), null, which -> {
                    if (which < 0 || which >= enabled.size()) return;
                    ServerInfo s = enabled.get(which);
                    if (DrawerAccounts.onServerClick(isActiveServer(s)))
                        switchToServer(s);
                });
    }

    /**
     * Starts the scheduled tasks service via GCM Network manager
     * Automatically detects if this has been done before
     */
    private void setScheduledTasks() {
        UsefulBits.setScheduledTasks(this);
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
        nl.hnogames.domoticz.ui.signin.SignIn.resumed(this);
        // premium ended or returned while away: build the screen again, never while it is in view
        if (shownPaused != EntitlementRepository.isPaused()) {
            shownPaused = EntitlementRepository.isPaused();
            reloadFromScratch();
            return;
        }

        // the system may have switched dark/light while the app was not running
        nl.hnogames.domoticz.widgets.WidgetNightSync.onSystemUiMode(getApplicationContext());
        setScreenAlwaysOn();
        setupAutoRefresh();
        PremiumChange.watch(premiumChanged);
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
        // IPC and prefs reads: keep them off the main thread
        final Context appContext = getApplicationContext();
        VoiceWork.INSTANCE.getExecutor().execute(() -> SpeechShortcut.sync(appContext, false));
        maybeStartListen();
        maybeOpenRoutines();
        maybeOpenSensors();

        // Ensure widgets are reloaded when the app is opened/resumed so they reflect
        // the current server/network selection and latest device states.
        nl.hnogames.domoticz.widgets.WidgetUpdateHelper.requestReload(this);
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
        nl.hnogames.domoticz.ui.signin.SignIn.paused(this);
        if (oTalkBackUtil != null) {
            oTalkBackUtil.Stop();
            oTalkBackUtil = null;
        }

        PremiumChange.unwatch(premiumChanged);
        stopAutoRefreshTimer();
        super.onPause();
    }

    /** This instance already asked for the lock (initScreen): the lifecycle tracker must not ask again. */
    private boolean authPromptRequested = false;

    @Override
    protected void onStart() {
        super.onStart();
        ConnectionMonitor.INSTANCE.watch(this, () -> {
            renderConnectionBar();
            // a request of the page was answered before a new try of the bar
            if (mainState.getStartUp().changed(ConnectionMonitor.INSTANCE.getState(), isAppLocked()))
                finishOfflineStart();
            return Unit.INSTANCE;
        }, () -> {
            reconnect();
            return Unit.INSTANCE;
        });
        renderConnectionBar();
    }

    /** A new try of the bar, or Domoticz answers again, while the app was locked. */
    private boolean reconnectWaits;

    /** Loads again for the bar; behind the lock this waits for the unlock. */
    private void reconnect() {
        reconnectWaits = isAppLocked();
        if (reconnectWaits)
            return;
        if (mainState.getStartUp().getOffline())
            finishOfflineStart();
        else
            refreshFragment();
    }

    /** Runs the start-up again, one at a time. */
    private void finishOfflineStart() {
        if (!mainState.getStartUp().getRunning())
            GetDomoticzAuthAndConfig();
    }

    /** Domoticz may have answered a page behind the lock, after which nothing changes any more. */
    private void finishAfterUnlock() {
        if (mainState.getStartUp().unlocked(ConnectionMonitor.INSTANCE.getState()))
            finishOfflineStart();
    }

    /**
     * The start-up failed with [error]. When Domoticz was only not reached, the page opens with the last known list of
     * the server; else, and with nothing to show, [otherwise] runs.
     */
    private void startFailed(Exception error, Runnable otherwise) {
        if (isDestroyed())
            return;
        configException = error;
        mainState.getStartUp().failed(ConnectionMonitor.INSTANCE.getState());
        ServerInfo server = StaticHelper.getServerUtil(this).getActiveServer();
        Runnable errorPage = () -> {
            mainState.getStartUp().errorPage();
            otherwise.run();
            showPausedNotice();
        };
        if (server == null || !OfflineStart.unreached(error,
                new SessionUtil(this).getSecondFactor(server.getServerName()) == TwoFactor.State.NEEDED)) {
            errorPage.run();
            return;
        }
        // the list is there already, and the user may have gone on to another page
        if (mainState.getStartUp().getOffline())
            return;
        String page = fromShortcut && latestFragment != null ? latestFragment.getClass().getName()
                : restoreFragmentName != null ? restoreFragmentName : mSharedPrefs.getStartupScreenFragment();
        String cacheKey = OfflineStart.cacheKey(page);
        ConfigInfo config = server.getConfigInfo(this);
        if (cacheKey == null || config == null) {
            errorPage.run();
            return;
        }
        SerializableManager.readSerializedObject(this, ListCache.key(this, cacheKey),
                new TypeToken<ArrayList<Object>>() {
                }.getType(), (SerializableManager.JsonCacheCallback<ArrayList<Object>>) list -> {
                    if (isFinishing() || isDestroyed())
                        return;
                    if (list == null || list.isEmpty()) {
                        errorPage.run();
                        return;
                    }
                    mainState.getStartUp().openedOffline();
                    mConfigInfo = config;
                    // a rotation keeps the list, behind the lock it starts over
                    if (!fullReload)
                        mainState.setConfig(config);
                    drawNavigationMenu(config);
                    if (!fromShortcut) {
                        restoreFragmentName = null;
                        changeFragment(page, true);
                    }
                    ConnectionMonitor.INSTANCE.listKept();
                    showPausedNotice();
                });
    }

    /** The bar under the app bar which says that Domoticz cannot be reached. */
    private void renderConnectionBar() {
        View bar = findViewById(R.id.connection_bar);
        if (bar == null)
            return;
        bar.findViewById(R.id.connection_retry).setOnClickListener(v -> ConnectionMonitor.INSTANCE.retry());
        ConnectionBar.INSTANCE.render(bar, ConnectionBarModel.Companion.of(ConnectionMonitor.INSTANCE.getState(), isAppLocked(),
                latestFragment instanceof nl.hnogames.domoticz.fragments.Error,
                nl.hnogames.domoticz.ui.connection.KeptList.INSTANCE.getPages().ageInView(),
                nl.hnogames.domoticz.ui.connection.KeptList.INSTANCE.getPages().staleInView()));
    }

    /**
     * Leaving the foreground for real (not a rotation/recreate, and no other activity of the app
     * took over) requires the lock again. The flag lives in the ViewModel, so it also holds when
     * the activity is recreated while in the background.
     */
    @Override
    protected void onStop() {
        super.onStop();
        ConnectionMonitor.INSTANCE.unwatch(this);
        if (!isChangingConfigurations() && !AppController.isAppInForeground()
                && mSharedPrefs != null && mSharedPrefs.isStartupSecurityEnabled()) {
            mainState.setAuthPending(true);
            authPromptRequested = false;
            nl.hnogames.domoticz.ui.signin.SignIn.lock(this);
        }
    }

    /** Called by the lifecycle tracker on a return from the background: prompts only if the lock is needed. */
    public void authenticateUser() {
        if (!mainState.getAuthPending() || authPromptRequested)
            return;
        if (mSharedPrefs.isStartupSecurityEnabled()) {
            authPromptRequested = true;
            biometricPrompt.authenticate(promptInfo);
        }
    }

    private final OnBackPressedCallback backCallback = new OnBackPressedCallback(true) {
        @Override
        public void handleOnBackPressed() {
            handleBack(this);
        }
    };

    //handle the back press :D close the drawer first and if the drawer is closed close the activity
    private void handleBack(OnBackPressedCallback callback) {
        if (drawerLayout != null && drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START);
        } else if (sidePane == null || !sidePane.onBack()) {
            if (stackFragments == null || stackFragments.size() <= 1) {
                // nothing left to pop: let the system handle it (finish the activity)
                callback.setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                callback.setEnabled(true);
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
        else if (feature == Feature.SPEECH) {
            if (mainState.getAuthPending()) {
                // the permission dialog stopped the activity, so the app lock is still to come: open the sheet after unlock
                listenPending = true;
                listenRequestedAt = SystemClock.elapsedRealtime();
                maybeStartListen();
            } else {
                SpeechSheet.show(getSupportFragmentManager());
            }
        }
    }
}
