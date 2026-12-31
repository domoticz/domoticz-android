
package nl.hnogames.domoticz.fragments;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Bundle;
import android.view.View;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.adapters.EventsAdapter;
import nl.hnogames.domoticz.app.DomoticzRecyclerFragment;
import nl.hnogames.domoticz.helpers.MarginItemDecoration;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;
import nl.hnogames.domoticz.utils.AdminAccess;
import nl.hnogames.domoticz.utils.AfterRights;
import nl.hnogames.domoticz.utils.AdminRightsCheck;
import nl.hnogames.domoticz.utils.RightsBeforeLoad;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.EventInfo;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Interfaces.EventReceiver;
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver;
import kotlin.Unit;

public class Events extends DomoticzRecyclerFragment implements DomoticzFragmentListener {

    private EventsAdapter adapter;
    private Context mContext;
    private String filter = "";
    private boolean itemDecorationAdded = false;
    private AdminAccess.State access;
    private final RightsBeforeLoad rightsThenLoad = new RightsBeforeLoad((task, millis) -> {
        new Handler(Looper.getMainLooper()).postDelayed(task, millis);
        return Unit.INSTANCE;
    }, () -> {
        if (isAdded() && getView() != null)
            GetEvents();
    }, this::checkRights);

    @Override
    public void initViews(View root) {
        super.initViews(root);
        // The separate activity has no frame of its own to show messages on
        if (frameLayout == null)
            frameLayout = root;
    }

    @Override

    public void refreshFragment() {
        startSwipeRefreshing();
        processEvents();
    }

    @Override
    public void onConnectionFailed() {
        GetEvents();
    }

    @Override

    public void onAttach(Context context) {
        super.onAttach(context);
        attachListener(this);
        mContext = context;
        setActionbar(getString(R.string.title_events));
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
        processEvents();
    }

    private void processEvents() {
        try {
            startSwipeRefreshing();
            // after the rights: asking for them can log in again, which drops the session of requests next to it
            rightsThenLoad.refresh();
        } catch (Exception ex) {
        }
    }

    private void createListView(ArrayList<EventInfo> mEventInfos) {
        if (getView() != null) {
            if (adapter == null) {
                adapter = new EventsAdapter(mContext, StaticHelper.getDomoticz(mContext), mEventInfos, this::confirmEventChange);
                adapter.setCanEdit(access == AdminAccess.State.FULL);
                gridView.setAdapter(adapter);
                if (!isTablet && !itemDecorationAdded) {
                    gridView.addItemDecoration(new MarginItemDecoration(20));
                    itemDecorationAdded = true;
                }
            } else {
                adapter.setData(mEventInfos);
                adapter.notifyDataSetChanged();
            }
            getView().findViewById(R.id.errorLayout).setVisibility(View.GONE);
            mSwipeRefreshLayout.setRefreshing(false);
            mSwipeRefreshLayout.setOnRefreshListener(() -> processEvents());
            super.showSpinner(false);
            this.Filter(filter);
        }
    }

    private void checkRights(AfterRights load) {
        AdminRightsCheck.run(mContext, state -> {
            load.start();
            if (!isAdded() || getView() == null)
                return;
            access = state;
            AdminRightsCheck.showBanner(getView(), state, this::processEvents);
            if (adapter != null)
                adapter.setCanEdit(state == AdminAccess.State.FULL);
        });
    }

    private void confirmEventChange(int idx, boolean enable) {
        if (access != AdminAccess.State.FULL)
            return;
        DialogFactory.confirm(mContext, getString(R.string.title_events),
                getString(enable ? R.string.event_enable_question : R.string.event_disable_question),
                getString(R.string.ok), getString(R.string.cancel), () -> changeEvent(idx, enable));
    }

    /** The switch keeps showing what the server last said; only the reload after its answer moves it. */
    private void changeEvent(int idx, boolean enable) {
        int jsonAction = enable ? DomoticzValues.Event.Action.ON : DomoticzValues.Event.Action.OFF;
        startSwipeRefreshing();
        StaticHelper.getDomoticz(mContext).setAction(idx, DomoticzValues.Json.Url.Set.EVENTS_UPDATE_STATUS, jsonAction, 0, null, new setCommandReceiver() {
            @Override
            public void onReceiveResult(String result) {
                if (AdminAccess.commandFailed(result))
                    showUpdateError();
                else if (isAdded())
                    processEvents();
            }

            @Override
            public void onError(Exception error) {
                showUpdateError();
            }
        });
    }

    private void showUpdateError() {
        if (!isAdded())
            return;
        mSwipeRefreshLayout.setRefreshing(false);
        UsefulBits.showSnackbar(mContext, frameLayout, mContext.getString(R.string.event_update_error), Snackbar.LENGTH_SHORT);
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

    public void GetEvents() {
        StaticHelper.getDomoticz(mContext).getEvents(new EventReceiver() {
            @Override

            public void onReceiveEvents(final ArrayList<EventInfo> mEventInfos) {
                nl.hnogames.domoticz.ui.connection.KeptList.fresh(Events.this, mEventInfos);
                createListView(mEventInfos);
            }

            @Override

            public void onError(Exception error) {
                errorHandling(error);
            }
        });
    }
}