
package nl.hnogames.domoticz.fragments;

import android.content.Context;
import android.os.Bundle;
import android.view.View;

import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.app.DomoticzRecyclerFragment;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;

public class Error extends DomoticzRecyclerFragment implements DomoticzFragmentListener {
    @Override
    public void onConnectionFailed() {
    }

    @Override
    public void initViews(View root) {
        super.initViews(root);
        if (!(getActivity() instanceof MainActivity))
            return;
        MainActivity main = (MainActivity) getActivity();
        View tryAgain = root.findViewById(R.id.btnTryAgain);
        tryAgain.setVisibility(View.VISIBLE);
        tryAgain.setOnClickListener(v -> main.retryConnection());
        btnCheckSettings.setText(R.string.server_check_settings);
        btnCheckSettings.setOnClickListener(v -> main.openServerSettings());
    }

    @Override

    public void onAttach(Context context) {
        super.onAttach(context);
        attachListener(this);
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        attachListener(this);
        super.onActivityCreated(savedInstanceState);
    }

    @Override

    public void onConnectionOk() {
        super.showSpinner(true);
        if (getActivity() instanceof MainActivity) {
            if (((MainActivity) getActivity()).configException != null)
                errorHandling(((MainActivity) getActivity()).configException);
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
}