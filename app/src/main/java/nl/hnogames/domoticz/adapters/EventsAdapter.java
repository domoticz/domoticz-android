
package nl.hnogames.domoticz.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Filter;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.ArrayList;
import java.util.Collections;

import nl.hnogames.domoticz.utils.DeviceIconBinder;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.interfaces.EventsClickListener;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticzapi.Containers.EventInfo;
import nl.hnogames.domoticzapi.Domoticz;

@SuppressWarnings("unused")
public class EventsAdapter extends RecyclerView.Adapter<EventsAdapter.DataObjectHolder> {
    private static final String TAG = EventsAdapter.class.getSimpleName();
    private final EventsClickListener listener;
    private boolean canEdit;
    private final Domoticz domoticz;
    private final SharedPrefUtil mSharedPrefs;
    private final ItemFilter mFilter = new ItemFilter();
    public Context context;
    private ArrayList<EventInfo> filteredData = null;
    private ArrayList<EventInfo> data = null;

    public EventsAdapter(Context context,
                         Domoticz mDomoticz,
                         ArrayList<EventInfo> data,
                         EventsClickListener listener) {
        super();
        setHasStableIds(true);

        this.context = context;
        this.domoticz = mDomoticz;
        this.listener = listener;
        mSharedPrefs = new SharedPrefUtil(context);
        setData(data);
    }

    public void setData(ArrayList<EventInfo> data) {
        Collections.reverse(data);

        this.data = data;
        this.filteredData = data;
    }

    /** Switches only work once the user is known to have the rights for them. */
    public void setCanEdit(boolean canEdit) {
        if (this.canEdit != canEdit) {
            this.canEdit = canEdit;
            notifyDataSetChanged();
        }
    }

    public Filter getFilter() {
        return mFilter;
    }

    @Override
    public DataObjectHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.event_row_default, parent, false);

        return new DataObjectHolder(view);
    }

    @Override
    public void onBindViewHolder(final DataObjectHolder holder, int position) {

        if (filteredData != null && filteredData.size() > 0) {
            final EventInfo mEventInfo = filteredData.get(position);

            if (holder.buttonON != null) {
                holder.buttonON.setId(mEventInfo.getId());
                holder.buttonON.setEnabled(canEdit);
                holder.buttonON.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        for (EventInfo e : data) {
                            if (e.getId() == v.getId()) {
                                // Stay on the server's state until it has answered
                                ((SwitchMaterial) v).setChecked(e.getStatusBoolean());
                                listener.onEventClick(e.getId(), !e.getStatusBoolean());
                            }
                        }
                    }
                });

                holder.buttonON.setChecked(mEventInfo.getStatusBoolean());
            }

            if (holder.name != null)
                holder.name.setText(mEventInfo.getName());

            if (holder.message != null) {
                if (mEventInfo.getStatusBoolean()) {
                    holder.message.setText("Status: " + context.getString(R.string.button_state_on));
                } else {
                    holder.message.setText("Status: " + context.getString(R.string.button_state_off));
                }
            }

            DeviceIconBinder.bind(holder.iconRow, nl.hnogames.domoticzapi.R.drawable.dz_electric_meter_fill);
        }
    }

    @Override
    public int getItemCount() {
        return filteredData != null ? filteredData.size() : 0;
    }

    @Override
    public long getItemId(int position) {
        if (filteredData != null && position < filteredData.size()) {
            return filteredData.get(position).getId();
        }
        return RecyclerView.NO_ID;
    }

    public interface onClickListener {
        void onItemClick(int position, View v);
    }

    public static class DataObjectHolder extends RecyclerView.ViewHolder
            implements View.OnClickListener {
        TextView name;
        TextView message;
        SwitchMaterial buttonON;
        ImageView iconRow;

        public DataObjectHolder(View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.logs_name);
            message = itemView.findViewById(R.id.logs_message);
            iconRow = itemView.findViewById(R.id.rowIcon);
            buttonON = itemView.findViewById(R.id.switch_button);
            itemView.setOnClickListener(this);
        }

        @Override
        public void onClick(View v) {
        }
    }

    private class ItemFilter extends Filter {
        @Override
        protected FilterResults performFiltering(CharSequence constraint) {

            String filterString = constraint.toString().toLowerCase();

            Filter.FilterResults results = new FilterResults();

            final ArrayList<EventInfo> list = data;

            int count = list.size();
            final ArrayList<EventInfo> nlist = new ArrayList<EventInfo>(count);

            EventInfo filterableObject;

            for (int i = 0; i < count; i++) {
                filterableObject = list.get(i);
                if (filterableObject.getName().toLowerCase().contains(filterString)) {
                    nlist.add(filterableObject);
                }
            }

            results.values = nlist;
            results.count = nlist.size();

            return results;
        }

        @SuppressWarnings("unchecked")
        @Override
        protected void publishResults(CharSequence constraint, FilterResults results) {
            filteredData = (ArrayList<EventInfo>) results.values;
            notifyDataSetChanged();
        }
    }
}