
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
import androidx.recyclerview.widget.StaggeredGridLayoutManager;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;

import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.PlanActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.ui.device.card.AdaptiveGridLayoutManager;
import nl.hnogames.domoticz.ui.device.card.TileSpanSizeLookup;
import nl.hnogames.domoticz.ui.filterbar.ChipBar;
import nl.hnogames.domoticz.ui.filterbar.FilterKey;
import nl.hnogames.domoticz.ui.filterbar.FilterSet;
import nl.hnogames.domoticz.utils.ServerErrors;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticz.utils.ViewUtils;
import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Containers.UserInfo;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Utils.PhoneConnectionUtil;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

public class DomoticzRecyclerFragment extends Fragment {

    public RecyclerView gridView;
    public SwipeRefreshLayout mSwipeRefreshLayout;
    public SharedPrefUtil mSharedPrefs;
    public PhoneConnectionUtil mPhoneConnectionUtil;
    public View frameLayout;
    public MaterialCardView bottomLayoutWrapper;
    public MaterialButton btnCheckSettings;
    public boolean isTablet = false;
    public boolean isPortrait = false;
    public boolean isAutoRefresh = false;
    private DomoticzFragmentListener listener;
    private String fragmentName;
    private TextView debugText;
    private boolean debug;
    private ViewGroup root;
    private ChipBar chipBar;
    private FilterKey filterKey;

    public DomoticzRecyclerFragment() {
    }

    public void setTheme() {
        if (mSharedPrefs == null)
            mSharedPrefs = new SharedPrefUtil(getActivity());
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
        } catch (Exception ignored) {
        }
        return null;
    }

    /** The localized label of the selected filter chip, "" when the page has none. */
    public String getSort() {
        Context context = getContext();
        return filterKey == null || context == null ? "" : context.getString(filterKey.getLabel());
    }

    /** Shows the filter chips of [set] in the pinned bar above the list (single choice, "all" first); the choice is kept per page. */
    public void showFilterChips(FilterSet set) {
        if (chipBar == null)
            return;
        chipBar.setFilterSet(set);
        filterKey = chipBar.getSelectedKey();
    }

    public ServerUtil getServerUtil() {
        return StaticHelper.getServerUtil(getContext());
    }

    public void initViews(View root) {
        gridView = root.findViewById(R.id.my_recycler_view);
        nl.hnogames.domoticz.utils.InsetsUtil.padBottomForHostedList(gridView);
        if (mSharedPrefs == null)
            mSharedPrefs = new SharedPrefUtil(getContext());
        setGridViewLayout();
        mSwipeRefreshLayout = root.findViewById(R.id.swipe_refresh_layout);

        if (getActivity() instanceof MainActivity)
            frameLayout = ((MainActivity) getActivity()).frameLayout;

        chipBar = ChipBar.create(this, root.findViewById(R.id.planList), false, key -> {
            filterKey = key;
            refreshFragment();
        }, state -> {
        });
        bottomLayoutWrapper = root.findViewById(R.id.bottomLayoutWrapper);

        btnCheckSettings = root.findViewById(R.id.btnCheckSettings);
        if (btnCheckSettings != null) {
            // Only the main screen can open the settings and reload after them
            if (getActivity() instanceof MainActivity)
                btnCheckSettings.setOnClickListener(v -> ((MainActivity) getActivity()).OpenSettings());
            else
                btnCheckSettings.setVisibility(View.GONE);
        }
    }

    public void setActionbar(String title) {
        if (getActivity() instanceof MainActivity)
            ((MainActivity) getActivity()).setActionbar(title);
    }

    public void setGridViewLayout() {
        try {
            if (getActivity().getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT)
                isPortrait = true;
            if (getActivity() instanceof MainActivity) {
                isTablet = ViewUtils.isTablet(getContext());
            }
            gridView.setLayoutManager(createLayoutManager());
            //gridView.setItemAnimator(new SlideInUpAnimator(new OvershootInterpolator(1f)));
        } catch (Exception ex) {
        }
    }

    /** The layout manager of the page: staggered columns by orientation and tablet; a page with tiles overrides it. */
    protected RecyclerView.LayoutManager createLayoutManager() {
        if (isTablet)
            return new StaggeredGridLayoutManager(isPortrait ? 2 : 3, StaggeredGridLayoutManager.VERTICAL);
        return new StaggeredGridLayoutManager(isPortrait ? 1 : 2, StaggeredGridLayoutManager.VERTICAL);
    }

    /**
     * The tile grid for a page of {@link DeviceCardListAdapter} like adapters: columns follow the width, the span
     * lookup packs the tiles into gap-free rows, 8dp around the grid.
     */
    protected GridLayoutManager createTileLayoutManager() {
        gridView.setHasFixedSize(true);
        int pad = Math.round(8 * getContext().getResources().getDisplayMetrics().density);
        gridView.setPadding(pad, pad, pad, pad);
        gridView.setClipToPadding(false);
        AdaptiveGridLayoutManager manager = new AdaptiveGridLayoutManager(getContext());
        TileSpanSizeLookup.install(manager, gridView);
        return manager;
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

    @Override
    public void onDestroyView() {
        if (chipBar != null) {
            chipBar.detach();
            chipBar = null;
        }
        super.onDestroyView();
    }

    /**
     * Checks for a active connection
     */
    public void checkConnection() {
        if (listener == null) {
            //Get listener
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

    /** The error layout for "no network", with "Try again" and "Check server settings". */
    private void showNotConnected() {
        setErrorMessage(getString(R.string.error_notConnected));
        offerWayOn(root, getActivity(), btnCheckSettings);
    }

    /** "Try again" and "Check server settings" under the "no network" message, for every list screen. */
    static void offerWayOn(View root, Activity activity, MaterialButton btnCheckSettings) {
        if (root == null || !(activity instanceof MainActivity))
            return;
        MainActivity main = (MainActivity) activity;
        View tryAgain = root.findViewById(R.id.btnTryAgain);
        if (tryAgain != null) {
            tryAgain.setVisibility(View.VISIBLE);
            tryAgain.setOnClickListener(v -> main.retryConnection());
        }
        if (btnCheckSettings != null) {
            btnCheckSettings.setVisibility(View.VISIBLE);
            btnCheckSettings.setText(R.string.server_check_settings);
            btnCheckSettings.setOnClickListener(v -> main.openServerSettings());
        }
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
                    if (temp.isEmpty() || temp.equals("")) debugText.setText(text);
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