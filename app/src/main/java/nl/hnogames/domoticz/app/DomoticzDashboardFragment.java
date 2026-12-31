
package nl.hnogames.domoticz.app;

import nl.hnogames.domoticz.ui.message.MessageKind;
import nl.hnogames.domoticz.ui.message.AppMessages;
import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;

import nl.hnogames.domoticz.ui.device.card.AdaptiveGridLayoutManager;
import nl.hnogames.domoticz.ui.device.card.TileSpanSizeLookup;
import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.PlanActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.adapters.SmallPlansAdapter;
import nl.hnogames.domoticz.ui.filterbar.ChipBar;
import nl.hnogames.domoticz.ui.filterbar.FilterKey;
import nl.hnogames.domoticz.ui.filterbar.FilterSet;
import nl.hnogames.domoticz.ui.device.detail.SheetShow;
import nl.hnogames.domoticz.ui.sun.SunChipState;
import nl.hnogames.domoticz.ui.sun.SunTimesSheet;
import nl.hnogames.domoticz.utils.ServerErrors;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticz.utils.ViewUtils;
import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Containers.SunRiseInfo;
import nl.hnogames.domoticzapi.Containers.UserInfo;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Utils.PhoneConnectionUtil;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

public class DomoticzDashboardFragment extends Fragment {
    public RecyclerView gridView;
    public SwipeRefreshLayout mSwipeRefreshLayout;
    public SharedPrefUtil mSharedPrefs;
    public PhoneConnectionUtil mPhoneConnectionUtil;
    public View frameLayout;
    public MaterialCardView bottomLayoutWrapper;
    public RecyclerView planList;
    public MaterialButton btnCheckSettings;
    public boolean isTablet = false;
    public boolean isPortrait = false;
    public boolean isAutoRefresh = false;
    public GridLayoutManager mLayoutManager;
    public LinearLayout headerLayout;
    private SunChipState sunChipState;
    private ChipBar chipBar;
    private FilterKey filterKey;
    private DomoticzFragmentListener listener;
    private String fragmentName;
    private TextView debugText;
    private boolean debug;
    private ViewGroup root;

    public DomoticzDashboardFragment() {
    }

    public void setTheme() {
        if (mSharedPrefs == null)
            mSharedPrefs = new SharedPrefUtil(getActivity());
    }

    /** The localized label of the selected filter chip, "" when the page has none. */
    public String getSort() {
        Context context = getContext();
        return filterKey == null || context == null ? "" : context.getString(filterKey.getLabel());
    }

    /** Shows the filter chips of [set] in the bar (single choice, "all" first); the choice is kept per page. */
    public void showFilterChips(FilterSet set) {
        if (chipBar == null)
            return;
        chipBar.setFilterSet(set);
        filterKey = chipBar.getSelectedKey();
    }

    /** Puts the room chips of [adapter] in the bar; the same adapter again changes nothing. */
    public void setRoomChips(SmallPlansAdapter adapter) {
        if (chipBar != null)
            chipBar.setRooms(adapter);
    }

    public ServerUtil getServerUtil() {
        return StaticHelper.getServerUtil(getContext());
    }

    public ConfigInfo getServerConfigInfo(Context context) {
        try {
            Activity activity = getActivity();
            if (activity instanceof MainActivity) {
                return ((MainActivity) getActivity()).getConfig();
            } else if (activity instanceof PlanActivity) {
                return ((PlanActivity) getActivity()).getConfig();
            } else return null;
        } catch (Exception ex) {
        }
        return null;
    }

    public UserInfo getCurrentUser(Context context, Domoticz domoticz) {
        try {
            ConfigInfo config = getServerConfigInfo(context);
            if (config != null) {
                for (UserInfo user : config.getUsers()) {
                    if (user.getUsername().equals(domoticz.getUserCredentials(Domoticz.Authentication.USERNAME)))
                        return user;
                }
            }
        } catch (Exception ex) {
        }
        return null;
    }

    public void initViews(View root) {
        gridView = root.findViewById(R.id.my_recycler_view);
        nl.hnogames.domoticz.utils.InsetsUtil.padBottomForHostedList(gridView);
        if (mSharedPrefs == null)
            mSharedPrefs = new SharedPrefUtil(getContext());

        setGridViewLayout();
        setPlanListLayout();
        mSwipeRefreshLayout = root.findViewById(R.id.swipe_refresh_layout);

        bottomLayoutWrapper = root.findViewById(R.id.bottomLayoutWrapper);
        if (getActivity() instanceof MainActivity)
            frameLayout = ((MainActivity) getActivity()).frameLayout;

        btnCheckSettings = root.findViewById(R.id.btnCheckSettings);
        if (btnCheckSettings != null) {
            btnCheckSettings.setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).OpenSettings();
                }
            });
        }

    }

    public void setGridViewLayout() {
        try {
            isPortrait = getContext().getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;

            if (getActivity() instanceof MainActivity) {
                isTablet = ViewUtils.isTablet(getContext());
            }
            Log.d("orientationchanged", "Event: setGridViewLayout Portrait:" + isPortrait + " Tablet:" + isTablet);

            gridView.setHasFixedSize(true);
            // minimal tiles in a grid whose column count follows the width (the list setting is not used here)
            float density = getContext().getResources().getDisplayMetrics().density;
            int pad = Math.round(8 * density);
            gridView.setPadding(pad, pad, pad, pad);
            gridView.setClipToPadding(false);
            mLayoutManager = new AdaptiveGridLayoutManager(getContext());
            TileSpanSizeLookup.install(mLayoutManager, gridView);
            gridView.setLayoutManager(mLayoutManager);
        } catch (Exception ignored) {
        }
    }

    public void setPlanListLayout() {
        planList = root.findViewById(R.id.planList);
        headerLayout = root.findViewById(R.id.headerLayout);
        chipBar = ChipBar.create(this, planList, true, key -> {
            filterKey = key;
            refreshFragment();
        }, this::showSunSheet);
    }

    /** Keeps the sun times of this fetch and shows them in the header chip. */
    public void setSunChip(SunRiseInfo sunriseInfo) {
        sunChipState = sunriseInfo == null ? null : SunChipState.from(sunriseInfo);
        refreshSunChip();
    }

    /** Rebinds the chip from the last fetch; "now" is the server time plus the time since that fetch. */
    public void refreshSunChip() {
        if (chipBar != null)
            chipBar.setSun(sunChipState, mSharedPrefs != null && mSharedPrefs.addClockToDashboard());
    }

    private void showSunSheet(SunChipState chip) {
        if (!isAdded() || getActivity() == null || getActivity().isFinishing() || getActivity().isDestroyed())
            return;
        androidx.fragment.app.FragmentManager fm = getChildFragmentManager();
        if (fm.isStateSaved() || fm.isDestroyed() || SheetShow.isOpen(fm, SunTimesSheet.TAG))
            return;
        SunTimesSheet sheet = SunTimesSheet.Companion.newInstance(chip.getTimes(), chip.nowMin());
        SheetShow.show(fm, sheet, SunTimesSheet.TAG);
    }

    /** The sun chip is not wanted on this screen (a plan, no data). */
    public void hideSunChip() {
        sunChipState = null;
        refreshSunChip();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshSunChip();
    }

    @Override
    public void onDestroyView() {
        if (chipBar != null) {
            chipBar.detach();
            chipBar = null;
        }
        super.onDestroyView();
    }

    @Override
    public View onCreateView(LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {
        root = (ViewGroup) inflater.inflate(R.layout.fragment_cameras, null);
        initViews(root);
        setTheme();
        return root;
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);

        mSharedPrefs = new SharedPrefUtil(getActivity());
        debug = mSharedPrefs.isDebugEnabled();

        if (debug)
            showDebugLayout();

        checkConnection();
    }

    /**
     * Connects to the attached fragment to cast the DomoticzFragmentListener to.
     * Throws ClassCastException if the fragment does not implement the DomoticzFragmentListener
     *
     * @param fragment fragment to cast the DomoticzFragmentListener to
     */
    public void attachListener(Fragment fragment) {
        // Also called by the framework for every child fragment (e.g. a bottom sheet): those are no listeners
        if (!(fragment instanceof DomoticzFragmentListener))
            return;
        fragmentName = fragment.toString();

        try {
            listener = (DomoticzFragmentListener) fragment;
        } catch (ClassCastException e) {
            throw new ClassCastException(
                    fragment + " must implement DomoticzFragmentListener");
        }
    }

    public void showSpinner(boolean show) {
        if (show) {
            if (gridView != null)
                gridView.setVisibility(View.GONE);
        } else {
            if (gridView != null)
                gridView.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Checks for a active connection
     */
    public void checkConnection() {
        if (listener == null) {
            List<Fragment> fragments = getFragmentManager().getFragments();
            attachListener(fragments.get(0) != null ? fragments.get(0) : fragments.get(1));
        }
        mPhoneConnectionUtil = new PhoneConnectionUtil(getContext());
        if (mPhoneConnectionUtil.isNetworkAvailable()) {
            addDebugText("Connection OK");
            listener.onConnectionOk();
        } else {
            listener.onConnectionFailed();
            showNotConnected();
        }
    }

    /**
     * Handles the success messages
     *
     * @param result Result text to handle
     */
    public void successHandling(String result, boolean displayToast) {
        if (result.equalsIgnoreCase(DomoticzValues.Result.ERROR))
            AppMessages.show(getActivity(), R.string.action_failed, MessageKind.ERROR);
        else if (result.equalsIgnoreCase(DomoticzValues.Result.OK)) {
            if (displayToast)
                AppMessages.show(getActivity(), R.string.action_success, MessageKind.SUCCESS);
        } else {
            if (displayToast)
                AppMessages.show(getActivity(), R.string.action_unknown, MessageKind.INFO);
        }
        if (debug) addDebugText("- Result: " + result);
    }

    /**
     * Handles the error messages
     *
     * @param error Exception
     */
    public void errorHandling(Exception error) {
        showSpinner(false);
        error.printStackTrace();
        String errorMessage = StaticHelper.getDomoticz(getActivity()).getErrorMessage(error);

        if (mPhoneConnectionUtil == null)
            mPhoneConnectionUtil = new PhoneConnectionUtil(getContext());
        if (nl.hnogames.domoticz.ui.connection.KeptList.keep(this, gridView, mSwipeRefreshLayout, error,
                mPhoneConnectionUtil.isNetworkAvailable()))
            return;
        if (mPhoneConnectionUtil.isNetworkAvailable()) {
            if (Domoticz.isMissingResult(error)) {
                setMessage(getString(R.string.no_data_on_domoticz));
            } else {
                setErrorMessage(ServerErrors.message(getContext(), error, errorMessage));
            }
        } else {
            if (frameLayout != null && !barTells()) {
                UsefulBits.showSnackbar(getContext(), frameLayout, R.string.error_notConnected, Snackbar.LENGTH_SHORT);
                if (getActivity() instanceof MainActivity)
                    ((MainActivity) getActivity()).Talk(R.string.error_notConnected);
            }
            // what is on screen stays; an empty screen gets the way on
            if (gridView == null || gridView.getAdapter() == null || gridView.getAdapter().getItemCount() == 0)
                showNotConnected();
        }
    }

    public void setActionbar(String title) {
        if (getActivity() instanceof MainActivity)
            ((MainActivity) getActivity()).setActionbar(title);
    }

    private void showNotConnected() {
        setErrorMessage(getString(R.string.error_notConnected));
        DomoticzRecyclerFragment.offerWayOn(root, getActivity(), btnCheckSettings);
    }

    private void setErrorMessage(String message) {
        if (debug) addDebugText(message);
        else {
            Logger(fragmentName, message);
            setErrorLayoutMessage(message);
        }
    }

    public void addDebugText(String text) {
        if (text != null && text.length() > 0) {
            Logger(fragmentName, text);
            if (debug) {
                if (debugText != null) {
                    String temp = debugText.getText().toString();
                    if (temp.isEmpty())
                        debugText.setText(text);
                    else {
                        temp = temp + "\n";
                        temp = temp + text;
                        debugText.setText(temp);
                    }
                } else throw new RuntimeException(
                        "Layout should have a TextView defined with the ID \"debugText\"");
            }
        }
    }

    private void setErrorLayoutMessage(String message) {
        hideListView();

        RelativeLayout errorLayout = root.findViewById(R.id.errorLayout);
        if (errorLayout != null) {
            errorLayout.setVisibility(View.VISIBLE);
            TextView errorTextMessage = root.findViewById(R.id.errorTextMessage);
            errorTextMessage.setText(message);
        } else throw new RuntimeException(
                "Layout should have a RelativeLayout defined with the ID of errorLayout");
    }

    public void setMessage(String message) {
        RelativeLayout errorLayout = root.findViewById(R.id.errorLayout);
        if (errorLayout != null) {
            errorLayout.setVisibility(View.VISIBLE);

            MaterialButton settingsButton = root.findViewById(R.id.btnCheckSettings);
            settingsButton.setVisibility(View.GONE);

            ImageView errorImage = root.findViewById(R.id.errorImage);
            errorImage.setVisibility(View.VISIBLE);

            TextView errorTextWrong = root.findViewById(R.id.errorTextWrong);
            errorTextWrong.setVisibility(View.GONE);

            TextView errorTextMessage = root.findViewById(R.id.errorTextMessage);
            errorTextMessage.setText(message);
        } else throw new RuntimeException(
                "Layout should have a RelativeLayout defined with the ID of errorLayout");
    }

    private void hideListView() {
        if (gridView != null) {
            gridView.setVisibility(View.GONE);
        } else throw new RuntimeException(
                "Layout should have a ListView defined with the ID of listView");
    }

    private void showDebugLayout() {
        try {
            if (root != null) {
                LinearLayout debugLayout = root.findViewById(R.id.debugLayout);
                if (debugLayout != null) {
                    debugLayout.setVisibility(View.VISIBLE);

                    debugText = root.findViewById(R.id.debugText);
                    if (debugText != null) {
                        debugText.setMovementMethod(new ScrollingMovementMethod());
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    public void Logger(String tag, String text) {
        if (!UsefulBits.isEmpty(tag) && !UsefulBits.isEmpty(text))
            Log.d(tag, text);
    }

    public void Filter(String text) {
    }

    public void refreshFragment() {
    }

    protected void startSwipeRefreshing() {
        if (!isAutoRefresh && mSwipeRefreshLayout != null)
            mSwipeRefreshLayout.setRefreshing(true);
    }

    /** The bar of the main screen says it already: no message and no speech on top of it. */
    private boolean barTells() {
        return getActivity() instanceof MainActivity && nl.hnogames.domoticz.ui.connection.ConnectionMonitor.tells();
    }
}