
package nl.hnogames.domoticz.fragments;

import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.billing.EntitlementRepository;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.snackbar.Snackbar;
import com.google.common.reflect.TypeToken;

import java.util.ArrayList;
import java.util.Collections;

import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.PlanActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.adapters.PlansAdapter;
import nl.hnogames.domoticz.app.DomoticzCardFragment;
import nl.hnogames.domoticz.helpers.SimpleItemTouchHelperCallback;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.ContentWidthListener;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.navigation.ContentColumns;
import nl.hnogames.domoticz.utils.SerializableManager;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticz.utils.ViewUtils;
import nl.hnogames.domoticzapi.Containers.PlanInfo;
import nl.hnogames.domoticzapi.Interfaces.PlansReceiver;

public class Plans extends DomoticzCardFragment implements DomoticzFragmentListener, ContentWidthListener {

    @SuppressWarnings("unused")
    private static final String TAG = Plans.class.getSimpleName();

    private Context mContext;
    private RecyclerView mRecyclerView;
    private SharedPrefUtil mSharedPrefs;
    private PlansAdapter mAdapter;
    private ArrayList<PlanInfo> mPlans;
    private SwipeRefreshLayout mSwipeRefreshLayout;
    private ItemTouchHelper mItemTouchHelper;

    @Override
    public void onConnectionFailed() {
        processPlans();
    }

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
        startSwipeRefreshing();
        processPlans();
    }

    public void processPlans() {
        startSwipeRefreshing();
        GetPlans();
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        attachListener(this);
        mContext = context;
        mSharedPrefs = new SharedPrefUtil(mContext);
        setActionbar(getString(R.string.title_plans));
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        attachListener(this);
        super.onActivityCreated(savedInstanceState);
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

    @Override
    public void onConnectionOk() {
        processPlans();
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

        Collections.sort(this.mPlans, (left, right) -> left.getOrder() - right.getOrder());

        boolean empty = true;
        for (PlanInfo plan : this.mPlans)
            if (!AdSlot.isAd(plan.getIdx())) empty = false;
        if (empty)
            setMessage(getString(R.string.plans_empty));
        else
            hideMessage();

        if (mRecyclerView == null) {
            mRecyclerView = getView().findViewById(R.id.my_recycler_view);
            mSwipeRefreshLayout = getView().findViewById(R.id.swipe_refresh_layout);

            StaggeredGridLayoutManager mLayoutManager =
                    new StaggeredGridLayoutManager(columns(), StaggeredGridLayoutManager.VERTICAL);

            mRecyclerView.setLayoutManager(mLayoutManager);
            mRecyclerView.setHasFixedSize(false);
        }

        if (mAdapter == null) {
            mAdapter = new PlansAdapter(AddAdsDevice(this.mPlans), mContext);
            mAdapter.setOnItemClickListener((position, v) -> {
                try {
                    if (mPhoneConnectionUtil != null && mPhoneConnectionUtil.isNetworkAvailable()) {
                        Intent intent = new Intent(mContext, PlanActivity.class);
                        intent.putExtra("PLANNAME", mPlans.get(position).getName());
                        intent.putExtra("PLANID", mPlans.get(position).getIdx());
                        startActivity(intent);
                    } else {
                        if (frameLayout != null) {
                            UsefulBits.showSnackbar(getContext(), frameLayout, R.string.error_notConnected, Snackbar.LENGTH_SHORT);
                            if (getActivity() instanceof MainActivity)
                                ((MainActivity) getActivity()).Talk(R.string.error_notConnected);
                        }
                    }
                } catch (Exception ignored) {
                }
            });
            mRecyclerView.setAdapter(mAdapter);
        } else {
            mAdapter.setData(AddAdsDevice(this.mPlans));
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
        mSwipeRefreshLayout.setOnRefreshListener(() -> processPlans());
    }

    private ArrayList<PlanInfo> AddAdsDevice(ArrayList<PlanInfo> supportedSwitches) {
        ArrayList<PlanInfo> result = AdSlot.withAd(supportedSwitches, EntitlementRepository.showAds(),
                d -> AdSlot.isAd(d.getIdx()),
                () -> {
                    PlanInfo adView = new PlanInfo();
                    adView.setIdx(AdSlot.ADS_IDX);
                    adView.setName("Ads");
                    return adView;
                });
        if (result != supportedSwitches)
            this.mPlans = result;
        return result;
    }

    public void GetPlans() {
        String cacheKey = nl.hnogames.domoticz.utils.ListCache.key(mContext, "Plans");
        SerializableManager.readSerializedWithAge(mContext, cacheKey, new TypeToken<ArrayList<PlanInfo>>() {
        }.getType(), (SerializableManager.AgedCallback<ArrayList<PlanInfo>>) (plans, savedAt) -> {
            if (plans != null) {
                nl.hnogames.domoticz.ui.connection.KeptList.cached(this, plans, savedAt);
                Plans.this.mPlans = plans;
                createListView();
            }
            StaticHelper.getDomoticz(mContext).getPlans(new PlansReceiver() {
                @Override
                public void OnReceivePlans(ArrayList<PlanInfo> plans) {
                    successHandling(plans.toString(), false);
                    SerializableManager.saveSerializable(mContext, plans, cacheKey);
                    nl.hnogames.domoticz.ui.connection.KeptList.fresh(Plans.this, plans);
                    Plans.this.mPlans = plans;
                    createListView();
                }

                @Override
                public void onError(Exception error) {
                    errorHandling(error, frameLayout);
                }
            });
        });

    }
}