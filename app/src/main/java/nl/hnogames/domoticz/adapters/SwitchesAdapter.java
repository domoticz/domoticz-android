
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
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.ads.NativeAdSlot;
import nl.hnogames.domoticz.ads.NativeAdViewHolder;
import nl.hnogames.domoticz.helpers.ItemMoveAdapter;
import nl.hnogames.domoticz.interfaces.switchesClickListener;
import nl.hnogames.domoticz.ui.device.AndroidLabelSource;
import nl.hnogames.domoticz.ui.device.DeviceControl;
import nl.hnogames.domoticz.ui.device.DeviceUiMapper;
import nl.hnogames.domoticz.ui.device.DeviceUiModel;
import nl.hnogames.domoticz.ui.device.EvohomeModes;
import nl.hnogames.domoticz.ui.device.MapperConfig;
import nl.hnogames.domoticz.ui.device.card.DeviceCardActions;
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks;
import nl.hnogames.domoticz.ui.device.card.DeviceCardEvent;
import nl.hnogames.domoticz.ui.device.card.DeviceCardView;
import nl.hnogames.domoticz.ui.device.card.DeviceCommand;
import nl.hnogames.domoticz.ui.device.card.DeviceMenuPopup;
import nl.hnogames.domoticz.ui.device.card.SwitchModels;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

/**
 * The switches screen as device cards. The card models are built in {@link #setData}; a card only reports what the
 * user did, {@link DeviceCardActions} turns that into a {@link DeviceCommand} and this adapter hands it to the
 * {@link switchesClickListener}. The listener ends every send by calling {@link #updateDevice}.
 */
public class SwitchesAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> implements ItemMoveAdapter {
    private static final String TAG = SwitchesAdapter.class.getSimpleName();
    /** View type of a device card; must differ from {@link AdSlot#VIEW_TYPE_AD}. */
    static final int VIEW_TYPE_CARD_ROW = 1;
    /** Payload of a favourite change: the card is rebound in place, without the default change animation. */
    private static final String PAYLOAD_FAVORITE = "favorite";
    /** Payload of a state change of one device: rebound in place. */
    private static final String PAYLOAD_STATE = "state";
    public static List<String> mCustomSorting;

    private final Context context;
    private final switchesClickListener listener;
    private final SharedPrefUtil mSharedPrefs;
    private final ItemFilter mFilter = new ItemFilter();
    private final DeviceUiMapper mapper;
    public ArrayList<DevicesInfo> filteredData = null;
    private ArrayList<DevicesInfo> data = null;
    /** Card models by idx, built in {@link #setData}; the adapter only looks them up when binding. */
    private HashMap<Integer, DeviceUiModel> models = new HashMap<>();
    private boolean dragEnabled = false;
    private RecyclerView recyclerView;
    private NativeAdSlot<NativeAd> adSlot;
    private boolean destroyed = false;

    public SwitchesAdapter(Context context,
                           ServerUtil serverUtil,
                           ArrayList<DevicesInfo> data,
                           switchesClickListener listener) {
        super();
        setHasStableIds(true);

        mSharedPrefs = new SharedPrefUtil(context);
        this.context = context;
        ConfigInfo configInfo = serverUtil.getActiveServer().getConfigInfo(context);
        this.mapper = new DeviceUiMapper(new MapperConfig(
                configInfo != null ? configInfo.getTempSign() : "",
                configInfo != null ? configInfo.getWindSign() : "",
                mSharedPrefs.addCameraToDashboard()), AndroidLabelSource.INSTANCE);
        this.listener = listener;

        if (mCustomSorting == null)
            mCustomSorting = mSharedPrefs.getSortingList("switches");
        setData(data);
    }

    public void setData(ArrayList<DevicesInfo> data) {
        if (this.filteredData != null)
            SaveSorting();
        ArrayList<DevicesInfo> sortedData = SortData(data);
        this.data = sortedData;
        this.filteredData = sortedData;
        this.models = SwitchModels.build(sortedData, mapper);
    }

    /**
     * Whether the touch helper is attached. While dragging is on the cards have no long-click listener, so
     * the drag keeps working.
     */
    public void setDragEnabled(boolean enabled) {
        if (dragEnabled == enabled)
            return;
        dragEnabled = enabled;
        notifyDataSetChanged();
    }

    /**
     * Shows the favourite state of a device at once (optimistic); call again with the old value to revert.
     */
    public void setFavorite(int idx, boolean favorite) {
        DeviceUiModel model = models.get(idx);
        if (model == null)
            return;
        DeviceUiModel updated = model.withFavorite(favorite);
        if (updated == model)
            return;
        models.put(idx, updated);
        rebind(idx, PAYLOAD_FAVORITE);
    }

    /**
     * Shows what the card is going to look like when {@code command} succeeds (a switch, a level or a selector), before
     * it is sent. The listener ends every send with {@link #updateDevice}, which puts the real state back.
     */
    public void applyOptimistic(int idx, DeviceCommand command) {
        DeviceUiModel model = models.get(idx);
        if (model == null)
            return;
        DeviceUiModel updated = SwitchModels.optimistic(model, command);
        if (updated == model)
            return;
        models.put(idx, updated);
        rebind(idx, PAYLOAD_STATE);
    }

    /**
     * Maps {@code device} again and shows it. This is the real state of the device: called when a send succeeded,
     * failed, was refused, was cancelled at the password dialog or was dropped because the screen was busy, so a card
     * never keeps a state that was only expected. A device whose idx is no longer in the list is ignored.
     */
    public void updateDevice(DevicesInfo device) {
        if (device == null || AdSlot.isAd(device.getIdx()) || data == null)
            return;
        // map the device that is in the list now: a callback can hold an object from before a list refresh
        DevicesInfo current = null;
        for (DevicesInfo candidate : data) {
            if (candidate.getIdx() == device.getIdx()) {
                current = candidate;
                break;
            }
        }
        if (current == null)
            return;
        models.put(current.getIdx(), mapper.fromDevice(current));
        rebind(current.getIdx(), PAYLOAD_STATE);
    }

    /**
     * Binds the card of {@code idx} again at once when it is on screen. At once, not through notifyItemChanged: a
     * control that was just used re-applies its bound state after the tap, which must already be the new one.
     */
    private void rebind(int idx, Object payload) {
        if (filteredData == null)
            return;
        for (int i = 0; i < filteredData.size(); i++) {
            if (filteredData.get(i).getIdx() != idx)
                continue;
            RecyclerView.ViewHolder holder = recyclerView != null ? recyclerView.findViewHolderForAdapterPosition(i) : null;
            if (holder instanceof CardHolder)
                bindCard((CardHolder) holder, i);
            else if (recyclerView != null && !recyclerView.isComputingLayout())
                notifyItemChanged(i, payload);
            return;
        }
    }

    public Filter getFilter() {
        return mFilter;
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        this.recyclerView = recyclerView;
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        if (this.recyclerView == recyclerView)
            this.recyclerView = null;
        super.onDetachedFromRecyclerView(recyclerView);
    }

    @Override
    public int getItemViewType(int position) {
        if (filteredData != null && position < filteredData.size()
                && AdSlot.isAd(filteredData.get(position).getIdx()))
            return AdSlot.VIEW_TYPE_AD;
        return VIEW_TYPE_CARD_ROW;
    }

    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        if (viewType == AdSlot.VIEW_TYPE_AD)
            return new NativeAdViewHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_native_ad, parent, false));
        return new CardHolder((DeviceCardView) LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_device_row, parent, false));
    }

    /** The device of the item the holder shows right now, or null. */
    private DevicesInfo currentDevice(RecyclerView.ViewHolder holder) {
        int position = holder.getBindingAdapterPosition();
        if (filteredData == null || position == RecyclerView.NO_POSITION || position >= filteredData.size())
            return null;
        DevicesInfo device = filteredData.get(position);
        return AdSlot.isAd(device.getIdx()) ? null : device;
    }

    private DevicesInfo findDevice(int idx) {
        if (data == null)
            return null;
        for (DevicesInfo device : data) {
            if (device.getIdx() == idx)
                return device;
        }
        return null;
    }

    /** Hands a command to the listener; the listener methods keep the signatures the fragment always had. */
    private void dispatch(DevicesInfo device, DeviceCommand command) {
        if (device == null || destroyed)
            return;
        switch (command.getKind()) {
            case SWITCH:
                applyOptimistic(device.getIdx(), command);
                listener.onSwitchClick(device, command.getFlag());
                break;
            case BUTTON:
                listener.onButtonClick(device, command.getFlag());
                break;
            case BLIND:
                listener.onBlindClick(device, command.getArg());
                break;
            case DIMMER:
                applyOptimistic(device.getIdx(), command);
                listener.onDimmerChange(device, command.getArg(), false);
                break;
            case SELECTOR:
                applyOptimistic(device.getIdx(), command);
                listener.onSelectorChange(device, command.getArg());
                break;
            case COLOR:
                listener.onColorButtonClick(device);
                break;
            case SECURITY:
                listener.onSecurityPanelButtonClick(device);
                break;
            case EVOHOME_STATE:
                listener.onStateButtonClick(device, R.array.evohome_state_names, EvohomeModes.ACTIONS);
                break;
            case INFO:
                listener.onItemLongClicked(device);
                break;
            case LOG:
                listener.onLogButtonClick(device);
                break;
            case TIMERS:
                listener.onTimerButtonClick(device);
                break;
            case NOTIFICATIONS:
                listener.onNotificationButtonClick(device);
                break;
            case CAMERA:
                listener.onCameraFullScreenClick(device, "Snapshot");
                break;
            case LIKE:
                listener.onLikeButtonClick(device, command.getFlag());
                break;
            default:
                break;
        }
    }

    private void showMenu(final DevicesInfo device, final DeviceUiModel model, View anchor) {
        DeviceMenuPopup.INSTANCE.show(anchor, DeviceCardActions.rows(model), item ->
                dispatch(device, DeviceCardActions.route(model, new DeviceCardEvent.Menu(item), dragEnabled)));
    }

    private class CardHolder extends RecyclerView.ViewHolder implements DeviceCardCallbacks {
        final DeviceCardView card;

        CardHolder(DeviceCardView card) {
            super(card);
            this.card = card;
        }

        private void send(DeviceCardEvent event) {
            DevicesInfo device = currentDevice(this);
            DeviceUiModel model = device != null ? models.get(device.getIdx()) : null;
            if (model != null)
                dispatch(device, DeviceCardActions.route(model, event, dragEnabled));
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
        public void onOverflow(DeviceUiModel m, View anchor) {
            DevicesInfo device = currentDevice(this);
            DeviceUiModel model = device != null ? models.get(device.getIdx()) : null;
            if (model != null)
                showMenu(device, model, anchor);
        }

        @Override
        public void onControl(DeviceUiModel m, DeviceControl c, int arg) {
            send(new DeviceCardEvent.Control(c, arg));
        }

        @Override
        public void onLevel(DeviceUiModel m, int raw) {
            // A level that was still pending is flushed when the card is rebound or detached, at which point this
            // holder may already show another device (or none): the device comes from the model the card reports,
            // not from the holder's position. After onDestroy the fragment is gone, so nothing is sent.
            if (destroyed)
                return;
            DevicesInfo device = findDevice(m.getKey().getIdx());
            DeviceUiModel model = models.get(m.getKey().getIdx());
            if (device != null && model != null)
                dispatch(device, DeviceCardActions.route(model, new DeviceCardEvent.Level(raw), dragEnabled));
        }
    }

    private ArrayList<DevicesInfo> SortData(ArrayList<DevicesInfo> data) {
        ArrayList<DevicesInfo> customdata = new ArrayList<>();
        if (mSharedPrefs.enableCustomSorting() && mCustomSorting != null) {
            DevicesInfo adView = null;
            for (DevicesInfo d : data) {
                if (AdSlot.isAd(d.getIdx()))
                    adView = d;
            }
            for (String s : mCustomSorting) {
                for (DevicesInfo d : data) {
                    if (s.equals(String.valueOf(d.getIdx())) && !AdSlot.isAd(d.getIdx()))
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
        mSharedPrefs.saveSortingList("switches", mCustomSorting);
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
        if (viewHolder instanceof CardHolder && (payloads.contains(PAYLOAD_FAVORITE) || payloads.contains(PAYLOAD_STATE))) {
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
            Log.e(TAG, "No UI model for device " + idx);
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

    /**
     * Still referenced by the DashboardAdapter (setButtons); goes away with the dashboard migration.
     */
    interface Buttons {
        int NOTHING = 0;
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
            filteredData = (ArrayList<DevicesInfo>) results.values;
            notifyDataSetChanged();
        }
    }
}
