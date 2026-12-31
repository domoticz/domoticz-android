
package nl.hnogames.domoticz.fragments;

import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Bundle;
import android.view.View;

import androidx.core.util.Consumer;
import androidx.lifecycle.ViewModelProvider;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.adapters.UserVariablesAdapter;
import nl.hnogames.domoticz.app.DomoticzRecyclerFragment;
import nl.hnogames.domoticz.helpers.MarginItemDecoration;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.interfaces.UserVariablesClickListener;
import nl.hnogames.domoticz.ui.message.AppMessage;
import nl.hnogames.domoticz.ui.message.AppMessages;
import nl.hnogames.domoticz.ui.message.MessageKind;
import nl.hnogames.domoticz.ui.message.UndoBar;
import nl.hnogames.domoticz.ui.message.UndoSlot;
import nl.hnogames.domoticz.ui.message.UndoViewModel;
import nl.hnogames.domoticz.ui.message.VariableChange;
import nl.hnogames.domoticz.ui.message.VariableUndo;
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
    private static final String INPUT_RESULT = "user_variable_input";
    private static final String TAG_SPLIT = "\n\n";
    private ArrayList<UserVariableInfo> mUserVariableInfos;
    private Runnable undoRestored;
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
        // after a rotation the offer to undo a change is made again
        root.post(this::showUndo);
        // and one which comes back after a failed Undo is shown here
        undoRestored = this::showUndo;
        undoSlot().setOnRestored(undoRestored);
    }

    @Override
    public void onDestroyView() {
        UndoSlot slot = undoSlot();
        if (slot.getOnRestored() == undoRestored)
            slot.setOnRestored(null);
        super.onDestroyView();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextInputDialogFragment.listenTagged(getChildFragmentManager(), this, INPUT_RESULT, (tag, text) -> {
            onInput(tag, text);
            return Unit.INSTANCE;
        });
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
        String server = UndoBar.server(mContext);
        if (access != AdminAccess.State.FULL || server == null)
            return;
        // kept over a rotation, with what was typed: which variable of which server it is goes in the tag
        TextInputDialogFragment.show(getChildFragmentManager(), clickedVar.getIdx() + TAG_SPLIT + server,
                INPUT_RESULT, mContext.getString(R.string.title_vars),
                clickedVar.getName() + " -> " + clickedVar.getTypeValue(),
                null, clickedVar.getValue(), false, false, false, false,
                clickedVar.getType() == null ? "" : clickedVar.getType());
    }

    private void onInput(String tag, String input) {
        String[] parts = tag.split(TAG_SPLIT, 2);
        if (parts.length == 2)
            updateUserVariable(input, Integer.parseInt(parts[0]), parts[1]);
    }

    /** The variable as the list has it, null when it is not there. */
    private UserVariableInfo listed(int idx) {
        if (mUserVariableInfos != null)
            for (UserVariableInfo variable : mUserVariableInfos)
                if (variable.getIdx() == idx)
                    return variable;
        return null;
    }

    private void updateUserVariable(String input, int idx, String server) {
        // the value as it is now, not as the list has it: that is what Undo must bring back
        readVariable(idx, now -> {
            // name and type as read now: a rename made elsewhere is not to be reverted
            UserVariableInfo variable = now != null ? now : listed(idx);
            if (variable == null || !server.equals(UndoBar.server(mContext))) {
                showUpdateFailed();
                return;
            }
            writeVariable(input, variable, written -> {
                if (!written)
                    showUpdateFailed();
                else if (now != null && now.getValue() != null && !now.getValue().equals(input))
                    offerUndo(new VariableChange(server, now.getIdx(), now.getName(), now.getType(),
                            now.getValue(), input, false));
            });
        });
    }

    private void writeVariable(String value, UserVariableInfo var, Consumer<Boolean> done) {
        StaticHelper.getDomoticz(mContext).setUserVariableValue(value, var, new setCommandReceiver() {
            @Override
            public void onReceiveResult(String result) {
                boolean written = !AdminAccess.commandFailed(result);
                if (written && isAdded())
                    processUserVariables();
                done.accept(written);
            }

            @Override
            public void onError(Exception error) {
                done.accept(false);
            }
        });
    }

    private void showUpdateFailed() {
        UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.var_input_error), Snackbar.LENGTH_SHORT);
    }

    /** Reads one variable from the server, never from a cache; null when it cannot be had. */
    private void readVariable(int idx, Consumer<UserVariableInfo> found) {
        StaticHelper.getDomoticz(mContext).getUserVariables(new UserVariablesReceiver() {
            @Override
            public void onReceiveUserVariables(ArrayList<UserVariableInfo> variables) {
                UserVariableInfo match = null;
                if (variables != null) {
                    for (UserVariableInfo variable : variables) {
                        if (variable.getIdx() == idx)
                            match = variable;
                    }
                }
                found.accept(match);
            }

            @Override
            public void onError(Exception error) {
                found.accept(null);
            }
        });
    }

    private UndoSlot undoSlot() {
        return new ViewModelProvider(requireActivity()).get("undo_variable", UndoViewModel.class).getSlot();
    }

    private void offerUndo(VariableChange change) {
        if (!isAdded())
            return;
        undoSlot().put(change);
        showUndo();
    }

    private void showUndo() {
        if (!isAdded() || frameLayout == null)
            return;
        Object offered = undoSlot().peek();
        if (!(offered instanceof VariableChange))
            return;
        VariableChange change = (VariableChange) offered;
        if (!change.getServer().equals(UndoBar.server(mContext)))
            return;
        String text = change.getFailed() ? mContext.getString(R.string.var_input_error)
                : mContext.getString(R.string.var_changed, change.getName());
        UndoBar.show(frameLayout, text, undoSlot(), () -> undo(change));
    }

    private void undo(VariableChange change) {
        if (!isAdded() || !change.getServer().equals(UndoBar.server(mContext)))
            return;
        VariableUndo.run(change, undoSlot(), new VariableUndo.Page() {
            @Override
            public boolean alive() {
                return isAdded();
            }

            @Override
            public String server() {
                return UndoBar.server(mContext);
            }

            @Override
            public void read(int idx, Consumer<UserVariableInfo> found) {
                readVariable(idx, found);
            }

            @Override
            public void write(String value, UserVariableInfo variable, Consumer<Boolean> done) {
                writeVariable(value, variable, done);
            }

            @Override
            public void done() {
                processUserVariables();
            }

            @Override
            public void refused() {
                AppMessages.show(mContext, new AppMessage(mContext.getString(R.string.var_undo_changed),
                        MessageKind.ERROR, true), frameLayout);
            }
        });
    }

    public void GetVars() {
        StaticHelper.getDomoticz(mContext).getUserVariables(new UserVariablesReceiver() {
            @Override

            public void onReceiveUserVariables(ArrayList<UserVariableInfo> mVarInfos) {
                UserVariables.this.mUserVariableInfos = mVarInfos;
                nl.hnogames.domoticz.ui.connection.KeptList.fresh(UserVariables.this, mVarInfos);
                createListView();
            }

            @Override

            public void onError(Exception error) {
                errorHandling(error);
            }
        });
    }
}