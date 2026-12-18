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

import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import com.squareup.picasso.Callback;
import com.squareup.picasso.MemoryPolicy;
import com.squareup.picasso.NetworkPolicy;
import com.squareup.picasso.Picasso;
import com.squareup.picasso.RequestCreator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.function.BooleanSupplier;
import java.util.LinkedHashMap;
import java.util.List;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.utils.CameraUtil;
import nl.hnogames.domoticz.utils.PicassoUtil;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.ads.AdVisibility;
import nl.hnogames.domoticz.ads.NativeAdSlot;
import nl.hnogames.domoticz.ads.NativeAdViewHolder;
import nl.hnogames.domoticz.helpers.ItemMoveAdapter;
import nl.hnogames.domoticz.interfaces.switchesClickListener;
import nl.hnogames.domoticz.ui.device.AndroidLabelSource;
import nl.hnogames.domoticz.ui.device.DeviceControl;
import nl.hnogames.domoticz.ui.device.DeviceKey;
import nl.hnogames.domoticz.ui.device.DeviceUiMapper;
import nl.hnogames.domoticz.ui.device.DeviceUiModel;
import nl.hnogames.domoticz.ui.device.KeySource;
import nl.hnogames.domoticz.ui.device.MapperConfig;
import nl.hnogames.domoticz.ui.device.SparkKey;
import nl.hnogames.domoticz.ui.device.card.AdHoldBack;
import nl.hnogames.domoticz.ui.device.card.Density;
import nl.hnogames.domoticz.ui.device.card.DeviceCardActions;
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks;
import nl.hnogames.domoticz.ui.device.card.DeviceCardEvent;
import nl.hnogames.domoticz.ui.device.card.DeviceCardModels;
import nl.hnogames.domoticz.ui.device.card.DeviceCardView;
import nl.hnogames.domoticz.ui.device.card.DeviceCommand;
import nl.hnogames.domoticz.ui.device.card.DeviceMenuItem;
import nl.hnogames.domoticz.ui.device.card.SpanVersionObserver;
import nl.hnogames.domoticz.ui.device.card.TileSpan;
import nl.hnogames.domoticz.ui.device.card.TileSpanSource;
import nl.hnogames.domoticz.ui.device.color.ColorDeviceSync;
import nl.hnogames.domoticz.ui.device.color.ColorValue;
import nl.hnogames.domoticz.ui.device.detail.DetailActions;
import nl.hnogames.domoticz.ui.device.detail.DetailIntent;
import nl.hnogames.domoticz.ui.device.detail.DetailLookup;
import nl.hnogames.domoticz.ui.device.detail.DetailObservers;
import nl.hnogames.domoticz.ui.device.spark.SparkLive;
import nl.hnogames.domoticz.ui.device.spark.SparkLoader;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

/**
 * The shared part of the pages that show devices as cards. The card models are built in {@link #setData}; a card only
 * reports what the user did, {@link DeviceCardActions} turns that into a {@link DeviceCommand} and the
 * {@link DeviceCardDispatcher} hands it to the {@link switchesClickListener}. The listener ends every send by calling
 * {@link #updateDevice}.
 * <p>
 * A page that sits behind a header (EasyHeaderFooterAdapter) passes the number of header rows as {@code headerOffset}:
 * the positions the RecyclerView reports (touch helper, bound holders) count them, the list of this adapter does not.
 * <p>
 * This relies on EasyHeaderFooterAdapter 3.0.0 (checked in its classes.jar): it registers an observer on the inner
 * adapter and re-sends every notify with the header count added, so this adapter notifies with its own list indexes
 * (without the offset) and the wrapper translates them. Two quirks of that observer: a move is re-sent as a range
 * change (not an animated move), and it answers Long.MIN_VALUE as the id of the header and passes the inner
 * ids through.
 */
public abstract class DeviceCardListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder>
        implements ItemMoveAdapter, DeviceCardDispatcher.OptimisticSink, AdVisibility, TileSpanSource, ColorDeviceSync {
    private static final String TAG = DeviceCardListAdapter.class.getSimpleName();
    /** View type of a device card (a grid tile); must differ from {@link AdSlot#VIEW_TYPE_AD_TILE}. */
    static final int VIEW_TYPE_CARD_TILE = 2;
    /** Payload of a favourite change: the card is rebound in place, without the default change animation. */
    private static final String PAYLOAD_FAVORITE = "favorite";
    /** Payload of a state change of one device: rebound in place. */
    private static final String PAYLOAD_STATE = "state";

    protected final Context context;
    protected final SharedPrefUtil mSharedPrefs;
    protected final DeviceUiMapper mapper;
    private final DeviceCardDispatcher dispatcher;
    private final String sortName;
    private final int headerOffset;
    private final ItemFilter mFilter = new ItemFilter();
    public ArrayList<DevicesInfo> filteredData = null;
    private volatile ArrayList<DevicesInfo> data = null;
    /** Card models by key, built in {@link #setData}; the adapter only looks them up when binding. */
    private LinkedHashMap<DeviceKey, DeviceUiModel> models = new LinkedHashMap<>();
    private boolean dragEnabled = false;
    /** A tile's level drag is claimed; the touch helper starts no reorder meanwhile (ItemMoveAdapter.isFillDragActive). */
    private boolean fillDragActive = false;
    private RecyclerView recyclerView;
    private NativeAdSlot<NativeAd> adSlot;
    /** The ad item of the last {@link #setData} while it is held back (no ad loaded yet). */
    private final AdHoldBack<DevicesInfo> adHold = new AdHoldBack<>(d -> AdSlot.isAd(d.getIdx()));
    private boolean destroyed = false;
    private Domoticz domoticz;
    private Picasso picasso;
    private final SparkLoader sparkLoader;
    /** Hears every change of a model, for the open detail sheet; owned by the page, null until it attaches. */
    private DetailObservers detailObservers;

    /**
     * A subclass calls {@link #setData} at the end of its constructor, once its custom sorting is available.
     *
     * @param sortName     name under which the custom sort order is saved
     * @param headerOffset number of header rows in front of the list (0 for none)
     */
    protected DeviceCardListAdapter(Context context,
                                    ServerUtil serverUtil,
                                    switchesClickListener listener,
                                    String sortName,
                                    int headerOffset) {
        super();
        setHasStableIds(true);
        this.context = context;
        this.sortName = sortName;
        this.headerOffset = headerOffset;
        mSharedPrefs = new SharedPrefUtil(context);
        ConfigInfo configInfo = serverUtil.getActiveServer().getConfigInfo(context);
        this.mapper = new DeviceUiMapper(new MapperConfig(
                configInfo != null ? configInfo.getTempSign() : "",
                configInfo != null ? configInfo.getWindSign() : "",
                mSharedPrefs.addCameraToDashboard()), AndroidLabelSource.INSTANCE);
        this.dispatcher = new DeviceCardDispatcher(context, listener, this);
        this.sparkLoader = new SparkLoader(context, serverUtil.getActiveServer().getServerUniqueId());
        // registered first, so the version is already new when the layout hears of a change
        registerAdapterDataObserver(spanVersion);
    }

    /** Counts every change of the item list, for {@link TileSpanSource}. */
    private final SpanVersionObserver spanVersion = new SpanVersionObserver();

    @Override
    public long spanVersion() {
        return spanVersion.getVersion();
    }

    @NonNull
    @Override
    public int[] wantedSpans() {
        int n = filteredData != null ? filteredData.size() : 0;
        int[] spans = new int[n];
        for (int i = 0; i < n; i++)
            spans[i] = tileSpanAt(i);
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

    /** The saved custom order (see {@link DeviceCardModels#sortToken}); null when there is none. */
    protected abstract List<String> getCustomSorting();

    protected abstract void setCustomSorting(List<String> sorting);

    public void setData(ArrayList<DevicesInfo> data) {
        if (data == null)
            data = new ArrayList<>();

        if (this.filteredData != null)
            SaveSorting();
        ArrayList<DevicesInfo> sortedData = holdBackAd(SortData(data));
        this.data = sortedData;
        this.filteredData = sortedData;
        this.models = DeviceCardModels.build(sortedData, mapper);
        for (DevicesInfo device : sortedData)
            updateLiveValue(device);
        // attached cards whose series is past its TTL ask again (no-op while nothing is attached)
        sparkLoader.refresh(true);
        if (detailObservers != null)
            detailObservers.setData(models);
    }

    /**
     * The ad item is not in the list while no ad is loaded: a hidden item would still take a grid cell
     * (a hole) or a whole row (a stretched neighbour). The ad is loaded from here, not from its holder's bind, since
     * a held-back ad has no holder; {@link #notifyAdChanged} inserts it at index 1 once it is there.
     * Returns [list] itself when nothing is held back, else a copy without the ad.
     */
    private ArrayList<DevicesInfo> holdBackAd(ArrayList<DevicesInfo> list) {
        return adHold.hold(list, !destroyed, () -> {
            if (adSlot == null)
                adSlot = NativeAdSlot.create(context, this::notifyAdChanged);
            adSlot.onBind();
            return adSlot.getAd() != null;
        });
    }

    /**
     * Attaches the observers of the open detail sheet (null detaches). The page keeps one instance for all its adapters;
     * attaching tells the observers about the data this adapter has.
     */
    public void setDetailObservers(DetailObservers observers) {
        this.detailObservers = observers;
        if (observers != null && data != null)
            observers.setData(models);
    }

    /**
     * The model of {@code key} for the detail sheet. Looks at all the data, not at the filtered list, so a search
     * filter does not make a device Missing.
     */
    public DetailLookup lookup(DeviceKey key) {
        if (data == null)
            return DetailLookup.Loading.INSTANCE;
        DevicesInfo device = findDevice(key);
        DeviceUiModel model = device != null ? models.get(key) : null;
        return model != null ? new DetailLookup.Found(model) : DetailLookup.Missing.INSTANCE;
    }

    /** Sends what the user did in the detail sheet through the same dispatcher as the cards. */
    public void onDetailIntent(DeviceKey key, DetailIntent intent) {
        DevicesInfo device = findDevice(key);
        DeviceUiModel model = models.get(key);
        if (device != null && model != null)
            dispatch(device, DetailActions.command(model, intent));
    }

    private void notifyDetail(DeviceKey key) {
        if (detailObservers != null)
            detailObservers.notifyChanged(key, models.get(key));
    }

    /**
     * Sets when the sparklines may be requested: the owning fragment is resumed and is the visible page (a ViewPager
     * neighbour keeps its views attached but is not visible). Call {@link #refreshSparks} when it becomes true.
     */
    public void setSparkVisibleGate(BooleanSupplier gate) {
        sparkLoader.setVisibleGate(gate == null ? null : gate::getAsBoolean);
    }

    /** Asks again for the sparklines of the attached cards, after the list became visible. */
    public void refreshSparks() {
        sparkLoader.refresh(false);
    }

    /** A card was held and released without moving it in sort mode: it opens Details. */
    public void onHoldReleased(RecyclerView.ViewHolder holder) {
        if (destroyed || !(holder instanceof CardHolder))
            return;
        ((CardHolder) holder).onDetails(null);
    }

    /**
     * Whether the touch helper is attached. While dragging is on the cards have no long-click listener, so
     * the drag keeps working.
     */
    public void setDragEnabled(boolean enabled) {
        if (dragEnabled == enabled)
            return;
        dragEnabled = enabled;
        if (!enabled) {
            // the touch helper is detached mid-drag: its clearView never runs
            onDragActive(false);
            fillDragActive = false;
        }
        notifyDataSetChanged();
    }

    /**
     * Shows the favourite state of a device at once (optimistic); call again with the old value to revert.
     */
    public void setFavorite(DeviceKey key, boolean favorite) {
        DeviceUiModel model = models.get(key);
        if (model == null)
            return;
        DeviceUiModel updated = model.withFavorite(favorite);
        if (updated == model)
            return;
        models.put(key, updated);
        rebind(key, PAYLOAD_FAVORITE);
        notifyDetail(key);
    }

    /**
     * Shows what the card is going to look like when {@code command} succeeds (a switch, a level or a selector), before
     * it is sent. The listener ends every send with {@link #updateDevice}, which puts the real state back.
     */
    @Override
    public void applyOptimistic(DeviceKey key, DeviceCommand command) {
        DeviceUiModel model = models.get(key);
        if (model == null)
            return;
        DeviceUiModel updated = DeviceCardModels.optimistic(model, command);
        if (updated == model)
            return;
        models.put(key, updated);
        rebind(key, PAYLOAD_STATE);
        notifyDetail(key);
    }

    /**
     * Maps {@code device} again and shows it. This is the real state of the device: called when a send succeeded,
     * failed, was refused, was cancelled at the password dialog or was dropped because the screen was busy, so a card
     * never keeps a state that was only expected. A device whose key is no longer in the list is ignored.
     */
    public void updateDevice(DevicesInfo device) {
        if (device == null || AdSlot.isAd(device.getIdx()) || data == null)
            return;
        // map the device that is in the list now: a callback can hold an object from before a list refresh
        DevicesInfo current = findDevice(DeviceCardModels.keyOf(device));
        if (current == null)
            return;
        DeviceKey key = DeviceCardModels.keyOf(current);
        DeviceUiModel old = models.get(key);
        DeviceUiModel updated = mapper.fromDevice(current);
        models.put(key, updated);
        updateLiveValue(current);
        if (old != null && TileSpan.INSTANCE.of(old) != TileSpan.INSTANCE.of(updated))
            // another width changes the packing of the rows: a full item change, so the grid is laid out again
            notifyItemChangedOf(key);
        else
            rebind(key, PAYLOAD_STATE);
        notifyDetail(key);
    }

    /**
     * Shows a colour that was just sent on the card and in the open Details sheet, before the answer. Only the card
     * model changes, never the device, so {@link #revertDevice} (or the refresh) puts the real state back.
     */
    @Override
    public void previewColor(int idx, ColorValue value) {
        DeviceKey key = new DeviceKey(KeySource.DEVICE, idx);
        DeviceUiModel model = models.get(key);
        if (model == null)
            return;
        DeviceUiModel updated = DeviceCardModels.withColorValue(model, value, null);
        if (updated == model)
            return;
        models.put(key, updated);
        rebind(key, PAYLOAD_STATE);
        notifyDetail(key);
    }

    @Override
    public void revertDevice(int idx) {
        DevicesInfo device = colorLightDevice(idx);
        if (device != null)
            updateDevice(device);
    }

    /**
     * Fetches the one device from the server (not the list) and shows what it reports. The fetched object replaces the
     * old one in the list, so the next map of that device (a repeated updateDevice) shows the same state. A failed
     * fetch keeps the state shown (the command itself reverts when it failed).
     */
    @Override
    public void refreshDevice(final int idx) {
        if (destroyed)
            return;
        StaticHelper.getDomoticz(context).getDevice(new DevicesReceiver() {
            @Override
            public void onReceiveDevices(ArrayList<DevicesInfo> devices) {
            }

            @Override
            public void onReceiveDevice(DevicesInfo fresh) {
                if (destroyed)
                    return;
                if (fresh == null)
                    return;
                replaceDevice(fresh);
                updateDevice(fresh);
            }

            @Override
            public void onError(Exception error) {
                // the command was taken: the optimistic state stays, only a refused command reverts
            }
        }, idx, false);
    }

    /** Puts {@code fresh} in the place of the device with the same key, in the list and in the shown list. */
    private void replaceDevice(DevicesInfo fresh) {
        DeviceKey key = DeviceCardModels.keyOf(fresh);
        replaceIn(data, key, fresh);
        if (filteredData != data)
            replaceIn(filteredData, key, fresh);
    }

    private static void replaceIn(ArrayList<DevicesInfo> list, DeviceKey key, DevicesInfo fresh) {
        if (list == null)
            return;
        for (int i = 0; i < list.size(); i++) {
            DevicesInfo item = list.get(i);
            if (!AdSlot.isAd(item.getIdx()) && DeviceCardModels.keyOf(item).equals(key)) {
                list.set(i, fresh);
                return;
            }
        }
    }

    /** Hands the current value of a device with a sparkline to the loader, which appends it to the series; no fetch. */
    private void updateLiveValue(DevicesInfo device) {
        if (AdSlot.isAd(device.getIdx()))
            return;
        DeviceUiModel model = models.get(DeviceCardModels.keyOf(device));
        SparkKey spark = model != null ? model.getSpark() : null;
        if (spark != null)
            sparkLoader.setLive(spark, SparkLive.INSTANCE.valueOf(device, spark.getSensor()));
    }

    /**
     * Binds the card of {@code key} again at once when it is on screen. At once, not through notifyItemChanged: a
     * control that was just used re-applies its bound state after the tap, which must already be the new one.
     */
    private void rebind(DeviceKey key, Object payload) {
        if (filteredData == null)
            return;
        for (int i = 0; i < filteredData.size(); i++) {
            DevicesInfo item = filteredData.get(i);
            if (AdSlot.isAd(item.getIdx()) || !DeviceCardModels.keyOf(item).equals(key))
                continue;
            RecyclerView.ViewHolder holder = recyclerView != null ? recyclerView.findViewHolderForAdapterPosition(i + headerOffset) : null;
            if (holder instanceof CardHolder)
                bindCard((CardHolder) holder, i, false);
            else if (recyclerView != null && !recyclerView.isComputingLayout())
                notifyItemChanged(i, payload);
            return;
        }
    }

    private void notifyItemChangedOf(DeviceKey key) {
        if (filteredData == null)
            return;
        if (recyclerView != null && recyclerView.isComputingLayout()) {
            // the list may have changed by the time this runs: the position is looked up again then
            recyclerView.post(() -> {
                if (!destroyed)
                    notifyItemChangedNow(key);
            });
        } else
            notifyItemChangedNow(key);
    }

    private void notifyItemChangedNow(DeviceKey key) {
        if (filteredData == null)
            return;
        for (int i = 0; i < filteredData.size(); i++) {
            DevicesInfo item = filteredData.get(i);
            if (!AdSlot.isAd(item.getIdx()) && DeviceCardModels.keyOf(item).equals(key)) {
                notifyItemChanged(i);
                return;
            }
        }
    }

    @Override
    public boolean isAdShown() {
        return adSlot != null && adSlot.getAd() != null;
    }

    /**
     * Width in grid columns the card at {@code position} (a position of this adapter's list, without header rows) asks
     * for; 1 for the ad and for a position that has no model.
     */
    public int tileSpanAt(int position) {
        if (filteredData == null || position < 0 || position >= filteredData.size())
            return 1;
        DevicesInfo item = filteredData.get(position);
        if (AdSlot.isAd(item.getIdx()))
            return 1;
        DeviceUiModel model = models.get(DeviceCardModels.keyOf(item));
        return model != null ? TileSpan.INSTANCE.of(model) : 1;
    }

    public Filter getFilter() {
        return mFilter;
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        this.recyclerView = recyclerView;
        recyclerView.addOnScrollListener(sparkLoader.getScrollListener());
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        recyclerView.removeOnScrollListener(sparkLoader.getScrollListener());
        if (this.recyclerView == recyclerView)
            this.recyclerView = null;
        super.onDetachedFromRecyclerView(recyclerView);
    }

    @Override
    public int getItemViewType(int position) {
        if (filteredData != null && position < filteredData.size()
                && AdSlot.isAd(filteredData.get(position).getIdx()))
            return AdSlot.VIEW_TYPE_AD_TILE;
        return VIEW_TYPE_CARD_TILE;
    }

    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        if (AdSlot.isAdViewType(viewType))
            return new NativeAdViewHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_native_ad_tile, parent, false));
        return new CardHolder((DeviceCardView) LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_device_tile, parent, false));
    }

    /** The device of the item the holder shows right now, or null. */
    private DevicesInfo currentDevice(RecyclerView.ViewHolder holder) {
        int position = holder.getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION)
            return null;
        position -= headerOffset;
        if (filteredData == null || position < 0 || position >= filteredData.size())
            return null;
        DevicesInfo device = filteredData.get(position);
        return AdSlot.isAd(device.getIdx()) ? null : device;
    }

    /** The device (not a scene) with {@code idx} in the current list, or null: the colour sheet looks its device up again. */
    public DevicesInfo colorLightDevice(int idx) {
        return findDevice(new DeviceKey(KeySource.DEVICE, idx));
    }

    /** The device of {@code key} in the current list, or null. */
    protected DevicesInfo findDevice(DeviceKey key) {
        if (data == null)
            return null;
        for (DevicesInfo device : data) {
            if (!AdSlot.isAd(device.getIdx()) && DeviceCardModels.keyOf(device).equals(key))
                return device;
        }
        return null;
    }

    private void dispatch(DevicesInfo device, DeviceCommand command) {
        if (device == null || destroyed)
            return;
        dispatcher.dispatch(device, command);
    }

    private class CardHolder extends RecyclerView.ViewHolder implements DeviceCardCallbacks {
        final DeviceCardView card;
        /** Device and camera of the last snapshot request on this card; a payload rebind loads again only when they change. */
        DeviceKey snapshotKey;
        Integer snapshotCamera;
        boolean snapshotPending;
        /** The last load of this key and camera failed with nothing to show; a payload rebind keeps the area hidden. */
        boolean snapshotFailed;
        /** The sparkline this holder has asked the loader for while attached; null when none. */
        SparkKey sparkKey;

        CardHolder(DeviceCardView card) {
            super(card);
            this.card = card;
        }

        private void send(DeviceCardEvent event) {
            DevicesInfo device = currentDevice(this);
            DeviceUiModel model = device != null ? models.get(DeviceCardModels.keyOf(device)) : null;
            if (model == null)
                return;
            DeviceCommand command = DeviceCardActions.route(model, event, dragEnabled, Density.TILE);
            dispatch(device, command);
        }

        @Override
        public void onBody(DeviceUiModel m) {
            send(DeviceCardEvent.Body.INSTANCE);
        }

        @Override
        public void onLongPress(DeviceUiModel m) {
            send(DeviceCardEvent.LongPress.INSTANCE);
        }

        @Override
        public void onControl(DeviceUiModel m, DeviceControl c, int arg) {
            send(new DeviceCardEvent.Control(c, arg));
        }

        @Override
        public void onDetails(DeviceUiModel m) {
            DevicesInfo device = currentDevice(this);
            DeviceUiModel model = device != null ? models.get(DeviceCardModels.keyOf(device)) : null;
            if (model != null)
                dispatch(device, DeviceCardActions.route(model, new DeviceCardEvent.Menu(DeviceMenuItem.INFO), dragEnabled));
        }

        @Override
        public void onSnapshot(DeviceUiModel m) {
            send(DeviceCardEvent.Snapshot.INSTANCE);
        }

        @Override
        public void onFillDrag(boolean active) {
            fillDragActive = active;
        }

        @Override
        public void onLevel(DeviceUiModel m, int raw) {
            // A level that was still pending is flushed when the card is rebound or detached, at which point this
            // holder may already show another device (or none): the device comes from the model the card reports,
            // not from the holder's position. After onDestroy the fragment is gone, so nothing is sent.
            if (destroyed)
                return;
            DevicesInfo device = findDevice(m.getKey());
            DeviceUiModel model = models.get(m.getKey());
            if (device != null && model != null)
                dispatch(device, DeviceCardActions.route(model, new DeviceCardEvent.Level(raw), dragEnabled));
        }
    }

    private ArrayList<DevicesInfo> SortData(ArrayList<DevicesInfo> data) {
        ArrayList<DevicesInfo> customdata = new ArrayList<>();
        List<String> sorting = getCustomSorting();
        if (mSharedPrefs.enableCustomSorting() && sorting != null) {
            DevicesInfo adView = null;
            for (DevicesInfo d : data) {
                if (AdSlot.isAd(d.getIdx()))
                    adView = d;
            }
            HashSet<DeviceKey> available = new HashSet<>();
            for (DevicesInfo d : data) {
                if (!AdSlot.isAd(d.getIdx()))
                    available.add(DeviceCardModels.keyOf(d));
            }
            for (String s : sorting) {
                DeviceKey key = DeviceCardModels.resolveSortKey(s, available);
                if (key == null)
                    continue;
                for (DevicesInfo d : data) {
                    if (!AdSlot.isAd(d.getIdx()) && key.equals(DeviceCardModels.keyOf(d)) && !customdata.contains(d))
                        customdata.add(d);
                }
            }
            for (DevicesInfo d : data) {
                if (!customdata.contains(d) && !AdSlot.isAd(d.getIdx()))
                    customdata.add(d);
            }
            customdata = AdSlot.reinsertAfterSort(customdata, adView);
        } else
            customdata = data;
        return customdata;
    }

    private void SaveSorting() {
        mSharedPrefs.saveSortingList(sortName, getCustomSorting());
    }

    public void onDestroy() {
        destroyed = true;
        // the insert dragEnded() may return is discarded on purpose: the adapter is going away
        adHold.dragEnded();
        SaveSorting();
        if (picasso != null)
            picasso.cancelTag(this);
        sparkLoader.cancelAll();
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
    private void insertArrivedAd(DevicesInfo ad) {
        if (destroyed || ad == null || filteredData == null)
            return;
        final ArrayList<DevicesInfo> current = data; // volatile: read once
        boolean same = current == filteredData;
        int at = AdHoldBack.insertIndex(filteredData.size());
        ArrayList<DevicesInfo> shown = new ArrayList<>(filteredData);
        shown.add(at, ad);
        if (current != null && !same) {
            ArrayList<DevicesInfo> all = new ArrayList<>(current);
            all.add(AdHoldBack.insertIndex(all.size()), ad);
            data = all;
        }
        filteredData = shown;
        if (same)
            data = shown;
        notifyItemInserted(at);
    }

    @Override
    public boolean isFillDragActive() {
        return fillDragActive;
    }

    @Override
    public void onDragActive(boolean active) {
        if (active)
            adHold.dragStarted();
        else
            insertArrivedAd(adHold.dragEnded());
    }

    @Override
    public void onBindViewHolder(RecyclerView.ViewHolder viewHolder, int position, List<Object> payloads) {
        if (viewHolder instanceof NativeAdViewHolder && payloads.contains(AdSlot.PAYLOAD_AD_CHANGED)) {
            bindAd((NativeAdViewHolder) viewHolder);
            return;
        }
        if (viewHolder instanceof CardHolder && (payloads.contains(PAYLOAD_FAVORITE) || payloads.contains(PAYLOAD_STATE))) {
            // rebind the same holder in place, without the change animation of a full item change; the snapshot stays
            bindCard((CardHolder) viewHolder, position, false);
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
        bindCard((CardHolder) viewHolder, position, true);
    }

    /**
     * @param reloadSnapshot true for a full bind (which includes a list refresh): the snapshot is fetched again. When
     *                       false (a state or favourite rebind) it is fetched only when the device or camera changed
     *                       or the card has no picture and no request running.
     */
    private void bindCard(CardHolder holder, int position, boolean reloadSnapshot) {
        if (filteredData == null || position >= filteredData.size())
            return;
        DeviceKey key = DeviceCardModels.keyOf(filteredData.get(position));
        DeviceUiModel model = models.get(key);
        if (model == null) {
            // a row without a model has nothing to show: log it and blank the card instead of keeping stale content
            Log.e(TAG, "No UI model for device " + key);
            cancelSnapshot(holder);
            cancelSpark(holder);
            holder.card.clear();
            return;
        }
        holder.card.setShowRangeBars(mSharedPrefs.showRangeBars());
        holder.card.bind(model, holder, dragEnabled);
        bindSpark(holder, model);
        Integer cameraIdx = model.getCameraIdx();
        if (cameraIdx == null) {
            cancelSnapshot(holder);
            return;
        }
        ImageView view = holder.card.getSnapshot();
        boolean changed = !key.equals(holder.snapshotKey) || !cameraIdx.equals(holder.snapshotCamera);
        if (changed || reloadSnapshot)
            holder.snapshotFailed = false;
        if (holder.snapshotFailed) {
            // a payload rebind after a failed load: no new request, and bind() has just made the view visible again
            view.setVisibility(View.GONE);
            return;
        }
        if (reloadSnapshot || changed || (view.getDrawable() == null && !holder.snapshotPending)) {
            holder.snapshotKey = key;
            holder.snapshotCamera = cameraIdx;
            loadSnapshot(holder, cameraIdx);
        }
    }

    /** Draws what is known of the sparkline; asks for a fresh one only while attached (see onViewAttachedToWindow). */
    private void bindSpark(CardHolder holder, DeviceUiModel model) {
        SparkKey spark = model.getSpark();
        if (spark == null) {
            cancelSpark(holder);
            return;
        }
        sparkLoader.show(holder.card.getSpark(), spark);
        if (!spark.equals(holder.sparkKey) && holder.itemView.isAttachedToWindow())
            requestSpark(holder, spark);
    }

    private void requestSpark(CardHolder holder, SparkKey spark) {
        holder.sparkKey = spark;
        sparkLoader.request(holder, holder.card.getSpark(), spark);
    }

    private void cancelSpark(CardHolder holder) {
        holder.sparkKey = null;
        sparkLoader.cancel(holder);
    }

    private void cancelSnapshot(CardHolder holder) {
        holder.snapshotKey = null;
        holder.snapshotCamera = null;
        holder.snapshotPending = false;
        holder.snapshotFailed = false;
        if (picasso != null)
            picasso.cancelRequest(holder.card.getSnapshot());
    }

    /** Loads the snapshot of camera {@code cameraIdx} into {@code view}: the cached picture first, then a fresh one. */
    private void loadSnapshot(final CardHolder holder, int cameraIdx) {
        if (destroyed)
            return;
        final ImageView view = holder.card.getSnapshot();
        if (picasso == null) {
            domoticz = StaticHelper.getDomoticz(context);
            picasso = new PicassoUtil().getPicasso(context,
                    domoticz.getSessionUtil().getSessionCookie(),
                    domoticz.getUserCredentials(Domoticz.Authentication.USERNAME),
                    domoticz.getUserCredentials(Domoticz.Authentication.PASSWORD));
        }
        final String imageUrl = domoticz.getSnapshotUrl(cameraIdx);
        Drawable cache = CameraUtil.getDrawable(imageUrl);
        holder.snapshotPending = true;
        final DeviceKey requestKey = holder.snapshotKey;
        final Integer requestCamera = cameraIdx;
        Callback callback = new Callback() {
            /** The holder was recycled or rebound to another device or camera since this request started. */
            private boolean stale() {
                return requestKey == null || !requestKey.equals(holder.snapshotKey)
                        || !requestCamera.equals(holder.snapshotCamera);
            }

            @Override
            public void onSuccess() {
                if (stale())
                    return;
                holder.snapshotPending = false;
                holder.snapshotFailed = false;
                CameraUtil.setDrawable(imageUrl, view.getDrawable());
            }

            @Override
            public void onError(Exception e) {
                if (stale())
                    return;
                holder.snapshotPending = false;
                // keep the cached picture, if any; with none the empty area is hidden
                if (view.getDrawable() == null) {
                    holder.snapshotFailed = true;
                    view.setVisibility(View.GONE);
                }
            }
        };
        RequestCreator request = picasso.load(imageUrl).tag(this).noFade()
                .networkPolicy(NetworkPolicy.NO_CACHE, NetworkPolicy.NO_STORE);
        if (cache == null)
            request.noPlaceholder().into(view, callback);
        else
            request.memoryPolicy(MemoryPolicy.NO_CACHE).placeholder(cache).into(view, callback);
    }

    @Override
    public void onViewAttachedToWindow(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewAttachedToWindow(holder);
        if (!(holder instanceof CardHolder) || destroyed)
            return;
        CardHolder card = (CardHolder) holder;
        DevicesInfo device = currentDevice(card);
        DeviceUiModel model = device != null ? models.get(DeviceCardModels.keyOf(device)) : null;
        if (model != null && model.getSpark() != null)
            requestSpark(card, model.getSpark());
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull RecyclerView.ViewHolder holder) {
        if (holder instanceof CardHolder) {
            // adapter-wide flag: any holder detach or recycle clears it on purpose, a safety net against a stuck flag
            fillDragActive = false;
            cancelSpark((CardHolder) holder);
        }
        super.onViewDetachedFromWindow(holder);
    }

    @Override
    public void onViewRecycled(RecyclerView.ViewHolder holder) {
        if (holder instanceof CardHolder) {
            // adapter-wide flag: any holder detach or recycle clears it on purpose, a safety net against a stuck flag
            fillDragActive = false;
            cancelSnapshot((CardHolder) holder);
            cancelSpark((CardHolder) holder);
        }
        super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
        return filteredData != null ? filteredData.size() : 0;
    }

    @Override
    public long getItemId(int position) {
        if (filteredData != null && position < filteredData.size()) {
            return DeviceCardModels.stableId(DeviceCardModels.keyOf(filteredData.get(position)));
        }
        return RecyclerView.NO_ID;
    }

    @Override
    public boolean onItemMove(int fromPosition, int toPosition) {
        int from = fromPosition - headerOffset;
        int to = toPosition - headerOffset;
        if (filteredData == null || from < 0 || to < 0 || from >= filteredData.size() || to >= filteredData.size())
            return false;
        swap(from, to);
        return true;
    }

    @Override
    public void onItemDismiss(int position, int direction) {
        int index = position - headerOffset;
        if (filteredData != null && index >= 0 && index < filteredData.size())
            remove(index);
    }

    private void remove(int position) {
        filteredData.remove(position);
        notifyItemRemoved(position);
    }

    private void swap(int firstPosition, int secondPosition) {
        // the ad stays at its index when a tile is dragged across it
        for (int[] m : AdHoldBack.moveKeepingAd(filteredData, firstPosition, secondPosition, d -> AdSlot.isAd(d.getIdx())))
            notifyItemMoved(m[0], m[1]);

        setCustomSorting(DeviceCardModels.sortTokens(filteredData));
    }

    /**
     * Item filter
     */
    private class ItemFilter extends Filter {
        @Override
        protected FilterResults performFiltering(CharSequence constraint) {

            String filterString = constraint.toString().toLowerCase();

            FilterResults results = new FilterResults();

            final ArrayList<DevicesInfo> list = data;

            int count = list.size();
            final ArrayList<DevicesInfo> devicesInfos = new ArrayList<>(count);

            DevicesInfo filterableObject;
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
            ArrayList<DevicesInfo> result = (ArrayList<DevicesInfo>) results.values;
            // an ad inserted while the filter ran is not in its result
            final ArrayList<DevicesInfo> current = data; // volatile: read once
            AdHoldBack.restoreAd(result, current, d -> AdSlot.isAd(d.getIdx()));
            filteredData = result;
            notifyDataSetChanged();
        }
    }
}
