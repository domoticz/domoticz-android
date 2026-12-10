package nl.hnogames.domoticz.adapters;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

import nl.hnogames.domoticz.interfaces.switchesClickListener;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

/**
 * The switches screen as device cards; everything shared with the other card pages is in {@link DeviceCardListAdapter}.
 */
public class SwitchesAdapter extends DeviceCardListAdapter {
    public static List<String> mCustomSorting;

    public SwitchesAdapter(Context context,
                           ServerUtil serverUtil,
                           ArrayList<DevicesInfo> data,
                           switchesClickListener listener) {
        super(context, serverUtil, listener, "switches", 0);
        if (mCustomSorting == null)
            mCustomSorting = mSharedPrefs.getSortingList("switches");
        setData(data);
    }

    @Override
    protected List<String> getCustomSorting() {
        return mCustomSorting;
    }

    @Override
    protected void setCustomSorting(List<String> sorting) {
        mCustomSorting = sorting;
    }

    /**
     * Still referenced by the DashboardAdapter (setButtons); goes away with the dashboard migration.
     */
    interface Buttons {
        int NOTHING = 0;
    }
}
