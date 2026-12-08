
package nl.hnogames.domoticz.adapters;

import android.content.Context;
import android.content.res.Resources;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Filter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.material.chip.Chip;
import com.like.LikeButton;
import com.like.OnLikeListener;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import az.plainpie.PieView;
import az.plainpie.animation.PieAngleAnimation;
import nl.hnogames.domoticz.utils.DeviceIconBinder;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.ads.AdSlot;
import nl.hnogames.domoticz.ads.NativeAdSlot;
import nl.hnogames.domoticz.ads.NativeAdViewHolder;
import nl.hnogames.domoticz.helpers.ItemMoveAdapter;
import nl.hnogames.domoticz.interfaces.WeatherClickListener;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Containers.Language;
import nl.hnogames.domoticzapi.Containers.WeatherInfo;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticzapi.DomoticzIcons;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

@SuppressWarnings("unused")
public class WeatherAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> implements ItemMoveAdapter {

    @SuppressWarnings("unused")
    private static final String TAG = WeatherAdapter.class.getSimpleName();
    public static List<String> mCustomSorting;
    private final WeatherClickListener listener;
    private final Context context;
    private final Domoticz domoticz;
    private final ItemFilter mFilter = new ItemFilter();
    private final ConfigInfo mConfigInfo;
    private final SharedPrefUtil mSharedPrefs;
    public ArrayList<WeatherInfo> filteredData = null;
    private ArrayList<WeatherInfo> data = null;
    private NativeAdSlot<NativeAd> adSlot;
    private boolean destroyed = false;

    public WeatherAdapter(Context context,
                          Domoticz mDomoticz,
                          ServerUtil serverUtil,
                          ArrayList<WeatherInfo> data,
                          WeatherClickListener listener) {
        super();
        setHasStableIds(true);
        this.context = context;
        domoticz = mDomoticz;
        mSharedPrefs = new SharedPrefUtil(context);
        mConfigInfo = serverUtil.getActiveServer().getConfigInfo(context);
        this.listener = listener;
        if (mCustomSorting == null)
            mCustomSorting = mSharedPrefs.getSortingList("weather");
        setData(data);
    }

    public void setData(ArrayList<WeatherInfo> data) {
        if (this.filteredData != null)
            SaveSorting();
        ArrayList<WeatherInfo> sortedData = SortData(data);
        this.data = sortedData;
        this.filteredData = sortedData;
    }

    private ArrayList<WeatherInfo> SortData(ArrayList<WeatherInfo> dat) {
        ArrayList<WeatherInfo> data = dat;
        ArrayList<WeatherInfo> customdata = new ArrayList<>();
        if (mSharedPrefs.enableCustomSorting() && mCustomSorting != null) {
            WeatherInfo adView = null;
            for (WeatherInfo d : data) {
                if (AdSlot.isAd(d.getIdx()))
                    adView = d;
            }
            for (String s : mCustomSorting) {
                for (WeatherInfo d : data) {
                    if (s.equals(String.valueOf(d.getIdx())) && !AdSlot.isAd(d.getIdx()))
                        customdata.add(d);
                }
            }
            for (WeatherInfo d : data) {
                if (!customdata.contains(d) && !AdSlot.isAd(d.getIdx()))
                    customdata.add(d);
            }
            customdata = AdSlot.reinsertAfterSort(customdata, adView);
        } else
            customdata = data;
        return customdata;
    }

    private void SaveSorting() {
        mSharedPrefs.saveSortingList("weather", mCustomSorting);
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
        view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.weather_row_default, parent, false);
        return new DataObjectHolder(view);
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

    @Override
    public void onBindViewHolder(RecyclerView.ViewHolder viewHolder, int position, List<Object> payloads) {
        if (viewHolder instanceof NativeAdViewHolder && payloads.contains(AdSlot.PAYLOAD_AD_CHANGED)) {
            bindAd((NativeAdViewHolder) viewHolder);
            return;
        }
        super.onBindViewHolder(viewHolder, position, payloads);
    }

    @Override
    public void onBindViewHolder(RecyclerView.ViewHolder viewHolder, final int position) {
        if (viewHolder instanceof NativeAdViewHolder) {
            bindAd((NativeAdViewHolder) viewHolder);
            return;
        }
        final DataObjectHolder holder = (DataObjectHolder) viewHolder;
        if (filteredData != null && position < filteredData.size()) {
            final WeatherInfo mWeatherInfo = filteredData.get(position);

            if (!AdSlot.isAd(mWeatherInfo.getIdx())) {
                JSONObject language = null;
                Language languageObj = new SharedPrefUtil(context).getSavedLanguage();
                if (languageObj != null) language = languageObj.getJsonObject();

                String tempSign = "";
                String windSign = "";
                if (mConfigInfo != null) {
                    tempSign = mConfigInfo.getTempSign();
                    windSign = mConfigInfo.getWindSign();
                }

                holder.infoIcon.setTag(mWeatherInfo.getIdx());
                holder.infoIcon.setOnClickListener(v -> listener.onItemLongClicked((int) v.getTag()));

                TypedValue pieBackgroundValue = new TypedValue();
                TypedValue temperatureValue = new TypedValue();
                Resources.Theme theme = context.getTheme();
                theme.resolveAttribute(R.attr.listviewRowBackground, pieBackgroundValue, true);
                theme.resolveAttribute(R.attr.temperatureTextColor, temperatureValue, true);
                holder.pieView.setInnerBackgroundColor(pieBackgroundValue.data);
                holder.pieView.setTextColor(temperatureValue.data);

                holder.isProtected = mWeatherInfo.isProtected();
                holder.name.setText(mWeatherInfo.getName());
                holder.data.setText("");
                holder.hardware.setText("");
                if (language != null) {
                    String hardware = language.optString(mWeatherInfo.getHardwareName(), mWeatherInfo.getHardwareName());
                    holder.hardware.setText(hardware);
                } else holder.hardware.setText(mWeatherInfo.getHardwareName());

                holder.data.setEllipsize(TextUtils.TruncateAt.END);
                holder.data.setMaxLines(3);
                if (mWeatherInfo.getType().equals("Wind")) {
                    holder.data.append(context.getString(R.string.direction) + " " + mWeatherInfo.getDirection() + " " + mWeatherInfo.getDirectionStr());
                } else {
                    holder.data.append(mWeatherInfo.getData());
                }
                String text;

                if (!UsefulBits.isEmpty(mWeatherInfo.getRain())) {
                    text = context.getString(R.string.rain) + ": " + mWeatherInfo.getRain();
                    holder.data.setText(text);
                }
                if (!UsefulBits.isEmpty(mWeatherInfo.getRainRate()))
                    holder.data.append(", " + context.getString(R.string.rainrate) + ": " + mWeatherInfo.getRainRate());
                if (!UsefulBits.isEmpty(mWeatherInfo.getForecastStr()))
                    holder.data.append(", " + mWeatherInfo.getForecastStr());
                if (!UsefulBits.isEmpty(mWeatherInfo.getSpeed()))
                    holder.data.append(", " + context.getString(R.string.speed) + ": " + mWeatherInfo.getSpeed() + " " + windSign);
                if (mWeatherInfo.getDewPoint() > 0)
                    holder.data.append(", " + context.getString(R.string.dewPoint) + ": " + mWeatherInfo.getDewPoint() + " " + tempSign);
                if (mWeatherInfo.getTemp() > 0) {
                    holder.data.append(", " + context.getString(R.string.temp) + ": " + mWeatherInfo.getTemp() + " " + tempSign);

                    holder.pieView.setVisibility(View.VISIBLE);
                    holder.pieView.setPercentageTextSize(16);
                    holder.pieView.setPercentageBackgroundColor(ContextCompat.getColor(context, R.color.material_orange_600));

                    double temp = mWeatherInfo.getTemp();
                    if (!tempSign.equals("C"))
                        temp = temp / 2;
                    holder.pieView.setPercentage(Float.valueOf(temp + ""));
                    holder.pieView.setInnerText(mWeatherInfo.getTemp() + " " + tempSign);

                    PieAngleAnimation animation = new PieAngleAnimation(holder.pieView);
                    animation.setDuration(2000);
                    holder.pieView.startAnimation(animation);
                } else {
                    holder.pieView.setVisibility(View.GONE);
                }
                if (mWeatherInfo.getBarometer() > 0)
                    holder.data.append(", " + context.getString(R.string.pressure) + ": " + mWeatherInfo.getBarometer());
                if (!UsefulBits.isEmpty(mWeatherInfo.getChill()))
                    holder.data.append(", " + context.getString(R.string.chill) + ": " + mWeatherInfo.getChill() + " " + tempSign);
                if (!UsefulBits.isEmpty(mWeatherInfo.getHumidityStatus()))
                    holder.data.append(", " + context.getString(R.string.humidity) + ": " + mWeatherInfo.getHumidityStatus());

                holder.graphButton.setId(mWeatherInfo.getIdx());
                holder.graphButton.setOnClickListener(v -> {
                    for (WeatherInfo t : filteredData) {
                        if (t.getIdx() == v.getId())
                            listener.onLogClick(t, DomoticzValues.Graph.Range.DAY);
                    }
                });

                if (holder.likeButton != null) {
                    holder.likeButton.setId(mWeatherInfo.getIdx());
                    holder.likeButton.setLiked(mWeatherInfo.getFavoriteBoolean());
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

                holder.itemView.setOnClickListener(v -> listener.onItemClicked(v, position));

                DeviceIconBinder.bind(holder.iconRow, DomoticzIcons.getDeviceIcon(mWeatherInfo.getTypeImg(), mWeatherInfo.getType(), null, null, false, false, null), true);
            }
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

    private void handleLikeButtonClick(int idx, boolean checked) {
        listener.onLikeButtonClick(idx, checked);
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

    public static class DataObjectHolder extends RecyclerView.ViewHolder {
        TextView name;
        TextView data;
        TextView hardware;
        ImageView iconRow;
        Boolean isProtected;
        Chip graphButton;
        LikeButton likeButton;
        LinearLayout extraPanel;
        PieView pieView;
        ImageView infoIcon;

        public DataObjectHolder(View itemView) {
            super(itemView);
            pieView = itemView.findViewById(R.id.pieView);
            infoIcon = itemView.findViewById(R.id.widget_info_icon);
            pieView.setVisibility(View.GONE);
            graphButton = itemView.findViewById(R.id.graph_button);
            likeButton = itemView.findViewById(R.id.fav_button);
            name = itemView.findViewById(R.id.weather_name);
            iconRow = itemView.findViewById(R.id.rowIcon);
            data = itemView.findViewById(R.id.weather_data);
            hardware = itemView.findViewById(R.id.weather_hardware);
            extraPanel = itemView.findViewById(R.id.extra_panel);
            if (extraPanel != null)
                extraPanel.setVisibility(View.GONE);
        }
    }

    private class ItemFilter extends Filter {
        @Override
        protected FilterResults performFiltering(CharSequence constraint) {

            String filterString = constraint.toString().toLowerCase();

            FilterResults results = new FilterResults();

            final ArrayList<WeatherInfo> list = data;

            int count = list.size();
            final ArrayList<WeatherInfo> devicesInfos = new ArrayList<>(count);

            WeatherInfo filterableObject;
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
            filteredData = (ArrayList<WeatherInfo>) results.values;
            notifyDataSetChanged();
        }
    }
}