
package nl.hnogames.domoticz.fragments;

import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.billing.EntitlementRepository;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.RequiresApi;
import androidx.recyclerview.widget.ItemTouchHelper;

import com.google.android.material.snackbar.Snackbar;
import com.google.common.reflect.TypeToken;
import com.rubengees.easyheaderfooteradapter.EasyHeaderFooterAdapter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.ui.Haptics;
import nl.hnogames.domoticz.ui.device.card.TakenMarks;
import nl.hnogames.domoticz.ui.message.Resend;
import nl.hnogames.domoticz.ui.message.RetryCommand;
import nl.hnogames.domoticz.ui.message.TryAgain;
import nl.hnogames.domoticz.ui.message.CommandAnswer;
import nl.hnogames.domoticz.ui.message.CommandFailure;
import nl.hnogames.domoticz.ui.message.CommandFailures;
import nl.hnogames.domoticz.ui.device.history.DeviceHistory;
import nl.hnogames.domoticz.ui.device.AndroidLabelSource;
import nl.hnogames.domoticz.ui.device.DeviceKey;
import nl.hnogames.domoticz.ui.device.card.BlindActions;
import nl.hnogames.domoticz.ui.device.card.DeviceCardModels;
import nl.hnogames.domoticz.ui.device.card.DeviceStateUpdater;
import nl.hnogames.domoticz.ui.device.card.SwitchPolarity;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;
import nl.hnogames.domoticz.PlanActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.adapters.DashboardAdapter;
import nl.hnogames.domoticz.adapters.SmallPlansAdapter;
import nl.hnogames.domoticz.app.DomoticzDashboardFragment;
import nl.hnogames.domoticz.helpers.SimpleItemTouchHelperCallback;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.ui.device.detail.DetailIntent;
import nl.hnogames.domoticz.ui.device.detail.DetailLookup;
import nl.hnogames.domoticz.ui.device.detail.DetailObservers;
import nl.hnogames.domoticz.ui.device.color.ColorCommands;
import nl.hnogames.domoticz.ui.device.color.ColorDeviceSync;
import nl.hnogames.domoticz.ui.device.color.ColorLightHost;
import nl.hnogames.domoticz.ui.device.color.ColorValue;
import nl.hnogames.domoticz.ui.device.color.ColorLightSheet;
import nl.hnogames.domoticz.ui.device.detail.DeviceDetailHost;
import nl.hnogames.domoticz.ui.device.detail.DeviceDetailSheet;
import nl.hnogames.domoticz.interfaces.switchesClickListener;
import nl.hnogames.domoticz.ui.PasswordDialog;
import nl.hnogames.domoticz.ui.ThermostatCommands;
import nl.hnogames.domoticz.ui.device.range.RangeEditorHost;
import nl.hnogames.domoticz.ui.device.security.SecurityPanelHost;
import nl.hnogames.domoticz.ui.device.security.SecurityPanelSheet;
import nl.hnogames.domoticz.ui.filterbar.FilterSet;
import nl.hnogames.domoticz.utils.CameraUtil;
import nl.hnogames.domoticz.utils.SerializableManager;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Containers.PlanInfo;
import nl.hnogames.domoticzapi.Containers.SunRiseInfo;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver;
import nl.hnogames.domoticzapi.Interfaces.PlansReceiver;
import nl.hnogames.domoticzapi.Interfaces.SunRiseReceiver;

public class Dashboard extends DomoticzDashboardFragment implements DomoticzFragmentListener,
        switchesClickListener, DeviceDetailHost, ColorLightHost, SecurityPanelHost, RangeEditorHost {

    private static final String TAG = Dashboard.class.getSimpleName();
    private final int planID = 0;
    private final String planName = "";
    private Context mContext;
    private DashboardAdapter adapter;
    private SmallPlansAdapter planAdapter;
    private ArrayList<DevicesInfo> extendedStatusSwitches;
    private Parcelable state = null;
    private boolean busy = false;
    private String filter = "";
    private ItemTouchHelper mItemTouchHelper;

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        attachListener(this);
        super.onActivityCreated(savedInstanceState);
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        SecurityPanelSheet.listen(this, this::processDashboard);//refresh after the security sheet
        attachListener(this);
        mContext = context;
        setActionbar(getString(R.string.title_dashboard));
    }

    @Override
    public View onCreateView(LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {
        View view = super.onCreateView(inflater, container, savedInstanceState);
        showFilterChips(FilterSet.DEVICE);
        return view;
    }

    @Override
    public void refreshFragment() {
        startSwipeRefreshing();
        //setGridViewLayout();
        processDashboard();
    }

    /** Set when a favourite changed on another screen (Plan); the next onResume refetches, see {@link #markStale}. */
    private static volatile boolean stale = false;

    /**
     * Called by a screen that changed a favourite while the Dashboard sits underneath (PlanActivity): the Dashboard
     * is not recreated when that screen closes, so it refetches on its next resume. A Dashboard that is created
     * later loads fresh anyway.
     */
    public static void markStale() {
        stale = true;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // a new Dashboard loads fresh anyway; without this its first onResume would fetch a second time
        stale = false;
    }

    @Override
    public void setUserVisibleHint(boolean isVisibleToUser) {
        super.setUserVisibleHint(isVisibleToUser);
        // a ViewPager page that becomes the current one: its sparklines were held back while it was a neighbour
        if (isVisibleToUser && adapter != null)
            adapter.refreshSparks();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (adapter != null)
            adapter.refreshSparks();
        if (stale && getView() != null && !busy)
            processDashboard();
    }

    // region device detail host

    /** Lives as long as the fragment and is attached to each adapter, so an open detail sheet keeps its subscription. */
    private final DetailObservers detailObservers = new DetailObservers();

    @Override
    public DetailLookup detailLookup(DeviceKey key) {
        return adapter == null ? DetailLookup.Loading.INSTANCE : adapter.lookup(key);
    }

    @Override
    public void onDetailIntent(DeviceKey key, DetailIntent intent) {
        if (adapter != null)
            adapter.onDetailIntent(key, intent);
    }

    @Override
    public DetailObservers detailObservers() {
        return detailObservers;
    }

    @Override
    public boolean detailClosesWhenUnfavorited() {
        return true;
    }

    @Override
    public void onDetailsRequested(DevicesInfo device) {
        if (device != null)
            DeviceDetailSheet.show(this, DeviceCardModels.keyOf(device));
    }

    // endregion

    @Override
    public void onDestroyView() {
        if (mItemTouchHelper != null)
            mItemTouchHelper.attachToRecyclerView(null);
        if (adapter != null)
            adapter.onDestroy();
        // The view is recreated with a new RecyclerView: adapter, touch helper and decoration must be rebuilt for it.
        adapter = null;
        planAdapter = null; // the room chips go into the new view's bar
        detailObservers.reset();
        mItemTouchHelper = null;
        super.onDestroyView();
    }

    @Override
    public void Filter(String text) {
        filter = text;
        try {
            if (adapter != null) {
                if (UsefulBits.isEmpty(text) &&
                        (UsefulBits.isEmpty(planName) || planName.length() <= 0) &&
                        (UsefulBits.isEmpty(super.getSort()) || super.getSort().equals(mContext.getString(R.string.filterOn_all))) &&
                        mSharedPrefs.enableCustomSorting() && !mSharedPrefs.isCustomSortingLocked()) {
                    if (mItemTouchHelper == null) {
                        mItemTouchHelper = new ItemTouchHelper(new SimpleItemTouchHelperCallback(adapter, adapter::onHoldReleased));
                    }
                    mItemTouchHelper.attachToRecyclerView(gridView);
                    adapter.setDragEnabled(true);
                } else {
                    if (mItemTouchHelper != null)
                        mItemTouchHelper.attachToRecyclerView(null);
                    adapter.setDragEnabled(false);
                }
                adapter.getFilter().filter(text);
                adapter.notifyDataSetChanged();
            }
            super.Filter(text);
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    @Override
    public void onConnectionOk() {
        super.showSpinner(true);

        if (getView() != null) {
            if (planName != null && planName.length() > 0)
                setActionbar(planName);
            processDashboard();
        }
    }

    @Override
    public void onConnectionFailed() {
        processDashboard(); //load from cache
    }

    private void processDashboard() {
        stale = false;
        try {
            busy = true;
            if (extendedStatusSwitches != null && extendedStatusSwitches.size() > 0) {
                state = gridView.getLayoutManager().onSaveInstanceState();
            }
            startSwipeRefreshing();

            GetDevices();
        } catch (Exception ex) {
        }
    }

    private List<DevicesInfo> processDevices(ArrayList<DevicesInfo> devicesInfos) {
        try {
            return processDevicesInner(devicesInfos);
        } catch (Exception ex) {
            Log.e("Devices", "processDevices failed", ex);
            busy = false;
            if (mSwipeRefreshLayout != null)
                mSwipeRefreshLayout.setRefreshing(false);
            if (getView() != null)
                super.showSpinner(false);
            return Collections.emptyList();
        }
    }

    /** The rows which the page now shows, without the ad. */
    private List<DevicesInfo> processDevicesInner(ArrayList<DevicesInfo> devicesInfos) {
        extendedStatusSwitches = new ArrayList<>();
        for (DevicesInfo switchInfo : devicesInfos) {
            successHandling(switchInfo.toString(), false);
            if (this.planID <= 0) {
                if (switchInfo.getFavoriteBoolean()) {//only favorites
                    extendedStatusSwitches.add(switchInfo);     // Add to array
                }
            } else {
                extendedStatusSwitches.add(switchInfo);
            }
        }
        if (extendedStatusSwitches.size() <= 0) {
            setMessage(mContext.getString(R.string.no_data_on_domoticz));
            hideSunChip();
            busy = false;
            if (mSwipeRefreshLayout != null)
                mSwipeRefreshLayout.setRefreshing(false);
            super.showSpinner(false);
            if (stale && getView() != null)
                processDashboard();
            return Collections.emptyList();
        } else {
            final ArrayList<DevicesInfo> supportedSwitches = new ArrayList<>();
            final List<Integer> appSupportedSwitchesValues = StaticHelper.getDomoticz(mContext).getSupportedSwitchesValues();
            final List<String> appSupportedSwitchesNames = StaticHelper.getDomoticz(mContext).getSupportedSwitchesNames();

            for (DevicesInfo mExtendedStatusInfo : extendedStatusSwitches) {
                String name = mExtendedStatusInfo.getName();
                int switchTypeVal = mExtendedStatusInfo.getSwitchTypeVal();
                String switchType = mExtendedStatusInfo.getSwitchType();

                if ((name == null || !name.startsWith(Domoticz.HIDDEN_CHARACTER)) &&
                        (appSupportedSwitchesValues.contains(switchTypeVal) && appSupportedSwitchesNames.contains(switchType)) ||
                        UsefulBits.isEmpty(switchType)) {
                    if (UsefulBits.isEmpty(super.getSort()) || super.getSort().equals(mContext.getString(R.string.filterOn_all))) {
                        supportedSwitches.add(mExtendedStatusInfo);
                    } else {
                        if (mContext != null) {
                            if (getActivity() instanceof MainActivity)
                                ((MainActivity) getActivity()).Talk(mContext.getString(R.string.filter_on) + ": " + super.getSort());
                            if ((super.getSort().equals(mContext.getString(R.string.filterOn_on)) && mExtendedStatusInfo.getStatusBoolean()) &&
                                    StaticHelper.getDomoticz(mContext).isOnOffSwitch(mExtendedStatusInfo)) {
                                supportedSwitches.add(mExtendedStatusInfo);
                            }
                            if ((super.getSort().equals(mContext.getString(R.string.filterOn_off)) && !mExtendedStatusInfo.getStatusBoolean()) &&
                                    StaticHelper.getDomoticz(mContext).isOnOffSwitch(mExtendedStatusInfo)) {
                                supportedSwitches.add(mExtendedStatusInfo);
                            }
                            if (super.getSort().equals(mContext.getString(R.string.filterOn_static)) &&
                                    !StaticHelper.getDomoticz(mContext).isOnOffSwitch(mExtendedStatusInfo)) {
                                supportedSwitches.add(mExtendedStatusInfo);
                            }
                        }
                    }
                } else {
                    Log.i("Devices", "Not suported device.");
                }
            }
            createListView(AddAdsDevice(supportedSwitches));

            if (mSharedPrefs.addClockToDashboard() && (UsefulBits.isEmpty(super.getSort()) || super.getSort().equals(mContext.getString(R.string.filterOn_all))) && planID <= 0) {
                StaticHelper.getDomoticz(mContext).getSunRise(new SunRiseReceiver() {
                    @Override
                    public void onReceive(SunRiseInfo mSunRiseInfo) {
                        setSunChip(mSunRiseInfo);
                    }

                    @Override
                    public void onError(Exception error) {
                        hideSunChip();
                    }
                });
            } else {
                hideSunChip();
            }
            return supportedSwitches;
        }
    }

    private ArrayList<DevicesInfo> AddAdsDevice(ArrayList<DevicesInfo> supportedSwitches) {
        ArrayList<DevicesInfo> result = AdSlot.withAd(supportedSwitches, EntitlementRepository.showAds(),
                d -> AdSlot.isAd(d.getIdx()),
                () -> {
                    DevicesInfo adView = new DevicesInfo();
                    adView.setIdx(AdSlot.ADS_IDX);
                    adView.setName("Ads");
                    adView.setType("advertisement");
                    adView.setDescription("Advertisement");
                    adView.setFavoriteBoolean(true);
                    adView.setIsProtected(false);
                    adView.setStatusBoolean(false);
                    return adView;
                });
        return result;
    }

    // add dynamic list view
    private void createListView(ArrayList<DevicesInfo> switches) {
        busy = false; // clear on every exit path, even when the view is gone
        if (switches == null)
            return;
        if (getView() != null) {
            try {
                final switchesClickListener listener = this;
                if (adapter == null) {
                    adapter = new DashboardAdapter(mContext, getServerUtil(), switches, listener);
                    adapter.setSparkVisibleGate(() -> isResumed() && getUserVisibleHint());
                    adapter.setDetailObservers(detailObservers);
                    EasyHeaderFooterAdapter easyHeaderFooterAdapter = new EasyHeaderFooterAdapter(adapter);
                    easyHeaderFooterAdapter.setHeader(headerLayout);
                    gridView.setAdapter(easyHeaderFooterAdapter);
                } else {
                    adapter.setData(switches);
                    adapter.notifyDataSetChanged();
                }
                if (state != null) {
                    gridView.getLayoutManager().onRestoreInstanceState(state);
                }

                if (mItemTouchHelper == null) {
                    mItemTouchHelper = new ItemTouchHelper(new SimpleItemTouchHelperCallback(adapter, adapter::onHoldReleased));
                }
                if ((UsefulBits.isEmpty(planName) || planName.length() <= 0) &&
                        (UsefulBits.isEmpty(super.getSort()) || super.getSort().equals(mContext.getString(R.string.filterOn_all))) &&
                        mSharedPrefs.enableCustomSorting() && !mSharedPrefs.isCustomSortingLocked()) {
                    mItemTouchHelper.attachToRecyclerView(gridView);
                    adapter.setDragEnabled(true);
                } else {
                    if (mItemTouchHelper != null)
                        mItemTouchHelper.attachToRecyclerView(null);
                    adapter.setDragEnabled(false);
                }

                mSwipeRefreshLayout.setRefreshing(false);
                mSwipeRefreshLayout.setOnRefreshListener(() -> processDashboard());

                gridView.setLayoutManager(mLayoutManager);
            } catch (Exception ex) {
                ex.printStackTrace();
            }

            this.Filter(filter);
            super.showSpinner(false);
            // a favourite changed on another screen while this fetch ran: its answer may predate the change
            if (stale && getView() != null)
                processDashboard();
        }
    }

    private void changeFavorite(final DevicesInfo mSwitch, final boolean isFavorite) {
        if (busy) {
            refreshCard(mSwitch);
            return;
        }

        addDebugText("changeFavorite");
        addDebugText("Set idx " + mSwitch.getIdx() + " favorite to " + isFavorite);

        // show the new state at once; reverted when the server does not take it
        if (adapter != null)
            adapter.setFavorite(DeviceCardModels.keyOf(mSwitch), isFavorite);


        int jsonAction;
        int jsonUrl = DomoticzValues.Json.Url.Set.FAVORITE;

        if (isFavorite) jsonAction = DomoticzValues.Device.Favorite.ON;
        else jsonAction = DomoticzValues.Device.Favorite.OFF;

        if (mSwitch.getType().equals(DomoticzValues.Scene.Type.GROUP) || mSwitch.getType().equals(DomoticzValues.Scene.Type.SCENE)) {
            jsonUrl = DomoticzValues.Json.Url.Set.SCENEFAVORITE;
        }

        final Resend resend = TryAgain.sending(mContext, mSwitch, RetryCommand.FAVORITE,
                () -> changeFavorite(mSwitch, isFavorite));
        StaticHelper.getDomoticz(mContext).setAction(mSwitch.getIdx(), jsonUrl, jsonAction, 0, null, new CommandAnswer() {
            @Override
            protected void taken(String result) {
                Haptics.taken(getActivity(), frameLayout, mContext.getString(isFavorite ? R.string.favorite_added : R.string.favorite_removed));
                successHandling(result, false);
                mSwitch.setFavoriteBoolean(isFavorite);
                // the list may hold a newer object than mSwitch after a refresh
                DevicesInfo current = findCurrent(mSwitch);
                if (current != null && current != mSwitch)
                    current.setFavoriteBoolean(isFavorite);
                if (!isFavorite)
                    processDashboard();   // a removed favourite leaves the page
                else
                    refreshCard(mSwitch);
            }

            @Override
            protected void failed(CommandFailure failure) {
                mSwitch.setFavoriteBoolean(!isFavorite);
                commandFailed(mSwitch, failure, R.string.error_favorite, resend);
            }
        });
    }

    @Override

    public void onSwitchClick(DevicesInfo device, final boolean checked) {
        if (busy) {
            refreshCard(device);
            return;
        }
        addDebugText("onSwitchClick");
        addDebugText("Set idx " + device + " to " + checked);
        final DevicesInfo clickedSwitch = device;
        if (clickedSwitch.isProtected()) {
            PasswordDialog passwordDialog = new PasswordDialog(
                    mContext, StaticHelper.getDomoticz(mContext));
            passwordDialog.show();
            passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
                @Override

                public void onDismiss(String password) {
                    toggleSwitch(clickedSwitch, checked, password);
                }

                @Override
                public void onCancel() {
                    refreshCard(clickedSwitch);
                }
            });
        } else {
            toggleSwitch(clickedSwitch, checked, null);
        }
    }

    private void toggleSwitch(DevicesInfo clickedSwitch, boolean checked, final String password) {
        int idx = clickedSwitch.getIdx();
        if (clickedSwitch.getIdx() > 0) {
            int jsonAction;
            int jsonUrl = DomoticzValues.Json.Url.Set.SWITCHES;
            if (clickedSwitch.getType().equals(DomoticzValues.Scene.Type.GROUP) || clickedSwitch.getType().equals(DomoticzValues.Scene.Type.SCENE)) {
                jsonUrl = DomoticzValues.Json.Url.Set.SCENES;
                if (checked) jsonAction = DomoticzValues.Scene.Action.ON;
                else jsonAction = DomoticzValues.Scene.Action.OFF;
            } else {
                jsonAction = SwitchPolarity.wireAction(clickedSwitch.getSwitchTypeVal(), checked);
            }

            final Resend resend = TryAgain.sending(mContext, clickedSwitch, RetryCommand.SWITCH,
                    () -> toggleSwitch(clickedSwitch, checked, null));
            StaticHelper.getDomoticz(mContext).setAction(idx, jsonUrl, jsonAction, 0, password, new CommandAnswer() {
                @Override
                protected void taken(String result) {
                    Haptics.taken(getActivity(), frameLayout, mContext.getString(checked ? R.string.switch_on : R.string.switch_off), mContext.getString(checked ? R.string.announce_on : R.string.announce_off));
                    successHandling(result, false);
                    DeviceStateUpdater.applySwitch(clickedSwitch, checked);
                    refreshCard(clickedSwitch);
                }

                @Override
                protected void failed(CommandFailure failure) {
                    commandFailed(clickedSwitch, failure, 0, resend);
                }
            });
        }
    }

    @Override
    public void onButtonClick(DevicesInfo device, final boolean checked) {
        if (busy) {
            refreshCard(device);
            return;
        }

        addDebugText("onButtonClick");
        addDebugText("Set idx " + device.getIdx() + " to " + (checked ? "ON" : "OFF"));
        final DevicesInfo clickedSwitch = device;
        if (clickedSwitch.isProtected()) {
            PasswordDialog passwordDialog = new PasswordDialog(
                    mContext, StaticHelper.getDomoticz(mContext));
            passwordDialog.show();
            passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
                @Override

                public void onDismiss(String password) {
                    toggleButton(clickedSwitch, checked, password);
                }

                @Override
                public void onCancel() {
                    refreshCard(clickedSwitch);
                }
            });
        } else
            toggleButton(clickedSwitch, checked, null);
    }

    private void toggleButton(DevicesInfo clickedSwitch, boolean checked, final String password) {

        int idx = clickedSwitch.getIdx();
        int jsonAction;
        int jsonUrl = DomoticzValues.Json.Url.Set.SWITCHES;
        final boolean isScene = clickedSwitch.getType().equals(DomoticzValues.Scene.Type.GROUP) || clickedSwitch.getType().equals(DomoticzValues.Scene.Type.SCENE);

        if (checked) jsonAction = DomoticzValues.Device.Switch.Action.ON;
        else jsonAction = DomoticzValues.Device.Switch.Action.OFF;

        if (isScene) {
            jsonUrl = DomoticzValues.Json.Url.Set.SCENES;
            if (checked) jsonAction = DomoticzValues.Scene.Action.ON;
            else jsonAction = DomoticzValues.Scene.Action.OFF;
        }

        final Resend resend = TryAgain.sending(mContext, clickedSwitch, RetryCommand.PUSH,
                () -> { });
        StaticHelper.getDomoticz(mContext).setAction(idx, jsonUrl, jsonAction, 0, password, new CommandAnswer() {
            @Override
            protected void taken(String result) {
                Haptics.taken(getActivity(), frameLayout, mContext.getString(checked ? R.string.switch_on : R.string.switch_off), mContext.getString(checked ? R.string.announce_on : R.string.announce_off));
                TakenMarks.taken(DeviceCardModels.keyOf(clickedSwitch));
                successHandling(result, false);
                if (isScene)
                        DeviceStateUpdater.applySwitch(clickedSwitch, checked);
                    else
                        clickedSwitch.setSwitchedOn(checked);
                refreshCard(clickedSwitch);
            }

            @Override
            protected void failed(CommandFailure failure) {
                commandFailed(clickedSwitch, failure, 0, resend);
            }
        });
    }

    @Override
    public void onLogButtonClick(DevicesInfo device) {
        DeviceHistory.showLog(this, device);
    }

    @Override
    public void onLikeButtonClick(DevicesInfo device, boolean checked) {
        changeFavorite(device, checked);
    }

    @Override
    public void onColorPreset(final DevicesInfo device, final int value, final boolean kelvin) {
        if (device == null || !colorCommands().allowed())
            return;
        // a protected lamp asks for its password in send(); a colour the server takes is recorded there
        colorCommands().send(device, kelvin ? new ColorValue.Kelvin(value) : new ColorValue.Rgb(value), true, null, null);
    }

    @Override
    public void onColorButtonClick(final DevicesInfo device) {
        if (device == null || !colorCommands().allowed())
            return;
        ColorLightSheet.show(this, device.getIdx());
    }

    @Override
    public DevicesInfo securityPanelDevice(int idx) {
        return colorLightDevice(idx);
    }

    @Override
    public DevicesInfo colorLightDevice(int idx) {
        return adapter == null ? null : adapter.colorLightDevice(idx);
    }

    @Override
    public ColorDeviceSync colorSync() {
        return adapter;
    }

    @Override
    public DevicesInfo rangeDevice(int idx) {
        return colorLightDevice(idx);
    }

    @Override
    public ColorDeviceSync rangeSync() {
        return adapter;
    }

    private ColorCommands colorCommands;

    /** The colour commands of the colour sheet, shared with the other device pages. */
    @Override
    public ColorCommands colorCommands() {
        if (colorCommands == null) {
            colorCommands = new ColorCommands(mContext, () -> frameLayout, this::getActivity,
                    () -> getCurrentUser(mContext, StaticHelper.getDomoticz(mContext)),
                    () -> adapter,
                    () -> {
                        refreshFragment();
                        return kotlin.Unit.INSTANCE;
                    });
        }
        return colorCommands;
    }

    @Override
    public void onTimerButtonClick(DevicesInfo device) {
        DeviceHistory.showTimers(this, device);
    }

    @Override
    public void onNotificationButtonClick(DevicesInfo device) {
        DeviceHistory.showNotifications(this, device);
    }

    @Override
    public void onSetpointChange(DevicesInfo device, double value, boolean evohome) {
        if (device == null || Double.isNaN(value))
            return;
        addDebugText("onSetpointChange");
        thermostatCommands().setpoint(device, value, evohome);
    }

    @Override
    public void onFollowSchedule(DevicesInfo device) {
        if (device == null)
            return;
        addDebugText("onFollowSchedule");
        thermostatCommands().followSchedule(device);
    }

    @Override

    public void onSecurityPanelButtonClick(DevicesInfo device) {
        SecurityPanelSheet.show(this, device.getIdx());
    }

    @Override

    public void onStateButtonClick(final DevicesInfo device, int itemsRes, final int[] stateIds) {
        DialogFactory.list(mContext, getString(R.string.choose_status),
                java.util.Arrays.<CharSequence>asList(mContext.getResources().getStringArray(itemsRes)), which -> {
                    if (device.isProtected()) {
                        PasswordDialog passwordDialog = new PasswordDialog(
                                mContext, StaticHelper.getDomoticz(mContext));
                        passwordDialog.show();
                        passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
                            @Override
                            public void onDismiss(String password) {
                                setState(device, stateIds[which], password);
                            }

                            @Override
                            public void onCancel() {
                            }
                        });
                    } else
                        setState(device, stateIds[which], null);
                });
    }

    @Override
    public void onSelectorChange(DevicesInfo device, int level) {
        onDimmerChange(device, level, true);
    }

    @Override

    public void onItemClicked(View v, int position) {
    }

    @Override
    public void onCameraFullScreenClick(DevicesInfo device, String name) {
        CameraUtil.ProcessImage(mContext, device.getCameraIdx(), name);
    }

    @Override
    public void OnModeChanged(DevicesInfo utility, int mode, String modeName) {
        addDebugText("OnModeChanged");
        addDebugText("Set idx " + utility.getIdx() + " to " + modeName);
        thermostatCommands().mode(utility, mode);
    }

    private ThermostatCommands thermostatCommands;

    /** The setpoint, evohome and mode commands, shared with the other device pages. */
    private ThermostatCommands thermostatCommands() {
        if (thermostatCommands == null) {
            thermostatCommands = new ThermostatCommands(mContext, () -> frameLayout, this::getActivity,
                    () -> getCurrentUser(mContext, StaticHelper.getDomoticz(mContext)),
                    result -> {
                        successHandling(result, false);
                        processDashboard();
                        return kotlin.Unit.INSTANCE;
                    },
                    () -> adapter,
                    () -> {
                        refreshFragment();
                        return kotlin.Unit.INSTANCE;
                    });
        }
        return thermostatCommands;
    }

    private void setState(final DevicesInfo device, int state, final String password) {
        // protected devices are never offered again, so the passcode is not kept
        final Resend resend = TryAgain.sending(mContext, device, RetryCommand.MODE, () -> setState(device, state, null));
        StaticHelper.getDomoticz(mContext).setModalAction(device.getIdx(),
                state,
                1,
                password,
                new CommandAnswer() {
            @Override
            protected void taken(String result) {
                Haptics.taken(getActivity(), frameLayout, mContext.getString(R.string.state_set), mContext.getString(R.string.announce_done));
                processDashboard();
            }

            @Override
            protected void failed(CommandFailure failure) {
                commandFailed(device, failure, 0, resend);
            }
        });
    }

    @Override
    public void onBlindClick(final DevicesInfo device, final int jsonAction) {
        if (busy) {
            refreshCard(device);
            return;
        }

        addDebugText("onBlindClick");
        addDebugText("Set idx " + device.getIdx() + " to " + jsonAction);
        final DevicesInfo clickedSwitch = device;
        if (clickedSwitch.isProtected()) {
            PasswordDialog passwordDialog = new PasswordDialog(
                    mContext, StaticHelper.getDomoticz(mContext));
            passwordDialog.show();
            passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
                @Override

                public void onDismiss(String password) {
                    setBlindState(clickedSwitch, jsonAction, password);
                }

                @Override
                public void onCancel() {
                    refreshCard(clickedSwitch);
                }
            });
        } else {
            setBlindState(clickedSwitch, jsonAction, null);
        }
    }

    private void setBlindState(final DevicesInfo clickedSwitch, final int jsonAction, final String password) {
        // the status is changed ahead of the answer; the old one is put back when the command does not go through.
        // refreshCard maps the device that is in the list now, so when a list refresh replaced this object meanwhile
        // the revert only touches the stale copy and the card shows the fresh data.
        final DeviceStateUpdater.Snapshot previous = DeviceStateUpdater.applyBlind(clickedSwitch, jsonAction);
        final int messageRes = BlindActions.isUp(jsonAction) ? R.string.blind_up
                : BlindActions.isDown(jsonAction) ? R.string.blind_down : R.string.blind_stop;
        final int announceRes = BlindActions.isUp(jsonAction) ? R.string.announce_blind_up
                : BlindActions.isDown(jsonAction) ? R.string.announce_blind_down : R.string.announce_blind_stopped;
        refreshCard(clickedSwitch);

        int jsonUrl = DomoticzValues.Json.Url.Set.SWITCHES;
        final Resend resend = TryAgain.sending(mContext, clickedSwitch,
                BlindActions.isStop(jsonAction) ? RetryCommand.BLIND_STOP : RetryCommand.BLIND,
                () -> setBlindState(clickedSwitch, jsonAction, null));
        StaticHelper.getDomoticz(mContext).setAction(clickedSwitch.getIdx(), jsonUrl, jsonAction, 0, password, new CommandAnswer() {
            @Override
            protected void taken(String result) {
                Haptics.taken(getActivity(), frameLayout, mContext.getString(messageRes), mContext.getString(announceRes));
                if (BlindActions.isStop(jsonAction))
                    TakenMarks.taken(DeviceCardModels.keyOf(clickedSwitch));
                successHandling(result, false);
                refreshCard(clickedSwitch);
            }

            @Override
            protected void failed(CommandFailure failure) {
                previous.restore();
                commandFailed(clickedSwitch, failure, 0, resend);
            }
        });
    }

    /** The card shows the device as it is, the failure is told and a command without an answer is checked. */
    private void commandFailed(DevicesInfo device, CommandFailure failure, int refused, Resend resend) {
        refreshCard(device);
        TryAgain.tell(getActivity(), mContext, frameLayout, failure, refused, device, resend);
        CommandFailures.reread(adapter, device, failure);
    }

    private void refreshCard(DevicesInfo device) {
        if (adapter != null)
            adapter.updateDevice(device);
    }

    /** The object the list holds for the same device or scene (it can be a newer one than the clicked one after a refresh). */
    private DevicesInfo findCurrent(DevicesInfo device) {
        if (extendedStatusSwitches == null)
            return null;
        DeviceKey key = DeviceCardModels.keyOf(device);
        for (DevicesInfo d : extendedStatusSwitches)
            if (key.equals(DeviceCardModels.keyOf(d)))
                return d;
        return null;
    }

    @Override
    public void onDimmerChange(DevicesInfo device, final int value, final boolean selector) {
        // the card debounces its level and can send it when it is detached, after this fragment is gone
        if (!isAdded() || mContext == null)
            return;
        if (busy) {
            refreshCard(device);
            return;
        }

        addDebugText("onDimmerChange for " + device.getIdx() + " to " + value);
        final DevicesInfo clickedSwitch = device;
        if (clickedSwitch.isProtected()) {
            PasswordDialog passwordDialog = new PasswordDialog(
                    mContext, StaticHelper.getDomoticz(mContext));
            passwordDialog.show();
            passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
                @Override

                public void onDismiss(String password) {
                    setDimmerState(clickedSwitch, value, selector, password);
                }

                @Override
                public void onCancel() {
                    refreshCard(clickedSwitch);
                }
            });
        } else {
            setDimmerState(clickedSwitch, value, selector, null);
        }
    }

    private void setDimmerState(DevicesInfo clickedSwitch, int value, final boolean selector, final String password) {
        if (clickedSwitch != null) {
            String text = String.format(mContext.getString(R.string.set_level_switch),
                    clickedSwitch.getName(),
                    !selector ? (value) : ((value) / 10) + 1);
            int jsonUrl = DomoticzValues.Json.Url.Set.SWITCHES;
            int jsonAction = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL;

            final Resend resend = TryAgain.sending(mContext, clickedSwitch,
                    selector ? RetryCommand.SELECTOR : RetryCommand.LEVEL,
                    () -> setDimmerState(clickedSwitch, value, selector, null));
            StaticHelper.getDomoticz(mContext).setAction(clickedSwitch.getIdx(), jsonUrl, jsonAction, !selector ? (value) : (value) + 10, password, new CommandAnswer() {
                @Override
                protected void taken(String result) {
                    Haptics.taken(getActivity(), frameLayout, text);
                    successHandling(result, false);
                    // what the server now has, so the card keeps what the user set
                    if (selector) {
                        DeviceStateUpdater.applySelector(clickedSwitch, value + 10, AndroidLabelSource.INSTANCE);
                    } else {
                        DeviceStateUpdater.applyLevel(clickedSwitch, value, DeviceStateUpdater.levelMax(clickedSwitch));
                    }
                    refreshCard(clickedSwitch);
                }

                @Override
                protected void failed(CommandFailure failure) {
                    commandFailed(clickedSwitch, failure, 0, resend);
                }
            });
        }
    }

    @Override
    public void onPause() {
        super.onPause();
    }

    @Override
    public void errorHandling(Exception error) {
        if (error != null) {
            // Let's check if were still attached to an activity
            if (isAdded()) {
                if (mSwipeRefreshLayout != null)
                    mSwipeRefreshLayout.setRefreshing(false);
                super.errorHandling(error);
            }
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private void processPlans(ArrayList<PlanInfo> plans) {
        if (plans == null)
            return;
        if (getView() != null) {
            try {
                if (planAdapter == null) {
                    planAdapter = new SmallPlansAdapter(plans, mContext);
                    planAdapter.setOnItemClickListener((position, v) -> {
                        PlanInfo selectedPlan = planAdapter.getData(position);
                        if (selectedPlan == null)
                            return;
                        Intent intent = new Intent(mContext, PlanActivity.class);
                        intent.putExtra("PLANNAME", selectedPlan.getName());
                        intent.putExtra("PLANID", selectedPlan.getIdx());
                        startActivity(intent);
                    });
                } else {
                    planAdapter.setData(plans);
                    planAdapter.notifyDataSetChanged();
                }
                setRoomChips(planAdapter);
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        }
    }

    public void GetDevices() {
        String cacheKey = nl.hnogames.domoticz.utils.ListCache.key(mContext, "Devices");
        SerializableManager.readSerializedWithAge(mContext, cacheKey, new TypeToken<ArrayList<DevicesInfo>>() {
        }.getType(), (SerializableManager.AgedCallback<ArrayList<DevicesInfo>>) (devices, savedAt) -> {
            if (devices != null) {
                nl.hnogames.domoticz.ui.connection.KeptList.cached(this, processDevices(devices), savedAt);
            }
            try {
                StaticHelper.getDomoticz(mContext).getDevices(new DevicesReceiver() {
                    @Override
                    public void onReceiveDevices(ArrayList<DevicesInfo> devices1) {
                        SerializableManager.saveSerializable(mContext, devices1, cacheKey);
                        // the rows on screen count, not the devices: an emptied list must not come back
                        nl.hnogames.domoticz.ui.connection.KeptList.fresh(Dashboard.this, processDevices(devices1));
                    }

                    @Override
                    public void onReceiveDevice(DevicesInfo mDevicesInfo) {
                    }

                    @Override
                    public void onError(Exception error) {
                        busy = false;
                        if (mSwipeRefreshLayout != null)
                            mSwipeRefreshLayout.setRefreshing(false);
                        Dashboard.this.showSpinner(false);
                        errorHandling(error);
                    }
                }, planID, null);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });

        if (mSharedPrefs.addPlansToDashboard() && planID <= 0) {
            String plansKey = nl.hnogames.domoticz.utils.ListCache.key(mContext, "Plans");
            SerializableManager.readSerializedObject(mContext, plansKey, new TypeToken<ArrayList<PlanInfo>>() {
            }.getType(), (SerializableManager.JsonCacheCallback<ArrayList<PlanInfo>>) plans -> {
                if (plans != null)
                    processPlans(plans);

                try {
                    StaticHelper.getDomoticz(mContext).getPlans(new PlansReceiver() {
                        @Override
                        public void OnReceivePlans(ArrayList<PlanInfo> plans) {
                            SerializableManager.saveSerializable(mContext, plans, plansKey);
                            processPlans(plans);
                        }

                        @Override
                        public void onError(Exception error) {
                        }
                    });
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });
        }
    }
}