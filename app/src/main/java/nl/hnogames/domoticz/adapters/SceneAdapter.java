
package nl.hnogames.domoticz.adapters;

import android.content.Context;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Filter;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.ads.nativead.NativeAd;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.ads.NativeAdSlot;
import nl.hnogames.domoticz.ads.NativeAdViewHolder;
import nl.hnogames.domoticz.helpers.ItemMoveAdapter;
import nl.hnogames.domoticz.interfaces.ScenesClickListener;
import nl.hnogames.domoticz.ui.device.AndroidLabelSource;
import nl.hnogames.domoticz.ui.device.DeviceControl;
import nl.hnogames.domoticz.ui.device.DeviceKey;
import nl.hnogames.domoticz.ui.device.KeySource;
import nl.hnogames.domoticz.ui.device.DeviceUiMapper;
import nl.hnogames.domoticz.ui.device.DeviceUiModel;
import nl.hnogames.domoticz.ui.device.MapperConfig;
import nl.hnogames.domoticz.ui.device.card.AdHoldBack;
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks;
import nl.hnogames.domoticz.ui.device.card.Density;
import nl.hnogames.domoticz.ui.device.card.DeviceCardView;
import nl.hnogames.domoticz.ui.device.card.SceneCardActions;
import nl.hnogames.domoticz.ui.device.card.SceneCardEvent;
import nl.hnogames.domoticz.ui.device.card.SceneCommand;
import nl.hnogames.domoticz.ui.device.card.SceneMenuItem;
import nl.hnogames.domoticz.ui.device.card.SceneMenuPopup;
import nl.hnogames.domoticz.ui.device.card.SceneModels;
import nl.hnogames.domoticz.ui.device.card.SpanVersionObserver;
import nl.hnogames.domoticz.ui.device.card.TileSpanSource;
import nl.hnogames.domoticz.ui.device.detail.DetailActions;
import nl.hnogames.domoticz.ui.device.detail.DetailIntent;
import nl.hnogames.domoticz.ui.device.detail.DetailLookup;
import nl.hnogames.domoticz.ui.device.detail.DetailObservers;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticzapi.Containers.SceneInfo;
import nl.hnogames.domoticzapi.Domoticz;

public class SceneAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> implements ItemMoveAdapter, TileSpanSource {

    private static final String TAG = SceneAdapter.class.getSimpleName();
    /** View type of a scene or group card; must differ from {@link AdSlot#VIEW_TYPE_AD}. */
    static final int VIEW_TYPE_CARD_ROW = 1;
    /** View type of a grid tile; the same models, a different card layout. */
    static final int VIEW_TYPE_CARD_TILE = 2;
    /** Payload of a favourite change: the card is rebound in place, without the default change animation. */
    private static final String PAYLOAD_FAVORITE = "favorite";
    public static List<String> mCustomSorting;
    private final ScenesClickListener listener;
    private final Context context;
    private final Domoticz domoticz;
    private final SharedPrefUtil mSharedPrefs;
    private final ItemFilter mFilter = new ItemFilter();
    public ArrayList<SceneInfo> filteredData = null;
    private final DeviceUiMapper mapper = new DeviceUiMapper(new MapperConfig(), AndroidLabelSource.INSTANCE);
    private volatile ArrayList<SceneInfo> data = null;
    /** Card models by idx, built in {@link #setData}; the adapter only looks them up when binding. */
    private HashMap<Integer, DeviceUiModel> models = new HashMap<>();
    private boolean dragEnabled = false;
    private NativeAdSlot<NativeAd> adSlot;
    private boolean destroyed = false;
    /** Cards are tiles (Switches/Scenes page) instead of list rows; set before the adapter is attached. */
    private boolean tileMode = false;
    /** The ad item while it is held back (tile mode, no ad loaded yet). */
    private final AdHoldBack<SceneInfo> adHold = new AdHoldBack<>(d -> AdSlot.isAd(d.getIdx()));
    private final SpanVersionObserver spanVersion = new SpanVersionObserver();
    /** Hears every change of a model, for the open detail sheet; owned by the page, null until it attaches. */
    private DetailObservers detailObservers;

    public SceneAdapter(Context context,
                        Domoticz mDomoticz,
                        ArrayList<SceneInfo> data,
                        ScenesClickListener listener) {
        super();
        setHasStableIds(true);
        registerAdapterDataObserver(spanVersion);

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
        ArrayList<SceneInfo> sortedData = holdBackAd(SortData(data));
        this.data = sortedData;
        this.filteredData = sortedData;
        this.models = SceneModels.build(sortedData, mapper);
        if (detailObservers != null)
            detailObservers.setData(modelsByKey());
    }

    /**
     * In tile mode the ad item is not in the list while no ad is loaded (a hidden item would take a grid cell); it is
     * loaded from here, and {@link #notifyAdChanged} inserts it at index 1 once it is there.
     */
    private ArrayList<SceneInfo> holdBackAd(ArrayList<SceneInfo> list) {
        return adHold.hold(list, tileMode && !destroyed, () -> {
            if (adSlot == null)
                adSlot = NativeAdSlot.create(context, this::notifyAdChanged);
            adSlot.onBind();
            return adSlot.getAd() != null;
        });
    }

    /** Shows the cards as grid tiles. Changing it after the first bind rebuilds every item. */
    public void setTileMode(boolean tileMode) {
        if (this.tileMode == tileMode)
            return;
        this.tileMode = tileMode;
        if (data != null) {
            // the first setData ran in the constructor, before the mode was known
            if (tileMode) {
                ArrayList<SceneInfo> held = holdBackAd(data);
                this.data = held;
                this.filteredData = held;
            } else {
                SceneInfo held = adHold.release();
                if (held != null) {
                    data.add(AdHoldBack.insertIndex(data.size()), held);
                    this.filteredData = data;
                }
            }
        }
        notifyDataSetChanged();
    }

    public boolean isTileMode() {
        return tileMode;
    }

    /** A card was held and released without moving it in sort mode: a tile opens Details, a row shows its menu. */
    public void onHoldReleased(RecyclerView.ViewHolder holder) {
        if (destroyed || !(holder instanceof CardHolder))
            return;
        CardHolder card = (CardHolder) holder;
        if (card.card.getDensity() == Density.TILE)
            card.onDetails(null);
        else
            card.onMenu(null);
    }

    @Override
    public long spanVersion() {
        return spanVersion.getVersion();
    }

    /** Scenes and groups are one column wide; the ad's span is ignored by the packing. */
    @NonNull
    @Override
    public int[] wantedSpans() {
        int[] spans = new int[filteredData != null ? filteredData.size() : 0];
        Arrays.fill(spans, 1);
        return spans;
    }

    @Override
    public int adPosition() {
        if (filteredData == null)
            return -1;
        for (int i = 0; i < filteredData.size(); i++) {
            if (AdSlot.isAd(filteredData.get(i).getIdx()))
                return i;
        }
        return -1;
    }

    private HashMap<DeviceKey, DeviceUiModel> modelsByKey() {
        HashMap<DeviceKey, DeviceUiModel> byKey = new HashMap<>(models.size() * 2);
        for (DeviceUiModel model : models.values())
            byKey.put(model.getKey(), model);
        return byKey;
    }

    /**
     * Attaches the observers of the open detail sheet (null detaches). The page keeps one instance for all its adapters;
     * attaching tells the observers about the data this adapter has.
     */
    public void setDetailObservers(DetailObservers observers) {
        this.detailObservers = observers;
        if (observers != null && data != null)
            observers.setData(modelsByKey());
    }

    /**
     * The model of {@code key} for the detail sheet. Looks at all the data, not at the filtered list, so a search
     * filter does not make a scene Missing.
     */
    public DetailLookup lookup(DeviceKey key) {
        if (data == null)
            return DetailLookup.Loading.INSTANCE;
        DeviceUiModel model = key.getSource() == KeySource.SCENE && !AdSlot.isAd(key.getIdx()) ? models.get(key.getIdx()) : null;
        return model != null ? new DetailLookup.Found(model) : DetailLookup.Missing.INSTANCE;
    }

    /** Sends what the user did in the detail sheet through the same dispatch as the cards. */
    public void onDetailIntent(DeviceKey key, DetailIntent intent) {
        DeviceUiModel model = key.getSource() == KeySource.SCENE ? models.get(key.getIdx()) : null;
        if (model != null)
            dispatch(DetailActions.sceneCommand(model, intent));
    }

    /**
     * Whether the touch helper is attached. While dragging is on the cards have no long-click listener, so
     * the drag keeps working.
     */
    public void setDragEnabled(boolean enabled) {
        if (dragEnabled == enabled)
            return;
        dragEnabled = enabled;
        if (!enabled)
            // the touch helper is detached mid-drag: its clearView never runs
            onDragActive(false);
        notifyDataSetChanged();
    }

    /**
     * Shows the favourite state of a scene or group at once (optimistic); call again with the old value to revert.
     */
    public void setFavorite(int idx, boolean favorite) {
        DeviceUiModel model = models.get(idx);
        if (model == null)
            return;
        DeviceUiModel updated = model.withFavorite(favorite);
        if (updated == model)
            return;
        models.put(idx, updated);
        if (detailObservers != null)
            detailObservers.notifyChanged(updated.getKey(), updated);
        if (filteredData == null)
            return;
        for (int i = 0; i < filteredData.size(); i++) {
            if (filteredData.get(i).getIdx() == idx) {
                notifyItemChanged(i, PAYLOAD_FAVORITE);
                return;
            }
        }
    }

    public Filter getFilter() {
        return mFilter;
    }

    @Override
    public int getItemViewType(int position) {
        if (filteredData != null && position < filteredData.size()
                && AdSlot.isAd(filteredData.get(position).getIdx()))
            return tileMode ? AdSlot.VIEW_TYPE_AD_TILE : AdSlot.VIEW_TYPE_AD;
        return tileMode ? VIEW_TYPE_CARD_TILE : VIEW_TYPE_CARD_ROW;
    }

    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        if (AdSlot.isAdViewType(viewType))
            return new NativeAdViewHolder(LayoutInflater.from(parent.getContext())
                    .inflate(viewType == AdSlot.VIEW_TYPE_AD_TILE ? R.layout.item_native_ad_tile : R.layout.item_native_ad,
                            parent, false));
        return new CardHolder((DeviceCardView) LayoutInflater.from(parent.getContext())
                .inflate(viewType == VIEW_TYPE_CARD_TILE ? R.layout.item_device_tile : R.layout.item_device_row, parent, false));
    }

    /**
     * The model of the item the holder shows right now, or null. Looked up at click time because the position
     * and the model change while a holder is alive.
     */
    private DeviceUiModel currentModel(RecyclerView.ViewHolder holder) {
        int position = holder.getBindingAdapterPosition();
        if (filteredData == null || position == RecyclerView.NO_POSITION || position >= filteredData.size())
            return null;
        return models.get(filteredData.get(position).getIdx());
    }

    private void dispatch(SceneCommand command) {
        switch (command.getKind()) {
            case SCENE_CLICK:
                listener.onSceneClick(command.getIdx(), command.getFlag());
                break;
            case INFO:
                listener.onItemLongClicked(command.getIdx());
                break;
            case DETAILS:
                listener.onDetailsRequested(command.getIdx());
                break;
            case LOG:
                listener.onLogButtonClick(command.getIdx());
                break;
            case TIMERS:
                listener.onTimerButtonClick(command.getIdx());
                break;
            case LIKE:
                listener.onLikeButtonClick(command.getIdx(), command.getFlag());
                break;
            default:
                break;
        }
    }

    /** Routes an event of the card; the menu command is shown at the card, everything else is dispatched. */
    private void route(DeviceUiModel model, SceneCardEvent event, DeviceCardView card) {
        SceneCommand command = SceneCardActions.route(model, event, dragEnabled, card.getDensity());
        if (command.getKind() == SceneCommand.Kind.MENU)
            showMenu(model, card);
        else
            dispatch(command);
    }

    private void showMenu(final DeviceUiModel model, View anchor) {
        final List<SceneMenuItem> items = SceneCardActions.menu(model);
        SceneMenuPopup.show(anchor, model, items, item ->
                dispatch(SceneCardActions.route(model, new SceneCardEvent.Menu(item), dragEnabled)));
    }

    private class CardHolder extends RecyclerView.ViewHolder implements DeviceCardCallbacks {
        final DeviceCardView card;

        CardHolder(DeviceCardView card) {
            super(card);
            this.card = card;
        }

        @Override
        public void onBody(DeviceUiModel m) {
            DeviceUiModel current = currentModel(this);
            if (current != null)
                route(current, SceneCardEvent.Body.INSTANCE, card);
        }

        @Override
        public void onLongPress(DeviceUiModel m) {
            DeviceUiModel current = currentModel(this);
            if (current != null)
                route(current, SceneCardEvent.LongPress.INSTANCE, card);
        }

        @Override
        public void onOverflow(DeviceUiModel m, View anchor) {
            DeviceUiModel current = currentModel(this);
            if (current != null)
                showMenu(current, anchor);
        }

        @Override
        public void onMenu(DeviceUiModel m) {
            DeviceUiModel current = currentModel(this);
            if (current != null)
                showMenu(current, card);
        }

        @Override
        public void onDetails(DeviceUiModel m) {
            DeviceUiModel current = currentModel(this);
            if (current != null)
                route(current, new SceneCardEvent.Menu(SceneMenuItem.INFO), card);
        }

        @Override
        public void onControl(DeviceUiModel m, DeviceControl c, int arg) {
            DeviceUiModel current = currentModel(this);
            if (current != null)
                route(current, new SceneCardEvent.Control(c, arg), card);
        }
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
        // the insert dragEnded() may return is discarded on purpose: the adapter is going away
        adHold.dragEnded();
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
        if (adSlot != null && adSlot.getAd() != null)
            insertArrivedAd(adHold.arrived());
    }

    /**
     * The ad has arrived: it joins the list at index 1, where it stays. The lists are replaced, not changed in place,
     * since a running filter reads {@code data} on its own thread.
     */
    private void insertArrivedAd(SceneInfo ad) {
        if (destroyed || ad == null || filteredData == null)
            return;
        final ArrayList<SceneInfo> current = data; // volatile: read once
        boolean same = current == filteredData;
        int at = AdHoldBack.insertIndex(filteredData.size());
        ArrayList<SceneInfo> shown = new ArrayList<>(filteredData);
        shown.add(at, ad);
        if (current != null && !same) {
            ArrayList<SceneInfo> all = new ArrayList<>(current);
            all.add(AdHoldBack.insertIndex(all.size()), ad);
            data = all;
        }
        filteredData = shown;
        if (same)
            data = shown;
        notifyItemInserted(at);
    }

    @Override
    public void onDragActive(boolean active) {
        if (active)
            adHold.dragStarted();
        else
            insertArrivedAd(adHold.dragEnded());
    }

    @Override
    public void onBindViewHolder(RecyclerView.ViewHolder viewHolder, int position, java.util.List<Object> payloads) {
        if (viewHolder instanceof NativeAdViewHolder && payloads.contains(AdSlot.PAYLOAD_AD_CHANGED)) {
            bindAd((NativeAdViewHolder) viewHolder);
            return;
        }
        if (viewHolder instanceof CardHolder && payloads.contains(PAYLOAD_FAVORITE)) {
            // rebind the same holder in place, without the change animation of a full item change
            bindCard((CardHolder) viewHolder, position);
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
        bindCard((CardHolder) viewHolder, position);
    }

    private void bindCard(CardHolder holder, int position) {
        if (filteredData == null || position >= filteredData.size())
            return;
        int idx = filteredData.get(position).getIdx();
        DeviceUiModel model = models.get(idx);
        if (model == null) {
            // a row without a model has nothing to show: log it and blank the card instead of keeping stale content
            Log.e(TAG, "No UI model for scene " + idx);
            holder.card.clear();
            return;
        }
        holder.card.bind(model, holder, dragEnabled);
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

    @Override
    public boolean onItemMove(int fromPosition, int toPosition) {
        if (filteredData == null || fromPosition < 0 || toPosition < 0 || fromPosition >= filteredData.size() || toPosition >= filteredData.size())
            return false;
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
        // the ad stays at its index when a tile is dragged across it
        for (int[] m : AdHoldBack.moveKeepingAd(filteredData, firstPosition, secondPosition, d -> AdSlot.isAd(d.getIdx())))
            notifyItemMoved(m[0], m[1]);

        mCustomSorting = AdSlot.sortIds(filteredData, d -> d.getIdx());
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
            ArrayList<SceneInfo> result = (ArrayList<SceneInfo>) results.values;
            // an ad inserted while the filter ran is not in its result
            final ArrayList<SceneInfo> current = data; // volatile: read once
            AdHoldBack.restoreAd(result, current, d -> AdSlot.isAd(d.getIdx()));
            filteredData = result;
            notifyDataSetChanged();
        }
    }
}