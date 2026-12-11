
package nl.hnogames.domoticz.fragments;

import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.billing.EntitlementRepository;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.RequiresApi;
import androidx.recyclerview.widget.ItemTouchHelper;

import com.afollestad.materialdialogs.DialogAction;
import com.google.android.material.snackbar.Snackbar;
import com.google.common.reflect.TypeToken;
import com.rubengees.easyheaderfooteradapter.EasyHeaderFooterAdapter;
import com.skydoves.colorpickerview.ColorPickerDialog;
import com.skydoves.colorpickerview.listeners.ColorEnvelopeListener;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.ui.DeviceDetailDialogs;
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
import nl.hnogames.domoticz.helpers.MarginItemDecoration;
import nl.hnogames.domoticz.helpers.SimpleItemTouchHelperCallback;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.interfaces.switchesClickListener;
import nl.hnogames.domoticz.ui.DeviceInfoDialog;
import nl.hnogames.domoticz.ui.PasswordDialog;
import nl.hnogames.domoticz.ui.RGBWWColorPickerDialog;
import nl.hnogames.domoticz.ui.ScheduledTemperatureDialog;
import nl.hnogames.domoticz.ui.SecurityPanelDialog;
import nl.hnogames.domoticz.ui.SunriseInfoDialog;
import nl.hnogames.domoticz.ui.TemperatureDialog;
import nl.hnogames.domoticz.ui.WWColorPickerDialog;
import nl.hnogames.domoticz.utils.CameraUtil;
import nl.hnogames.domoticz.utils.SerializableManager;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Containers.PlanInfo;
import nl.hnogames.domoticzapi.Containers.SunRiseInfo;
import nl.hnogames.domoticzapi.Containers.UserInfo;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver;
import nl.hnogames.domoticzapi.Interfaces.PlansReceiver;
import nl.hnogames.domoticzapi.Interfaces.SunRiseReceiver;
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver;

public class Dashboard extends DomoticzDashboardFragment implements DomoticzFragmentListener,
        switchesClickListener {

    public static final String PERMANENT_OVERRIDE = "PermanentOverride";
    public static final String AUTO = "Auto";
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
    private boolean itemDecorationAdded = false;

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        onAttachFragment(this);
        super.onActivityCreated(savedInstanceState);
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        onAttachFragment(this);
        mContext = context;
        setActionbar(getString(R.string.title_dashboard));
        setSortFab(true);
    }

    @Override
    public View onCreateView(LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {
        View view = super.onCreateView(inflater, container, savedInstanceState);
        lySortDevices.setVisibility(View.VISIBLE);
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

    @Override
    public void onDestroyView() {
        if (mItemTouchHelper != null)
            mItemTouchHelper.attachToRecyclerView(null);
        if (adapter != null)
            adapter.onDestroy();
        // The view is recreated with a new RecyclerView: adapter, touch helper and decoration must be rebuilt for it.
        adapter = null;
        mItemTouchHelper = null;
        itemDecorationAdded = false;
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
                        mItemTouchHelper = new ItemTouchHelper(new SimpleItemTouchHelperCallback(adapter, isTablet || !mSharedPrefs.showDashboardAsList()));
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

    private void processDevices(ArrayList<DevicesInfo> devicesInfos) {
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
        } else {
            final ArrayList<DevicesInfo> supportedSwitches = new ArrayList<>();
            final List<Integer> appSupportedSwitchesValues = StaticHelper.getDomoticz(mContext).getSupportedSwitchesValues();
            final List<String> appSupportedSwitchesNames = StaticHelper.getDomoticz(mContext).getSupportedSwitchesNames();

            for (DevicesInfo mExtendedStatusInfo : extendedStatusSwitches) {
                String name = mExtendedStatusInfo.getName();
                int switchTypeVal = mExtendedStatusInfo.getSwitchTypeVal();
                String switchType = mExtendedStatusInfo.getSwitchType();

                if (!name.startsWith(Domoticz.HIDDEN_CHARACTER) &&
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
                        setClockLayout(mSunRiseInfo);
                        setSunChip(mSunRiseInfo);
                    }

                    @Override
                    public void onError(Exception error) {
                    }
                });
            } else {
                hideSunChip();
            }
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
        if (switches == null)
            return;
        if (getView() != null) {
            try {
                final switchesClickListener listener = this;
                if (adapter == null) {
                    adapter = new DashboardAdapter(mContext, getServerUtil(), switches, listener);
                    adapter.setSparkVisibleGate(() -> isResumed() && getUserVisibleHint());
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

                if (!isTablet && !itemDecorationAdded) {
                    gridView.addItemDecoration(new MarginItemDecoration(20));
                    itemDecorationAdded = true;
                }

                if (mItemTouchHelper == null) {
                    mItemTouchHelper = new ItemTouchHelper(new SimpleItemTouchHelperCallback(adapter, isTablet || !mSharedPrefs.showDashboardAsList()));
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
            busy = false;
            super.showSpinner(false);
            // a favourite changed on another screen while this fetch ran: its answer may predate the change
            if (stale && getView() != null)
                processDashboard();
        }
    }

    private void showInfoDialog(final DevicesInfo mSwitch, int idx) {
        if (mSwitch != null) {
            DeviceInfoDialog infoDialog = new DeviceInfoDialog(
                    mContext,
                    StaticHelper.getDomoticz(mContext),
                    mSwitch,
                    R.layout.dialog_switch_info);
            infoDialog.setIdx(String.valueOf(mSwitch.getIdx()));
            try {
                if (mSwitch != null && !UsefulBits.isEmpty(mSwitch.getSubType()))
                    infoDialog.setColorLight(mSwitch.getSubType().startsWith(DomoticzValues.Device.SubType.Name.RGB) || mSwitch.getSubType().startsWith(DomoticzValues.Device.SubType.Name.WW));
            } catch (Exception ex) {
                ex.printStackTrace();
            }
            infoDialog.setLastUpdate(mSwitch.getLastUpdate());
            infoDialog.setSignalLevel(String.valueOf(mSwitch.getSignalLevel()));
            infoDialog.setBatteryLevel(String.valueOf(mSwitch.getBatteryLevel()));
            infoDialog.setIsFavorite(mSwitch.getFavoriteBoolean());
            infoDialog.show();
            infoDialog.onDismissListener((isChanged, isFavorite) -> {
                if (isChanged)
                    changeFavorite(mSwitch, isFavorite);
            });
        } else if (idx == -9999) {
            StaticHelper.getDomoticz(mContext).getSunRise(new SunRiseReceiver() {
                @Override
                public void onReceive(SunRiseInfo mSunRiseInfo) {
                    (new SunriseInfoDialog(mContext, mSunRiseInfo)).show();
                }

                @Override
                public void onError(Exception error) {
                }
            });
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

        if (isFavorite) {
            UsefulBits.showSnackbar(mContext, frameLayout, mSwitch.getName() + " " + mContext.getString(R.string.favorite_added), Snackbar.LENGTH_SHORT);
            if (getActivity() instanceof MainActivity)
                ((MainActivity) getActivity()).Talk(R.string.favorite_added);
        } else {
            UsefulBits.showSnackbar(mContext, frameLayout, mSwitch.getName() + " " + mContext.getString(R.string.favorite_removed), Snackbar.LENGTH_SHORT);
            if (getActivity() instanceof MainActivity)
                ((MainActivity) getActivity()).Talk(R.string.favorite_removed);
        }

        int jsonAction;
        int jsonUrl = DomoticzValues.Json.Url.Set.FAVORITE;

        if (isFavorite) jsonAction = DomoticzValues.Device.Favorite.ON;
        else jsonAction = DomoticzValues.Device.Favorite.OFF;

        if (mSwitch.getType().equals(DomoticzValues.Scene.Type.GROUP) || mSwitch.getType().equals(DomoticzValues.Scene.Type.SCENE)) {
            jsonUrl = DomoticzValues.Json.Url.Set.SCENEFAVORITE;
        }

        StaticHelper.getDomoticz(mContext).setAction(mSwitch.getIdx(), jsonUrl, jsonAction, 0, null, new setCommandReceiver() {
            @Override
            public void onReceiveResult(String result) {
                if (result.contains("WRONG CODE")) {
                    mSwitch.setFavoriteBoolean(!isFavorite);
                    refreshCard(mSwitch);
                    UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                    if (getActivity() instanceof MainActivity)
                        ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                } else if (DomoticzValues.Result.ERROR.equalsIgnoreCase(result)) {
                    mSwitch.setFavoriteBoolean(!isFavorite);
                    refreshCard(mSwitch);
                    UsefulBits.showSnackbar(mContext, frameLayout, R.string.error_favorite, Snackbar.LENGTH_SHORT);
                    if (getActivity() instanceof MainActivity)
                        ((MainActivity) getActivity()).Talk(R.string.error_favorite);
                } else {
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
            }

            @Override
            public void onError(Exception error) {
                mSwitch.setFavoriteBoolean(!isFavorite);
                refreshCard(mSwitch);
                UsefulBits.showSnackbar(mContext, frameLayout, R.string.error_favorite, Snackbar.LENGTH_SHORT);
                if (getActivity() instanceof MainActivity)
                    ((MainActivity) getActivity()).Talk(R.string.error_favorite);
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
        if (checked) {
            if (getActivity() instanceof MainActivity)
                ((MainActivity) getActivity()).Talk(R.string.switch_on);
            UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.switch_on) + ": " + clickedSwitch.getName(), Snackbar.LENGTH_SHORT);
        } else {
            if (getActivity() instanceof MainActivity)
                ((MainActivity) getActivity()).Talk(R.string.switch_off);
            UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.switch_off) + ": " + clickedSwitch.getName(), Snackbar.LENGTH_SHORT);
        }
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

            StaticHelper.getDomoticz(mContext).setAction(idx, jsonUrl, jsonAction, 0, password, new setCommandReceiver() {
                @Override

                public void onReceiveResult(String result) {
                    if (result.contains("WRONG CODE")) {
                        refreshCard(clickedSwitch);
                        UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                        if (getActivity() instanceof MainActivity)
                            ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                    } else {
                        successHandling(result, false);
                        if (!DomoticzValues.Result.ERROR.equalsIgnoreCase(result))
                            DeviceStateUpdater.applySwitch(clickedSwitch, checked);
                        refreshCard(clickedSwitch);
                    }
                }

                @Override

                public void onError(Exception error) {
                    refreshCard(clickedSwitch);
                    if (!UsefulBits.isEmpty(password)) {
                        UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                        if (getActivity() instanceof MainActivity)
                            ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                    } else {
                        UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_no_rights, Snackbar.LENGTH_SHORT);
                        if (getActivity() instanceof MainActivity)
                            ((MainActivity) getActivity()).Talk(R.string.security_no_rights);
                    }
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
        if (checked) {
            if (getActivity() instanceof MainActivity)
                ((MainActivity) getActivity()).Talk(R.string.switch_on);
            UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.switch_on) + ": " + clickedSwitch.getName(), Snackbar.LENGTH_SHORT);
        } else {
            if (getActivity() instanceof MainActivity)
                ((MainActivity) getActivity()).Talk(R.string.switch_off);
            UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.switch_off) + ": " + clickedSwitch.getName(), Snackbar.LENGTH_SHORT);
        }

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

        StaticHelper.getDomoticz(mContext).setAction(idx, jsonUrl, jsonAction, 0, password, new setCommandReceiver() {
            @Override

            public void onReceiveResult(String result) {
                if (result.contains("WRONG CODE")) {
                    refreshCard(clickedSwitch);
                    UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                    if (getActivity() instanceof MainActivity)
                        ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                } else {
                    successHandling(result, false);
                    if (!DomoticzValues.Result.ERROR.equalsIgnoreCase(result))
                        if (isScene)
                            DeviceStateUpdater.applySwitch(clickedSwitch, checked);
                        else
                            clickedSwitch.setSwitchedOn(checked);
                    refreshCard(clickedSwitch);
                }
            }

            @Override

            public void onError(Exception error) {
                refreshCard(clickedSwitch);
                if (!UsefulBits.isEmpty(password)) {
                    UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                    if (getActivity() instanceof MainActivity)
                        ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                } else {
                    UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_no_rights, Snackbar.LENGTH_SHORT);
                    if (getActivity() instanceof MainActivity)
                        ((MainActivity) getActivity()).Talk(R.string.security_no_rights);
                }
            }
        });
    }

    @Override
    public void onLogButtonClick(DevicesInfo device) {
        DeviceDetailDialogs.showLogs(mContext, frameLayout, getActivity(), device);
    }

    @Override
    public void onLikeButtonClick(DevicesInfo device, boolean checked) {
        changeFavorite(device, checked);
    }

    @Override
    public void onColorButtonClick(final DevicesInfo device) {
        if (device.getSubType().contains(DomoticzValues.Device.SubType.Name.WW) && device.getSubType().contains(DomoticzValues.Device.SubType.Name.RGB)) {
            RGBWWColorPickerDialog colorDialog = new RGBWWColorPickerDialog(mContext,
                    device.getIdx());
            colorDialog.show();
            colorDialog.onDismissListener(new RGBWWColorPickerDialog.DismissListener() {
                @Override
                public void onDismiss(final int value, final boolean isRGB) {
                    if (device.isProtected()) {
                        PasswordDialog passwordDialog = new PasswordDialog(
                                mContext, StaticHelper.getDomoticz(mContext));
                        passwordDialog.show();
                        passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
                            @Override
                            public void onDismiss(String password) {
                                if (!isRGB)
                                    setKelvinColor(value, device, password, true);
                                else
                                    setRGBColor(value, device, password, true);
                            }

                            @Override
                            public void onCancel() {
                            }
                        });
                    } else {
                        if (!isRGB)
                            setKelvinColor(value, device, null, true);
                        else
                            setRGBColor(value, device, null, true);
                    }
                }

                @Override
                public void onChangeRGBColor(int color) {
                    if (!device.isProtected())
                        setRGBColor(color, device, null, false);
                }

                @Override
                public void onChangeKelvinColor(int kelvin) {
                    if (!device.isProtected())
                        setKelvinColor(kelvin, device, null, false);
                }
            });
        } else if (device.getSubType().startsWith(DomoticzValues.Device.SubType.Name.WW)) {
            WWColorPickerDialog colorDialog = new WWColorPickerDialog(mContext,
                    device.getIdx());
            colorDialog.show();
            colorDialog.onDismissListener(new WWColorPickerDialog.DismissListener() {
                @Override
                public void onDismiss(final int kelvin) {
                    if (device.isProtected()) {
                        PasswordDialog passwordDialog = new PasswordDialog(
                                mContext, StaticHelper.getDomoticz(mContext));
                        passwordDialog.show();
                        passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
                            @Override
                            public void onDismiss(String password) {
                                setKelvinColor(kelvin, device, password, true);
                            }

                            @Override
                            public void onCancel() {
                            }
                        });
                    } else
                        setKelvinColor(kelvin, device, null, true);
                }

                @Override
                public void onChangeColor(int kelvin) {
                    if (!device.isProtected())
                        setKelvinColor(kelvin, device, null, false);
                }
            });
        } else {
            ColorPickerDialog.Builder builder = new ColorPickerDialog.Builder(getContext());
            builder.setTitle(getString(R.string.choose_color));
            builder.setPositiveButton(getString(R.string.ok), (ColorEnvelopeListener) (envelope, fromUser) -> {
                if (device.isProtected()) {
                    PasswordDialog passwordDialog = new PasswordDialog(
                            mContext, StaticHelper.getDomoticz(mContext));
                    passwordDialog.show();
                    passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
                        @Override
                        public void onDismiss(String password) {
                            setRGBColor(envelope.getColor(), device, password, true);
                        }

                        @Override
                        public void onCancel() {
                        }
                    });
                } else
                    setRGBColor(envelope.getColor(), device, null, true);
            });
            builder.setNegativeButton(getString(R.string.cancel), (dialogInterface, i) -> dialogInterface.dismiss());
            builder.show();
        }
    }

    private void setKelvinColor(int kelvin, final DevicesInfo device, final String password, final boolean selected) {
        StaticHelper.getDomoticz(mContext).setAction(device.getIdx(),
                DomoticzValues.Json.Url.Set.KELVIN,
                DomoticzValues.Device.Dimmer.Action.KELVIN,
                kelvin,
                password,
                new setCommandReceiver() {
                    @Override

                    public void onReceiveResult(String result) {
                        if (result.contains("WRONG CODE")) {
                            UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                            if (getActivity() instanceof MainActivity)
                                ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                        } else {
                            if (selected) {
                                UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.color_set) + ": " + device.getName(), Snackbar.LENGTH_SHORT);
                                if (getActivity() instanceof MainActivity)
                                    ((MainActivity) getActivity()).Talk(R.string.color_set);
                            }
                        }
                    }

                    @Override

                    public void onError(Exception error) {
                        if (selected) {
                            if (!UsefulBits.isEmpty(password)) {
                                UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                                if (getActivity() instanceof MainActivity)
                                    ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                            } else {
                                UsefulBits.showSnackbar(mContext, frameLayout, R.string.error_color, Snackbar.LENGTH_SHORT);
                                if (getActivity() instanceof MainActivity)
                                    ((MainActivity) getActivity()).Talk(R.string.error_color);
                            }
                        }
                    }
                });
    }

    private void setRGBColor(int selectedColor, final DevicesInfo device, final String password, final boolean selected) {
        double[] hsv = UsefulBits.rgb2hsv(Color.red(selectedColor), Color.green(selectedColor), Color.blue(selectedColor));
        if (hsv == null || hsv.length <= 0)
            return;

        if (selected) {
            Log.v(TAG, "Selected HVS Color: h:" + hsv[0] + " v:" + hsv[1] + " s:" + hsv[2] + " color: " + selectedColor);
            addDebugText("Selected HVS Color: h:" + hsv[0] + " v:" + hsv[1] + " s:" + hsv[2] + " color: " + selectedColor);
        }

        boolean isWhite = false;
        long hue = Math.round(hsv[0]);
        if (selectedColor == -1) {
            isWhite = true;
        }
        StaticHelper.getDomoticz(mContext).setRGBColorAction(device.getIdx(),
                DomoticzValues.Json.Url.Set.RGBCOLOR,
                hue,
                device.getLevel(),
                isWhite,
                password,
                new setCommandReceiver() {
                    @Override

                    public void onReceiveResult(String result) {
                        if (selected) {
                            UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.color_set) + ": " + device.getName(), Snackbar.LENGTH_SHORT);
                            if (getActivity() instanceof MainActivity)
                                ((MainActivity) getActivity()).Talk(R.string.color_set);
                        }
                    }

                    @Override

                    public void onError(Exception error) {
                        if (selected) {
                            if (!UsefulBits.isEmpty(password)) {
                                UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                                if (getActivity() instanceof MainActivity)
                                    ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                            } else {
                                UsefulBits.showSnackbar(mContext, frameLayout, R.string.error_color, Snackbar.LENGTH_SHORT);
                                if (getActivity() instanceof MainActivity)
                                    ((MainActivity) getActivity()).Talk(R.string.error_color);
                            }
                        }
                    }
                });
    }

    @Override
    public void onTimerButtonClick(DevicesInfo device) {
        DeviceDetailDialogs.showTimers(mContext, frameLayout, getActivity(), device);
    }

    @Override
    public void onNotificationButtonClick(DevicesInfo device) {
        DeviceDetailDialogs.showNotifications(mContext, frameLayout, getActivity(), device);
    }

    @Override
    public void onThermostatClick(final DevicesInfo device) {
        addDebugText("onThermostatClick");
        if (device != null) {
            TemperatureDialog tempDialog = new TemperatureDialog(mContext, device.getSetPoint(), device.hasStep(), device.getStep(),
                    device.hasMax(), device.getMax(), device.hasMin(), device.getMin(), device.getVUnit());
            tempDialog.onDismissListener((newSetPoint, dialogAction) -> {
                addDebugText("Set idx " + device.getIdx() + " to " + newSetPoint);
                if (dialogAction == DialogAction.POSITIVE) {
                    if (device.isProtected()) {
                        PasswordDialog passwordDialog = new PasswordDialog(
                                mContext, StaticHelper.getDomoticz(mContext));
                        passwordDialog.show();
                        passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
                            @Override
                            public void onDismiss(final String password) {
                                int jsonUrl = DomoticzValues.Json.Url.Set.TEMP;
                                int action = DomoticzValues.Device.Thermostat.Action.PLUS;
                                if (newSetPoint < device.getSetPoint())
                                    action = DomoticzValues.Device.Thermostat.Action.MIN;
                                StaticHelper.getDomoticz(mContext).setAction(device.getIdx(), jsonUrl, action, newSetPoint, password,
                                        new setCommandReceiver() {
                                            @Override
                                            public void onReceiveResult(String result) {
                                                if (result.contains("WRONG CODE")) {
                                                    UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                                                    if (getActivity() instanceof MainActivity)
                                                        ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                                                } else {
                                                    successHandling(result, false);
                                                    processDashboard();
                                                }
                                            }

                                            @Override
                                            public void onError(Exception error) {
                                                UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                                                if (getActivity() instanceof MainActivity)
                                                    ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                                            }
                                        });
                            }

                            @Override
                            public void onCancel() {
                            }
                        });
                    } else {
                        int jsonUrl = DomoticzValues.Json.Url.Set.TEMP;
                        int action = DomoticzValues.Device.Thermostat.Action.PLUS;
                        if (newSetPoint < device.getSetPoint())
                            action = DomoticzValues.Device.Thermostat.Action.MIN;
                        StaticHelper.getDomoticz(mContext).setAction(device.getIdx(), jsonUrl, action, newSetPoint, null,
                                new setCommandReceiver() {
                                    @Override
                                    public void onReceiveResult(String result) {
                                        if (result.contains("WRONG CODE")) {
                                            UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                                            if (getActivity() instanceof MainActivity)
                                                ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                                        } else {
                                            successHandling(result, false);
                                            processDashboard();
                                        }
                                    }

                                    @Override
                                    public void onError(Exception error) {
                                        UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_no_rights, Snackbar.LENGTH_SHORT);
                                        if (getActivity() instanceof MainActivity)
                                            ((MainActivity) getActivity()).Talk(R.string.security_no_rights);
                                    }
                                });
                    }
                }
            });
            tempDialog.show();
        }
    }

    @Override

    public void onSetTemperatureClick(final DevicesInfo device) {
        addDebugText("onSetTemperatureClick");
        if (device != null) {
            final setCommandReceiver commandReceiver = new setCommandReceiver() {
                @Override
                public void onReceiveResult(String result) {
                    successHandling(result, false);
                    processDashboard();
                }

                @Override
                public void onError(Exception error) {
                    errorHandling(error);
                }
            };

            final boolean evohomeZone = "evohome".equals(device.getHardwareName());
            TemperatureDialog tempDialog;
            if (evohomeZone) {
                tempDialog = new ScheduledTemperatureDialog(
                        mContext,
                        device.getSetPoint(), device.hasStep(),
                        device.getStep(), device.hasMax(), device.getMax(), device.hasMin(), device.getMin(),
                        !AUTO.equalsIgnoreCase(device.getStatus()), device.getVUnit());
            } else {
                tempDialog = new TemperatureDialog(mContext, device.getSetPoint(), device.hasStep(), device.getStep(),
                        device.hasMax(), device.getMax(), device.hasMin(), device.getMin(), device.getVUnit());
            }

            tempDialog.onDismissListener((newSetPoint, dialogAction) -> {
                if (dialogAction == DialogAction.POSITIVE) {
                    addDebugText("Set idx " + device.getIdx() + " to " + newSetPoint);

                    String params = "&setpoint=" + newSetPoint +
                            "&mode=" + PERMANENT_OVERRIDE;

                    // add query parameters
                    StaticHelper.getDomoticz(mContext).setDeviceUsed(device.getIdx(), device.getName(), device.getDescription(), params, commandReceiver);
                } else if (dialogAction == DialogAction.NEUTRAL && evohomeZone) {
                    addDebugText("Set idx " + device.getIdx() + " to Auto");

                    String params = "&setpoint=" + newSetPoint +
                            "&mode=" + AUTO;

                    // add query parameters
                    StaticHelper.getDomoticz(mContext).setDeviceUsed(device.getIdx(), device.getName(), device.getDescription(), params, commandReceiver);
                } else {
                    addDebugText("Not updating idx " + device.getIdx());
                }
            });

            tempDialog.show();
        }
    }

    @Override

    public void onSecurityPanelButtonClick(DevicesInfo device) {
        SecurityPanelDialog securityDialog = new SecurityPanelDialog(
                mContext, StaticHelper.getDomoticz(mContext),
                device);
        securityDialog.show();
        securityDialog.onDismissListener(() -> {
            processDashboard();//refresh
        });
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

    public boolean onItemLongClicked(DevicesInfo device) {
        showInfoDialog(device, device.getIdx());
        return true;
    }

    @Override
    public void onCameraFullScreenClick(DevicesInfo device, String name) {
        CameraUtil.ProcessImage(mContext, device.getCameraIdx(), name);
    }

    @Override
    public void OnModeChanged(DevicesInfo utility, int mode, String modeName) {
        UserInfo user = getCurrentUser(mContext, StaticHelper.getDomoticz(mContext));
        if (user != null && user.getRights() <= 0) {
            UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.security_no_rights), Snackbar.LENGTH_SHORT);
            if (getActivity() instanceof MainActivity)
                ((MainActivity) getActivity()).Talk(R.string.security_no_rights);
            refreshFragment();
            return;
        }

        addDebugText("OnModeChanged");
        addDebugText("Set idx " + utility.getIdx() + " to " + modeName);
        if (utility.isProtected()) {
            PasswordDialog passwordDialog = new PasswordDialog(
                    mContext, StaticHelper.getDomoticz(mContext));
            passwordDialog.show();
            passwordDialog.onDismissListener(new PasswordDialog.DismissListener() {
                @Override
                public void onDismiss(String password) {
                    SetThermostatMode(utility, mode, password);
                }

                @Override
                public void onCancel() {
                }
            });
        } else {
            SetThermostatMode(utility, mode, null);
        }
    }

    private void SetThermostatMode(DevicesInfo utility, int mode, String password) {
        StaticHelper.getDomoticz(mContext).setAction(utility.getIdx(),
                DomoticzValues.Json.Url.Set.THERMOSTAT,
                DomoticzValues.Device.Thermostat.Action.TMODE,
                mode,
                password,
                new setCommandReceiver() {
                    @Override
                    public void onReceiveResult(String result) {
                        if (result.contains("WRONG CODE")) {
                            UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                            if (getActivity() instanceof MainActivity)
                                ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                        } else {
                            successHandling(result, false);
                            processDashboard();
                        }
                    }

                    @Override
                    public void onError(Exception error) {
                        errorHandling(error);
                    }
                });
    }

    private void setState(final DevicesInfo device, int state, final String password) {
        StaticHelper.getDomoticz(mContext).setModalAction(device.getIdx(),
                state,
                1,
                password,
                new setCommandReceiver() {
                    @Override

                    public void onReceiveResult(String result) {
                        UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.state_set) + ": " + device.getName(), Snackbar.LENGTH_SHORT);
                        if (getActivity() instanceof MainActivity)
                            ((MainActivity) getActivity()).Talk(R.string.state_set);
                        processDashboard();
                    }

                    @Override

                    public void onError(Exception error) {
                        if (!UsefulBits.isEmpty(password)) {
                            UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                            if (getActivity() instanceof MainActivity)
                                ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                        } else {
                            UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_no_rights, Snackbar.LENGTH_SHORT);
                            if (getActivity() instanceof MainActivity)
                                ((MainActivity) getActivity()).Talk(R.string.security_no_rights);
                        }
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
        UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(messageRes) + ": " + clickedSwitch.getName(), Snackbar.LENGTH_SHORT);
        if (getActivity() instanceof MainActivity)
            ((MainActivity) getActivity()).Talk(messageRes);
        refreshCard(clickedSwitch);

        int jsonUrl = DomoticzValues.Json.Url.Set.SWITCHES;
        StaticHelper.getDomoticz(mContext).setAction(clickedSwitch.getIdx(), jsonUrl, jsonAction, 0, password, new setCommandReceiver() {
            @Override

            public void onReceiveResult(String result) {
                if (result.contains("WRONG CODE")) {
                    previous.restore();
                    refreshCard(clickedSwitch);
                    UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                    if (getActivity() instanceof MainActivity)
                        ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                } else {
                    successHandling(result, false);
                    if (DomoticzValues.Result.ERROR.equalsIgnoreCase(result))
                        previous.restore();
                    refreshCard(clickedSwitch);
                }
            }

            @Override
            public void onError(Exception error) {
                previous.restore();
                refreshCard(clickedSwitch);
                if (!UsefulBits.isEmpty(password)) {
                    UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                    if (getActivity() instanceof MainActivity)
                        ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                } else {
                    UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_no_rights, Snackbar.LENGTH_SHORT);
                    if (getActivity() instanceof MainActivity)
                        ((MainActivity) getActivity()).Talk(R.string.security_no_rights);
                }
            }
        });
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
            UsefulBits.showSnackbar(mContext, frameLayout, text, Snackbar.LENGTH_SHORT);
            if (getActivity() instanceof MainActivity)
                ((MainActivity) getActivity()).Talk(text);
            int jsonUrl = DomoticzValues.Json.Url.Set.SWITCHES;
            int jsonAction = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL;

            StaticHelper.getDomoticz(mContext).setAction(clickedSwitch.getIdx(), jsonUrl, jsonAction, !selector ? (value) : (value) + 10, password, new setCommandReceiver() {
                @Override

                public void onReceiveResult(String result) {
                    if (result.contains("WRONG CODE")) {
                        refreshCard(clickedSwitch);
                        UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                        if (getActivity() instanceof MainActivity)
                            ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                    } else {
                        successHandling(result, false);
                        if (!DomoticzValues.Result.ERROR.equalsIgnoreCase(result)) {
                            // what the server now has, so the card keeps what the user set
                            if (selector) {
                                DeviceStateUpdater.applySelector(clickedSwitch, value + 10, AndroidLabelSource.INSTANCE);
                            } else {
                                DeviceStateUpdater.applyLevel(clickedSwitch, value, DeviceStateUpdater.levelMax(clickedSwitch));
                            }
                        }
                        refreshCard(clickedSwitch);
                    }
                }

                @Override

                public void onError(Exception error) {
                    refreshCard(clickedSwitch);
                    if (!UsefulBits.isEmpty(password)) {
                        UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_wrong_code, Snackbar.LENGTH_SHORT);
                        if (getActivity() instanceof MainActivity)
                            ((MainActivity) getActivity()).Talk(R.string.security_wrong_code);
                    } else {
                        UsefulBits.showSnackbar(mContext, frameLayout, R.string.security_no_rights, Snackbar.LENGTH_SHORT);
                        if (getActivity() instanceof MainActivity)
                            ((MainActivity) getActivity()).Talk(R.string.security_no_rights);
                    }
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
                        Intent intent = new Intent(mContext, PlanActivity.class);
                        intent.putExtra("PLANNAME", selectedPlan.getName());
                        intent.putExtra("PLANID", selectedPlan.getIdx());
                        startActivity(intent);
                    });
                    planList.setAdapter(planAdapter);
                    planList.setVisibility(View.VISIBLE);
                } else {
                    planAdapter.setData(plans);
                    planAdapter.notifyDataSetChanged();
                }
                if (state != null) {
                    planList.getLayoutManager().onRestoreInstanceState(state);
                }
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        }
    }

    public void GetDevices() {
        SerializableManager.readSerializedObject(mContext, "Devices", new TypeToken<ArrayList<DevicesInfo>>() {
        }.getType(), (SerializableManager.JsonCacheCallback<ArrayList<DevicesInfo>>) devices -> {
            if (devices != null)
                processDevices(devices);
            try {
                StaticHelper.getDomoticz(mContext).getDevices(new DevicesReceiver() {
                    @Override
                    public void onReceiveDevices(ArrayList<DevicesInfo> devices1) {
                        SerializableManager.saveSerializable(mContext, devices1, "Devices");
                        processDevices(devices1);
                    }

                    @Override
                    public void onReceiveDevice(DevicesInfo mDevicesInfo) {
                    }

                    @Override
                    public void onError(Exception error) {
                        errorHandling(error);
                    }
                }, planID, null);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });

        if (mSharedPrefs.addPlansToDashboard() && planID <= 0) {
            SerializableManager.readSerializedObject(mContext, "Plans", new TypeToken<ArrayList<PlanInfo>>() {
            }.getType(), (SerializableManager.JsonCacheCallback<ArrayList<PlanInfo>>) plans -> {
                if (plans != null)
                    processPlans(plans);

                try {
                    StaticHelper.getDomoticz(mContext).getPlans(new PlansReceiver() {
                        @Override
                        public void OnReceivePlans(ArrayList<PlanInfo> plans) {
                            SerializableManager.saveSerializable(mContext, plans, "Plans");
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