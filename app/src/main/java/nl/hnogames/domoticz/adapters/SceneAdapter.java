
package nl.hnogames.domoticz.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.Filter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.material.chip.Chip;
import com.like.LikeButton;
import com.like.OnLikeListener;
import com.squareup.picasso.Picasso;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.ads.NativeAdSlot;
import nl.hnogames.domoticz.ads.NativeAdViewHolder;
import nl.hnogames.domoticz.helpers.ItemMoveAdapter;
import nl.hnogames.domoticz.interfaces.ScenesClickListener;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.SceneInfo;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticzapi.DomoticzIcons;
import nl.hnogames.domoticzapi.DomoticzValues;

public class SceneAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> implements ItemMoveAdapter {

    private static final String TAG = SceneAdapter.class.getSimpleName();
    public static List<String> mCustomSorting;
    private final ScenesClickListener listener;
    private final Context context;
    private final Domoticz domoticz;
    private final SharedPrefUtil mSharedPrefs;
    private final ItemFilter mFilter = new ItemFilter();
    public ArrayList<SceneInfo> filteredData = null;
    private ArrayList<SceneInfo> data = null;
    private NativeAdSlot<NativeAd> adSlot;
    private boolean destroyed = false;

    public SceneAdapter(Context context,
                        Domoticz mDomoticz,
                        ArrayList<SceneInfo> data,
                        ScenesClickListener listener) {
        super();
        setHasStableIds(true);

        this.context = context;
        mSharedPrefs = new SharedPrefUtil(context);
        domoticz = mDomoticz;
        if (mCustomSorting == null)
            mCustomSorting = mSharedPrefs.getSortingList("scenes");
        setData(data);
        this.listener = listener;
    }

    public void setData(ArrayList<SceneInfo> data) {
        if (this.filteredData != null)
            SaveSorting();
        ArrayList<SceneInfo> sortedData = SortData(data);
        this.data = sortedData;
        this.filteredData = sortedData;
    }

    public Filter getFilter() {
        return mFilter;
    }

    @Override
    public int getItemViewType(int position) {
        if (filteredData != null && position < filteredData.size()
                && AdSlot.isAd(filteredData.get(position).getIdx()))
            return AdSlot.VIEW_TYPE_AD;
        return super.getItemViewType(position);
    }

    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        if (viewType == AdSlot.VIEW_TYPE_AD)
            return new NativeAdViewHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_native_ad, parent, false));
        View view;
        // Check if we're running on Android 5.0 or higher
        view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.scene_row_default, parent, false);
        return new DataObjectHolder(view);
    }

    private ArrayList<SceneInfo> SortData(ArrayList<SceneInfo> dat) {
        ArrayList<SceneInfo> data = dat;
        ArrayList<SceneInfo> customdata = new ArrayList<>();
        if (mSharedPrefs.enableCustomSorting() && mCustomSorting != null) {
            SceneInfo adView = null;
            for (SceneInfo d : data) {
                if (AdSlot.isAd(d.getIdx()))
                    adView = d;
            }
            for (String s : mCustomSorting) {
                for (SceneInfo d : data) {
                    if (s.equals(String.valueOf(d.getIdx())) && !AdSlot.isAd(d.getIdx()))
                        customdata.add(d);
                }
            }
            for (SceneInfo d : data) {
                if (!customdata.contains(d) && !AdSlot.isAd(d.getIdx()))
                    customdata.add(d);
            }
            customdata = AdSlot.reinsertAfterSort(customdata, adView);
        } else
            customdata = data;
        return customdata;
    }

    private void SaveSorting() {
        mSharedPrefs.saveSortingList("scenes", mCustomSorting);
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
            adSlot = NativeAdSlot.create(context, this::notifyAdChanged);
        }
        adSlot.onBind();
        holder.bind(adSlot.getAd());
        adSlot.onBound();
    }

    private void notifyAdChanged() {
        if (destroyed || filteredData == null)
            return;
        for (int i = 0; i < filteredData.size(); i++) {
            if (AdSlot.isAd(filteredData.get(i).getIdx())) {
                notifyItemChanged(i, AdSlot.PAYLOAD_AD_CHANGED);
                return;
            }
        }
    }

    @Override
    public void onBindViewHolder(RecyclerView.ViewHolder viewHolder, int position, java.util.List<Object> payloads) {
        if (viewHolder instanceof NativeAdViewHolder && payloads.contains(AdSlot.PAYLOAD_AD_CHANGED)) {
            bindAd((NativeAdViewHolder) viewHolder);
            return;
        }
        super.onBindViewHolder(viewHolder, position, payloads);
    }

    @Override
    public void onBindViewHolder(final RecyclerView.ViewHolder viewHolder, final int position) {
        if (viewHolder instanceof NativeAdViewHolder) {
            bindAd((NativeAdViewHolder) viewHolder);
            return;
        }
        final DataObjectHolder holder = (DataObjectHolder) viewHolder;
        if (filteredData != null && filteredData.size() > 0) {
            final SceneInfo mSceneInfo = filteredData.get(position);

            holder.infoIcon.setTag(mSceneInfo.getIdx());
            holder.infoIcon.setOnClickListener(v -> listener.onItemLongClicked((int) v.getTag()));

            if (DomoticzValues.Scene.Type.SCENE.equalsIgnoreCase(mSceneInfo.getType())) {
                holder.isProtected = mSceneInfo.isProtected();
                setButtons(holder, Buttons.SCENE);

                if (holder.buttonNotifications != null)
                    holder.buttonNotifications.setVisibility(View.GONE);

                holder.switch_name.setText(mSceneInfo.getName());
                String text = context.getString(R.string.last_update)
                        + ": "
                        + UsefulBits.getFormattedDate(context,
                        mSceneInfo.getLastUpdateDateTime().getTime());
                holder.signal_level.setText(text);
                holder.switch_battery_level.setText(DomoticzValues.Scene.Type.SCENE);

                Picasso.get().load(DomoticzIcons.getDrawableIcon(
                        DomoticzValues.Scene.Type.SCENE.toLowerCase(),
                        null,
                        null,
                        false,
                        false,
                        null)).into(holder.iconRow);

                if (holder.buttonOn != null) {
                    holder.buttonOn.setId(mSceneInfo.getIdx());
                    //  holder.buttonOn.setText(context.getString(R.string.button_state_on));
                    holder.buttonOn.setOnClickListener(view -> handleClick(view.getId(), true));
                    if (holder.isProtected) {
                        holder.buttonOn.setEnabled(false);
                    }
                }

                holder.buttonTimer.setId(mSceneInfo.getIdx());
                holder.buttonTimer.setOnClickListener(v -> handleTimerButtonClick(v.getId()));
                if (mSceneInfo.hasTimers()) {
                    holder.buttonTimer.setVisibility(View.VISIBLE);
                }

                if (holder.likeButton != null) {
                    holder.likeButton.setId(mSceneInfo.getIdx());
                    holder.likeButton.setLiked(mSceneInfo.getFavoriteBoolean());
                    holder.likeButton.setOnLikeListener(new OnLikeListener() {
                        @Override
                        public void liked(LikeButton likeButton) {
                            handleLikeButtonClick(likeButton.getId(), true);
                        }

                        @Override
                        public void unLiked(LikeButton likeButton) {
                            handleLikeButtonClick(likeButton.getId(), false);
                        }
                    });
                }
                if (holder.buttonLog != null) {
                    holder.buttonLog.setId(mSceneInfo.getIdx());
                    holder.buttonLog.setOnClickListener(v -> handleLogButtonClick(v.getId()));
                }
            } else if (mSceneInfo.getType().equalsIgnoreCase(DomoticzValues.Scene.Type.GROUP)) {
                holder.isProtected = mSceneInfo.isProtected();

                setButtons(holder, Buttons.GROUP);

                if (holder.buttonNotifications != null)
                    holder.buttonNotifications.setVisibility(View.GONE);

                holder.switch_name.setText(mSceneInfo.getName());

                String text = context.getString(R.string.last_update)
                        + ": "
                        + UsefulBits.getFormattedDate(context,
                        mSceneInfo.getLastUpdateDateTime().getTime());

                holder.signal_level.setText(text);
                holder.switch_battery_level.setText(DomoticzValues.Scene.Type.GROUP);
                if (holder.buttonOn != null) {
                    holder.buttonOn.setId(mSceneInfo.getIdx());
                    holder.buttonOn.setOnClickListener(v -> handleClick(v.getId(), true));
                }

                if (holder.buttonOff != null) {
                    holder.buttonOff.setId(mSceneInfo.getIdx());
                    holder.buttonOff.setOnClickListener(v -> handleClick(v.getId(), false));
                }

                holder.buttonTimer.setId(mSceneInfo.getIdx());
                holder.buttonTimer.setOnClickListener(v -> handleTimerButtonClick(v.getId()));
                if (mSceneInfo.hasTimers()) {
                    holder.buttonTimer.setVisibility(View.VISIBLE);
                }

                Picasso.get().load(DomoticzIcons.getDrawableIcon(
                        DomoticzValues.Scene.Type.GROUP.toLowerCase(),
                        null,
                        null,
                        mSceneInfo.getStatusInBoolean(),
                        false,
                        null)).into(holder.iconRow);

                if (!mSceneInfo.getStatusInBoolean())
                    holder.iconRow.setAlpha(0.5f);
                else
                    holder.iconRow.setAlpha(1f);

                if (holder.likeButton != null) {
                    holder.likeButton.setId(mSceneInfo.getIdx());
                    holder.likeButton.setLiked(mSceneInfo.getFavoriteBoolean());
                    holder.likeButton.setOnLikeListener(new OnLikeListener() {
                        @Override
                        public void liked(LikeButton likeButton) {
                            handleLikeButtonClick(likeButton.getId(), true);
                        }

                        @Override
                        public void unLiked(LikeButton likeButton) {
                            handleLikeButtonClick(likeButton.getId(), false);
                        }
                    });
                }
                if (holder.buttonLog != null) {
                    holder.buttonLog.setId(mSceneInfo.getIdx());
                    holder.buttonLog.setOnClickListener(v -> handleLogButtonClick(v.getId()));
                }
            } else throw new NullPointerException("Scene type not supported in the adapter for:\n"
                    + mSceneInfo);
            holder.itemView.setOnClickListener(v -> listener.onItemClicked(v, position));
        }
    }

    @Override
    public int getItemCount() {
        return filteredData != null ? filteredData.size() : 0;
    }

    @Override
    public long getItemId(int position) {
        if (filteredData != null && position < filteredData.size()) {
            return filteredData.get(position).getIdx();
        }
        return RecyclerView.NO_ID;
    }

    public void setButtons(DataObjectHolder holder, int button) {
        if (holder.contentWrapper != null)
            holder.contentWrapper.setVisibility(View.VISIBLE);
        if (holder.buttonLog != null) {
            holder.buttonLog.setVisibility(View.GONE);
        }
        if (holder.buttonTimer != null) {
            holder.buttonTimer.setVisibility(View.GONE);
        }
        if (holder.buttonOff != null) {
            holder.buttonOff.setVisibility(View.GONE);
        }
        if (holder.buttonOn != null) {
            holder.buttonOn.setVisibility(View.GONE);
        }
        if (holder.switch_name != null)
            holder.switch_name.setVisibility(View.VISIBLE);
        if (holder.signal_level != null)
            holder.signal_level.setVisibility(View.VISIBLE);
        if (holder.switch_battery_level != null)
            holder.switch_battery_level.setVisibility(View.VISIBLE);
        if (holder.iconRow != null)
            holder.iconRow.setVisibility(View.VISIBLE);

        switch (button) {
            case Buttons.SCENE:
                if (holder.contentWrapper != null)
                    holder.contentWrapper.setVisibility(View.VISIBLE);
                holder.buttonOn.setVisibility(View.VISIBLE);
                holder.buttonLog.setVisibility(View.VISIBLE);
                break;
            case Buttons.GROUP:
                if (holder.contentWrapper != null)
                    holder.contentWrapper.setVisibility(View.VISIBLE);
                holder.buttonOn.setVisibility(View.VISIBLE);
                holder.buttonOff.setVisibility(View.VISIBLE);
                holder.buttonLog.setVisibility(View.VISIBLE);
                break;
        }
    }

    private void handleLikeButtonClick(int idx, boolean checked) {
        listener.onLikeButtonClick(idx, checked);
    }

    private void handleLogButtonClick(int idx) {
        listener.onLogButtonClick(idx);
    }

    public void handleClick(int idx, boolean action) {
        listener.onSceneClick(idx, action);
    }

    private void handleTimerButtonClick(int idx) {
        listener.onTimerButtonClick(idx);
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
        filteredData.remove(position);
        notifyItemRemoved(position);
    }

    private void swap(int firstPosition, int secondPosition) {
        if (firstPosition == (secondPosition + 1) || firstPosition == (secondPosition - 1)) {
            Collections.swap(filteredData, firstPosition, secondPosition);
            notifyItemMoved(firstPosition, secondPosition);
        } else {
            if (firstPosition < secondPosition) {
                for (int i = firstPosition; i < secondPosition; i++) {
                    Collections.swap(filteredData, i, i + 1);
                    notifyItemMoved(i, i + 1);
                }
            } else {
                for (int i = firstPosition; i > secondPosition; i--) {
                    Collections.swap(filteredData, i, i - 1);
                    notifyItemMoved(i, i - 1);
                }
            }
        }

        mCustomSorting = AdSlot.sortIds(filteredData, d -> d.getIdx());
    }

    interface Buttons {
        int SCENE = 0;
        int GROUP = 1;
    }

    public static class DataObjectHolder extends RecyclerView.ViewHolder {
        TextView switch_name, signal_level, switch_battery_level;
        Boolean isProtected;
        ImageView iconRow;
        LikeButton likeButton;
        LinearLayout extraPanel;
        Button buttonOn, buttonOff;
        Chip buttonLog, buttonTimer, buttonNotifications;
        ImageView infoIcon;
        RelativeLayout contentWrapper;

        public DataObjectHolder(View itemView) {
            super(itemView);

            contentWrapper = itemView.findViewById(R.id.contentWrapper);
            buttonOn = itemView.findViewById(R.id.on_button);
            signal_level = itemView.findViewById(R.id.switch_signal_level);
            iconRow = itemView.findViewById(R.id.rowIcon);
            switch_name = itemView.findViewById(R.id.switch_name);
            switch_battery_level = itemView.findViewById(R.id.switch_battery_level);
            infoIcon = itemView.findViewById(R.id.widget_info_icon);
            buttonLog = itemView.findViewById(R.id.log_button);
            buttonTimer = itemView.findViewById(R.id.timer_button);
            buttonNotifications = itemView.findViewById(R.id.notifications_button);
            likeButton = itemView.findViewById(R.id.fav_button);

            if (buttonTimer != null)
                buttonTimer.setVisibility(View.GONE);
            if (buttonNotifications != null)
                buttonNotifications.setVisibility(View.GONE);

            likeButton = itemView.findViewById(R.id.fav_button);
            iconRow = itemView.findViewById(R.id.rowIcon);
            buttonLog = itemView.findViewById(R.id.log_button);
            buttonOff = itemView.findViewById(R.id.off_button);

            extraPanel = itemView.findViewById(R.id.extra_panel);
            if (extraPanel != null)
                extraPanel.setVisibility(View.GONE);
        }
    }

    /**
     * Item filter
     */
    private class ItemFilter extends Filter {
        @Override
        protected FilterResults performFiltering(CharSequence constraint) {

            String filterString = constraint.toString().toLowerCase();

            FilterResults results = new FilterResults();

            final ArrayList<SceneInfo> list = data;

            int count = list.size();
            final ArrayList<SceneInfo> devicesInfos = new ArrayList<>(count);

            SceneInfo filterableObject;
            for (int i = 0; i < count; i++) {
                filterableObject = list.get(i);
                if (filterableObject.getName().toLowerCase().contains(filterString) || AdSlot.isAd(filterableObject.getIdx())) {
                    devicesInfos.add(filterableObject);
                }
            }
            results.values = devicesInfos;
            results.count = devicesInfos.size();
            return results;
        }

        @SuppressWarnings("unchecked")
        @Override
        protected void publishResults(CharSequence constraint, FilterResults results) {
            filteredData = (ArrayList<SceneInfo>) results.values;
            notifyDataSetChanged();
        }
    }
}