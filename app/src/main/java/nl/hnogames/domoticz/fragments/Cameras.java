
package nl.hnogames.domoticz.fragments;

import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.billing.EntitlementRepository;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;


import java.util.ArrayList;
import java.util.Arrays;

import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.adapters.CamerasAdapter;
import nl.hnogames.domoticz.app.DomoticzCardFragment;
import nl.hnogames.domoticz.helpers.SimpleItemTouchHelperCallback;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.ContentWidthListener;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.navigation.ContentColumns;
import nl.hnogames.domoticz.utils.CameraUtil;
import nl.hnogames.domoticz.utils.SerializableManager;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.ViewUtils;
import nl.hnogames.domoticzapi.Containers.CameraInfo;
import nl.hnogames.domoticzapi.Containers.LoginInfo;
import nl.hnogames.domoticzapi.Interfaces.CameraReceiver;
import nl.hnogames.domoticzapi.Interfaces.LoginReceiver;

public class Cameras extends DomoticzCardFragment implements DomoticzFragmentListener, ContentWidthListener {

    @SuppressWarnings("unused")
    private static final String TAG = Cameras.class.getSimpleName();

    private Context context;
    private RecyclerView mRecyclerView;
    private CamerasAdapter mAdapter;
    private SwipeRefreshLayout mSwipeRefreshLayout;
    private boolean refreshTimer = false;
    private SharedPrefUtil mSharedPrefs;
    private ItemTouchHelper mItemTouchHelper;
    private ArrayList<CameraInfo> Cameras;

    @Override
    public View onCreateView(LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {
        return super.onCreateView(inflater, container, savedInstanceState);
    }

    @Override
    public void onDestroyView() {
        if (mItemTouchHelper != null)
            mItemTouchHelper.attachToRecyclerView(null);
        if (mAdapter != null)
            mAdapter.onDestroy();
        // The view is recreated with a new RecyclerView: adapter, touch helper and views must be rebuilt for it.
        mAdapter = null;
        mItemTouchHelper = null;
        mRecyclerView = null;
        mSwipeRefreshLayout = null;
        super.onDestroyView();
    }

    @Override
    public void refreshFragment() {
        refreshTimer = true;
        startSwipeRefreshing();

        getCameras();
    }

    private ArrayList<CameraInfo> AddAdsDevice(ArrayList<CameraInfo> supportedSwitches) {
        ArrayList<CameraInfo> result = AdSlot.withAd(supportedSwitches, EntitlementRepository.showAds(),
                d -> AdSlot.isAd(d.getIdx()),
                () -> {
                    CameraInfo adView = new CameraInfo();
                    adView.setIdx(AdSlot.ADS_IDX);
                    adView.setName("Ads");
                    return adView;
                });
        if (result != supportedSwitches)
            Cameras = result;
        return result;
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        attachListener(this);
        super.onActivityCreated(savedInstanceState);
    }

    public void getCameras() {
        if (mSwipeRefreshLayout != null)
            mSwipeRefreshLayout.setRefreshing(true);
        GetCameras();
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        attachListener(this);
        this.context = context;
        mSharedPrefs = new SharedPrefUtil(context);
        setActionbar(getString(R.string.title_cameras));
    }

    @Override
    public void errorHandling(Exception error, View frameLayout) {
        if (error != null) {
            // Let's check if were still attached to an activity
            if (isAdded()) {
                super.errorHandling(error, frameLayout);
            }
        }
    }

    public ActionBar getActionBar() {
        return ((AppCompatActivity) context).getSupportActionBar();
    }

    @Override
    public void onConnectionOk() {
        if (getView() != null) {
            getCameras();
        }
    }

    @Override
    public void onConnectionFailed() {
        getCameras();
    }

    private int columns() {
        Configuration config = getResources().getConfiguration();
        int content = config.screenWidthDp;
        int pane = 0;
        if (getActivity() instanceof MainActivity) {
            content = ((MainActivity) getActivity()).getContentWidthDp();
            pane = ((MainActivity) getActivity()).getNavPaneWidthDp();
        }
        return ContentColumns.staggered(ViewUtils.isTablet(requireContext()),
                config.orientation == Configuration.ORIENTATION_PORTRAIT, content, pane > 0);
    }

    @Override
    public void onContentWidthChanged() {
        if (isAdded() && mRecyclerView != null && mRecyclerView.getLayoutManager() instanceof StaggeredGridLayoutManager)
            ((StaggeredGridLayoutManager) mRecyclerView.getLayoutManager()).setSpanCount(columns());
    }

    private void createListView() {
        if (getView() == null)
            return;

        if (mRecyclerView == null) {
            mRecyclerView = getView().findViewById(R.id.my_recycler_view);
            mSwipeRefreshLayout = getView().findViewById(R.id.swipe_refresh_layout);

            StaggeredGridLayoutManager mLayoutManager =
                    new StaggeredGridLayoutManager(columns(), StaggeredGridLayoutManager.VERTICAL);

            mRecyclerView.setLayoutManager(mLayoutManager);
            mRecyclerView.setHasFixedSize(false);
        }

        if (mAdapter == null) {
            mAdapter = new CamerasAdapter(AddAdsDevice(Cameras), context, StaticHelper.getDomoticz(context), refreshTimer);
            mAdapter.setOnItemClickListener((position, v) -> {
                CameraInfo camera = Cameras.get(position);
                CameraUtil.ProcessImage(context, camera.getIdx(), camera.getName());
            });
            mRecyclerView.setAdapter(mAdapter);
        } else {
            mAdapter.setRefreshTimer(refreshTimer);
            mAdapter.setData(AddAdsDevice(Cameras));
            mAdapter.notifyDataSetChanged();
        }

        if (mItemTouchHelper == null) {
            mItemTouchHelper = new ItemTouchHelper(new SimpleItemTouchHelperCallback(mAdapter));
        }
        if (mSharedPrefs.enableCustomSorting() && !mSharedPrefs.isCustomSortingLocked()) {
            mItemTouchHelper.attachToRecyclerView(mRecyclerView);
        } else {
            if (mItemTouchHelper != null)
                mItemTouchHelper.attachToRecyclerView(null);
        }

        mSwipeRefreshLayout.setRefreshing(false);
        mSwipeRefreshLayout.setOnRefreshListener(() -> getCameras());
    }

    public void GetCameras() {
        StaticHelper.getDomoticz(context).checkLogin(new LoginReceiver() {
            @Override
            public void OnReceive(LoginInfo mLoginInfo) {
                StaticHelper.getDomoticz(context).getCameras(new CameraReceiver() {
                    @Override
                    public void OnReceiveCameras(ArrayList<CameraInfo> c) {
                        successHandling(c.toString(), false);
                        SerializableManager.saveSerializable(context, c, "Cameras");
                        nl.hnogames.domoticz.ui.connection.KeptList.fresh(Cameras.this, c);
                        Cameras = c;
                        createListView();
                    }

                    @Override
                    public void onError(Exception error) {
                        errorHandling(error, frameLayout);
                    }
                });
            }

            @Override
            public void onError(Exception error) {
                errorHandling(error, frameLayout);
            }
        });
    }
}