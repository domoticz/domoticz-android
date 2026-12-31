
package nl.hnogames.domoticz.app;

import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticz.ui.message.MessageKind;
import nl.hnogames.domoticz.ui.message.AppMessages;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;

import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.utils.ServerErrors;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Utils.PhoneConnectionUtil;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

public class DomoticzCardFragment extends Fragment {
    public View frameLayout;
    public PhoneConnectionUtil mPhoneConnectionUtil;
    public SwipeRefreshLayout mSwipeRefreshLayout;
    public MaterialButton btnCheckSettings;
    public boolean isAutoRefresh = false;
    private DomoticzFragmentListener listener;
    private String fragmentName;
    private SharedPrefUtil mSharedPrefs;
    private TextView debugText;
    private boolean debug;
    private ViewGroup root;

    public DomoticzCardFragment() {
    }

    public void refreshFragment() {
    }

    protected void startSwipeRefreshing() {
        if (!isAutoRefresh && mSwipeRefreshLayout != null)
            mSwipeRefreshLayout.setRefreshing(true);
    }

    public void setActionbar(String title) {
        if (getActivity() instanceof MainActivity)
            ((MainActivity) getActivity()).setActionbar(title);
    }

    public void setTheme() {
        if (mSharedPrefs == null)
            mSharedPrefs = new SharedPrefUtil(getActivity());
    }

    public ServerUtil getServerUtil() {
        return StaticHelper.getServerUtil(getContext());
    }

    @Override
    public View onCreateView(LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {
        root = (ViewGroup) inflater.inflate(R.layout.fragment_cameras, null);
        nl.hnogames.domoticz.utils.InsetsUtil.padBottomForHostedList(root.findViewById(R.id.my_recycler_view));
        if (getActivity() instanceof MainActivity)
            frameLayout = ((MainActivity) getActivity()).frameLayout;
        mSwipeRefreshLayout = root.findViewById(R.id.swipe_refresh_layout);
        btnCheckSettings = root.findViewById(R.id.btnCheckSettings);
        if (btnCheckSettings != null) {
            btnCheckSettings.setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).OpenSettings();
                }
            });
        }
        setTheme();
        return root;
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        debug = mSharedPrefs.isDebugEnabled();

        if (debug) showDebugLayout();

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
    public void errorHandling(Exception error, View frameLayout) {
        String errorMessage = StaticHelper.getDomoticz(getActivity()).getErrorMessage(error);
        if (mPhoneConnectionUtil == null)
            mPhoneConnectionUtil = new PhoneConnectionUtil(getContext());

        if (nl.hnogames.domoticz.ui.connection.KeptList.keep(this, root == null ? null : root.findViewById(R.id.my_recycler_view), mSwipeRefreshLayout, error,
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
            RecyclerView list = root == null ? null : root.findViewById(R.id.my_recycler_view);
            if (list == null || list.getAdapter() == null || list.getAdapter().getItemCount() == 0)
                showNotConnected();
        }
    }

    public ActionBar getActionBar() {
        return ((AppCompatActivity) getActivity()).getSupportActionBar();
    }

    private void showNotConnected() {
        hideRecyclerView();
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

    private void setErrorLayoutMessage(String message) {
        RelativeLayout errorLayout = root.findViewById(R.id.errorLayout);
        if (errorLayout != null) {
            errorLayout.setVisibility(View.VISIBLE);
            TextView errorTextMessage = root.findViewById(R.id.errorTextMessage);
            errorTextMessage.setText(message);
        } else throw new RuntimeException(
                "Layout should have a RelativeLayout defined with the ID of errorLayout");
    }

    protected void hideMessage() {
        View errorLayout = root.findViewById(R.id.errorLayout);
        if (errorLayout != null) errorLayout.setVisibility(View.GONE);
    }

    protected void setMessage(String message) {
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

    private void hideRecyclerView() {
        RecyclerView recyclerView = root.findViewById(R.id.my_recycler_view);
        if (recyclerView != null) {
            recyclerView.setVisibility(View.GONE);
        }
    }

    private void showDebugLayout() {
        try {
            if (root != null) {
                LinearLayout debugLayout = root.findViewById(R.id.debugLayout);
                if (debugLayout != null) {
                    debugLayout.setVisibility(View.VISIBLE);
                    debugText = root.findViewById(R.id.debugText);
                }
            }
        } catch (Exception ex) {
        }
    }

    public void Logger(String tag, String text) {
        if (!UsefulBits.isEmpty(tag) && !UsefulBits.isEmpty(text))
            Log.d(tag, text);
    }

    public void Filter(String text) {
    }

    /** The bar of the main screen says it already: no message and no speech on top of it. */
    private boolean barTells() {
        return getActivity() instanceof MainActivity && nl.hnogames.domoticz.ui.connection.ConnectionMonitor.tells();
    }
}