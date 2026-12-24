
package nl.hnogames.domoticz.fragments;

import nl.hnogames.domoticz.ui.dialog.DialogFactory;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Bundle;
import android.view.View;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.snackbar.Snackbar;

import java.text.SimpleDateFormat;
import java.util.ArrayList;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.adapters.UserVariablesAdapter;
import nl.hnogames.domoticz.app.DomoticzRecyclerFragment;
import nl.hnogames.domoticz.helpers.MarginItemDecoration;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.interfaces.UserVariablesClickListener;
import nl.hnogames.domoticz.utils.AdminAccess;
import nl.hnogames.domoticz.utils.AfterRights;
import nl.hnogames.domoticz.utils.AdminRightsCheck;
import nl.hnogames.domoticz.utils.RightsBeforeLoad;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.UserVariableInfo;
import nl.hnogames.domoticzapi.Interfaces.UserVariablesReceiver;
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver;
import kotlin.Unit;

public class UserVariables extends DomoticzRecyclerFragment implements DomoticzFragmentListener, UserVariablesClickListener {
    private ArrayList<UserVariableInfo> mUserVariableInfos;
    private UserVariablesAdapter adapter;
    private Context mContext;
    private String filter = "";
    private boolean itemDecorationAdded = false;
    private AdminAccess.State access;
    private final RightsBeforeLoad rightsThenLoad = new RightsBeforeLoad((task, millis) -> {
        new Handler(Looper.getMainLooper()).postDelayed(task, millis);
        return Unit.INSTANCE;
    }, () -> {
        if (isAdded() && getView() != null)
            GetVars();
    }, this::checkRights);

    @Override
    public void initViews(View root) {
        super.initViews(root);
        // The separate activity has no frame of its own to show messages on
        if (frameLayout == null)
            frameLayout = root;
    }

    @Override
    public void onConnectionFailed() {
        GetVars();
    }

    @Override

    public void refreshFragment() {
        startSwipeRefreshing();
        processUserVariables();
    }

    @Override

    public void onAttach(Context context) {
        super.onAttach(context);
        attachListener(this);
        mContext = context;
        setActionbar(getString(R.string.title_vars));
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        attachListener(this);
        super.onActivityCreated(savedInstanceState);
    }

    @Override

    public void Filter(String text) {
        filter = text;
        try {
            if (adapter != null)
                adapter.getFilter().filter(text);
            super.Filter(text);
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    @Override

    public void onConnectionOk() {
        super.showSpinner(true);
        processUserVariables();
    }

    private void processUserVariables() {
        startSwipeRefreshing();
        // after the rights: asking for them can log in again, which drops the session of requests next to it
        rightsThenLoad.refresh();
    }

    private void checkRights(AfterRights load) {
        AdminRightsCheck.run(mContext, state -> {
            load.start();
            if (!isAdded() || getView() == null)
                return;
            access = state;
            AdminRightsCheck.showBanner(getView(), state, this::processUserVariables);
            if (adapter != null)
                adapter.setCanEdit(state == AdminAccess.State.FULL);
        });
    }

    private void createListView() {
        if (getView() != null) {
            if (adapter == null) {
                adapter = new UserVariablesAdapter(mContext, StaticHelper.getDomoticz(mContext), mUserVariableInfos, this);
                adapter.setCanEdit(access == AdminAccess.State.FULL);
                gridView.setAdapter(adapter);
            } else {
                adapter.setData(mUserVariableInfos);
                adapter.notifyDataSetChanged();
            }
            if (!isTablet && !itemDecorationAdded) {
                gridView.addItemDecoration(new MarginItemDecoration(20));
                itemDecorationAdded = true;
            }
            getView().findViewById(R.id.errorLayout).setVisibility(View.GONE);
            mSwipeRefreshLayout.setRefreshing(false);
            mSwipeRefreshLayout.setOnRefreshListener(new SwipeRefreshLayout.OnRefreshListener() {
                @Override

                public void onRefresh() {
                    processUserVariables();
                }
            });
            super.showSpinner(false);
            this.Filter(filter);
        }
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

    @Override
    public void onUserVariableClick(final UserVariableInfo clickedVar) {
        if (access != AdminAccess.State.FULL)
            return;
        DialogFactory.input(mContext, mContext.getString(R.string.title_vars),
                clickedVar.getName() + " -> " + clickedVar.getTypeValue(),
                null, clickedVar.getValue(), getString(R.string.ok), null, input -> {
                    if (validateInput(input, clickedVar.getType())) {
                        updateUserVariable(input, clickedVar);
                    } else {
                        UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.var_input), Snackbar.LENGTH_SHORT);
                    }
                });
    }

    private boolean validateInput(String input, String type) {
        try {
            switch (type) {
                case "0":
                    Integer.parseInt(input);
                    break;
                case "1":
                    Float.parseFloat(input);
                    break;
                case "3":
                    new SimpleDateFormat("dd/MM/yyyy").parse(input);
                    break;
                case "4":
                    new SimpleDateFormat("HH:mm").parse(input);
                    break;
            }
        } catch (Exception e) {
            return false;
        }
        return true;
    }

    private boolean updateUserVariable(String input, UserVariableInfo clickedVar) {
        StaticHelper.getDomoticz(mContext).setUserVariableValue(input, clickedVar, new setCommandReceiver() {
            @Override
            public void onReceiveResult(String result) {
                if (!isAdded())
                    return;
                if (AdminAccess.commandFailed(result))
                    onError(null);
                else
                    processUserVariables();
            }

            @Override
            public void onError(Exception error) {
                UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.var_input_error), Snackbar.LENGTH_SHORT);
            }
        });
        return true;
    }

    public void GetVars() {
        StaticHelper.getDomoticz(mContext).getUserVariables(new UserVariablesReceiver() {
            @Override

            public void onReceiveUserVariables(ArrayList<UserVariableInfo> mVarInfos) {
                UserVariables.this.mUserVariableInfos = mVarInfos;
                createListView();
            }

            @Override

            public void onError(Exception error) {
                errorHandling(error);
            }
        });
    }
}