
package nl.hnogames.domoticz.fragments;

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
import androidx.appcompat.app.AlertDialog;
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
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.utils.CameraUtil;
import nl.hnogames.domoticz.utils.SerializableManager;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.ViewUtils;
import nl.hnogames.domoticzapi.Containers.CameraInfo;
import nl.hnogames.domoticzapi.Containers.LoginInfo;
import nl.hnogames.domoticzapi.Interfaces.CameraReceiver;
import nl.hnogames.domoticzapi.Interfaces.LoginReceiver;

public class Cameras extends DomoticzCardFragment implements DomoticzFragmentListener {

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
        if (mAdapter != null)
            mAdapter.onDestroy();
        super.onDestroyView();
    }

    @Override
    public void refreshFragment() {
        refreshTimer = true;
        startSwipeRefreshing();

        getCameras();
    }

    private ArrayList<CameraInfo> AddAdsDevice(ArrayList<CameraInfo> supportedSwitches) {
        try {
            if (supportedSwitches == null || supportedSwitches.size() <= 0)
                return supportedSwitches;

            if (!EntitlementRepository.isPremium()) {
                ArrayList<CameraInfo> filteredList = new ArrayList<>();
                for (CameraInfo d : supportedSwitches) {
                    if (d.getIdx() != MainActivity.ADS_IDX)
                        filteredList.add(d);
                }
                CameraInfo adView = new CameraInfo();
                adView.setIdx(MainActivity.ADS_IDX);
                adView.setName("Ads");
                filteredList.add(1, adView);
                Cameras = filteredList;
                return filteredList;
            }
        } catch (Exception ex) {
        }
        return supportedSwitches;
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        onAttachFragment(this);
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
        onAttachFragment(this);
        this.context = context;
        mSharedPrefs = new SharedPrefUtil(context);
        setActionbar(getString(R.string.title_cameras));
        setSortFab(false);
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

    private void createListView() {
        if (getView() == null)
            return;

        if (mRecyclerView == null) {
            mRecyclerView = getView().findViewById(R.id.my_recycler_view);
            mSwipeRefreshLayout = getView().findViewById(R.id.swipe_refresh_layout);

            StaggeredGridLayoutManager mLayoutManager;
            boolean isPortrait = getActivity().getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
            if (ViewUtils.isTablet(context)) {
                if (isPortrait) {
                    mLayoutManager = new StaggeredGridLayoutManager(3, StaggeredGridLayoutManager.VERTICAL);
                } else {
                    mLayoutManager = new StaggeredGridLayoutManager(4, StaggeredGridLayoutManager.VERTICAL);
                }
            } else {
                if (isPortrait) {
                    mLayoutManager = new StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL);
                } else {
                    mLayoutManager = new StaggeredGridLayoutManager(3, StaggeredGridLayoutManager.VERTICAL);
                }
            }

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
            mItemTouchHelper = new ItemTouchHelper(new SimpleItemTouchHelperCallback(mAdapter, true));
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