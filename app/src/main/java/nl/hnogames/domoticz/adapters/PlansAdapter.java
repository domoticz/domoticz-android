
package nl.hnogames.domoticz.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.ads.nativead.NativeAd;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.ads.NativeAdSlot;
import nl.hnogames.domoticz.ads.NativeAdViewHolder;
import nl.hnogames.domoticz.helpers.ItemMoveAdapter;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticzapi.Containers.PlanInfo;

@SuppressWarnings("unused")
public class PlansAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> implements ItemMoveAdapter {
    public static List<String> mCustomSorting;
    private static onClickListener onClickListener;
    private final Context mContext;
    private final SharedPrefUtil mSharedPrefs;
    private ArrayList<PlanInfo> mDataset;
    private NativeAdSlot<NativeAd> adSlot;
    private boolean destroyed = false;

    public PlansAdapter(ArrayList<PlanInfo> data, Context mContext) {
        super();
        setHasStableIds(true);
        this.mContext = mContext;
        mSharedPrefs = new SharedPrefUtil(mContext);

        if (mCustomSorting == null)
            mCustomSorting = mSharedPrefs.getSortingList("plans");
        setData(data);
    }

    public void setOnItemClickListener(onClickListener onClickListener) {
        PlansAdapter.onClickListener = onClickListener;
    }

    public void setData(ArrayList<PlanInfo> data) {
        if (this.mDataset != null)
            SaveSorting();
        ArrayList<PlanInfo> sortedData = SortData(data);
        this.mDataset = sortedData;
    }

    private ArrayList<PlanInfo> SortData(ArrayList<PlanInfo> dat) {
        ArrayList<PlanInfo> data = dat;
        ArrayList<PlanInfo> customdata = new ArrayList<>();
        if (mSharedPrefs.enableCustomSorting() && mCustomSorting != null) {
            PlanInfo adView = null;
            for (PlanInfo d : data) {
                if (AdSlot.isAd(d.getIdx()))
                    adView = d;
            }
            for (String s : mCustomSorting) {
                for (PlanInfo d : data) {
                    if (s.equals(String.valueOf(d.getIdx())) && !AdSlot.isAd(d.getIdx()))
                        customdata.add(d);
                }
            }
            for (PlanInfo d : data) {
                if (!customdata.contains(d) && !AdSlot.isAd(d.getIdx()))
                    customdata.add(d);
            }
            customdata = AdSlot.reinsertAfterSort(customdata, adView);
        } else
            customdata = data;
        return customdata;
    }

    private void SaveSorting() {
        mSharedPrefs.saveSortingList("plans", mCustomSorting);
    }

    public void onDestroy() {
        destroyed = true;
        SaveSorting();
        if (adSlot != null)
            adSlot.destroy();
    }

    private void bindAd(NativeAdViewHolder holder) {
        if (destroyed)
            return;
        if (adSlot == null) {
            adSlot = NativeAdSlot.create(mContext, this::notifyAdChanged);
        }
        adSlot.onBind();
        holder.bind(adSlot.getAd());
        adSlot.onBound();
    }

    private void notifyAdChanged() {
        if (destroyed || mDataset == null)
            return;
        for (int i = 0; i < mDataset.size(); i++) {
            if (AdSlot.isAd(mDataset.get(i).getIdx())) {
                notifyItemChanged(i, AdSlot.PAYLOAD_AD_CHANGED);
                return;
            }
        }
    }

    @Override
    public int getItemViewType(int position) {
        if (mDataset != null && position < mDataset.size()
                && AdSlot.isAd(mDataset.get(position).getIdx()))
            return AdSlot.VIEW_TYPE_AD;
        return super.getItemViewType(position);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder viewHolder, int position, @NonNull List<Object> payloads) {
        if (viewHolder instanceof NativeAdViewHolder && payloads.contains(AdSlot.PAYLOAD_AD_CHANGED)) {
            bindAd((NativeAdViewHolder) viewHolder);
            return;
        }
        super.onBindViewHolder(viewHolder, position, payloads);
    }

    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        if (viewType == AdSlot.VIEW_TYPE_AD)
            return new NativeAdViewHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_native_ad, parent, false));
        View view;
        view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.plan_row, parent, false);
        return new DataObjectHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder viewHolder, int position) {
        if (viewHolder instanceof NativeAdViewHolder) {
            bindAd((NativeAdViewHolder) viewHolder);
            return;
        }
        final DataObjectHolder holder = (DataObjectHolder) viewHolder;
        try {
            if (mDataset != null && position < mDataset.size()) {
                PlanInfo plan = mDataset.get(position);
                if (!AdSlot.isAd(plan.getIdx())) {
                    String name = plan.getName();
                    holder.name.setText(name);
                    holder.iconRow.setAlpha(0.5f);
                    int numberOfDevices = plan.getDevices();
                    String text = mContext.getResources().getQuantityString(R.plurals.devices, numberOfDevices, numberOfDevices);
                    holder.devices.setText(text);
                }
            }
        } catch (Exception ex) {
        }
    }

    @Override
    public boolean onItemMove(int fromPosition, int toPosition) {
        swap(fromPosition, toPosition);
        return true;
    }

    @Override
    public void onItemDismiss(int position, int direction) {
        remove(position);
    }

    private void remove(int position) {
        mDataset.remove(position);
        notifyItemRemoved(position);
    }

    private void swap(int firstPosition, int secondPosition) {
        if (firstPosition == (secondPosition + 1) || firstPosition == (secondPosition - 1)) {
            Collections.swap(mDataset, firstPosition, secondPosition);
            notifyItemMoved(firstPosition, secondPosition);
        } else {
            if (firstPosition < secondPosition) {
                for (int i = firstPosition; i < secondPosition; i++) {
                    Collections.swap(mDataset, i, i + 1);
                    notifyItemMoved(i, i + 1);
                }
            } else {
                for (int i = firstPosition; i > secondPosition; i--) {
                    Collections.swap(mDataset, i, i - 1);
                    notifyItemMoved(i, i - 1);
                }
            }
        }

        mCustomSorting = AdSlot.sortIds(mDataset, d -> d.getIdx());
    }

    @Override
    public int getItemCount() {
        return mDataset != null ? mDataset.size() : 0;
    }

    @Override
    public long getItemId(int position) {
        if (mDataset != null && position < mDataset.size()) {
            return mDataset.get(position).getIdx();
        }
        return RecyclerView.NO_ID;
    }

    public interface onClickListener {
        void onItemClick(int position, View v);
    }

    public static class DataObjectHolder extends RecyclerView.ViewHolder implements View.OnClickListener {
        TextView name;
        TextView devices;
        ImageView iconRow;

        public DataObjectHolder(View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.name);
            devices = itemView.findViewById(R.id.devices);
            iconRow = itemView.findViewById(R.id.rowIcon);
            itemView.setOnClickListener(this);
        }

        @Override
        public void onClick(View v) {
            onClickListener.onItemClick(getLayoutPosition(), v);
        }
    }
}