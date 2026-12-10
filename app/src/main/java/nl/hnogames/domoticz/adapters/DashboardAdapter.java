package nl.hnogames.domoticz.adapters;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

import nl.hnogames.domoticz.interfaces.switchesClickListener;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

/**
 * The dashboard and the plan screens as device cards; everything shared with the other card pages is in
 * {@link DeviceCardListAdapter}. Both pages sit behind one header row (EasyHeaderFooterAdapter: the clock and plans of
 * the dashboard, the plan chips of a plan) and share the saved "dashboard" order.
 */
public class DashboardAdapter extends DeviceCardListAdapter {
    /**
     * Added to the idx of a scene or group to tell its device-control id apart from a device with the same idx
     * (CustomControlService).
     */
    public static final int ID_SCENE_SWITCH = 3000;
    public static List<String> mCustomSorting;

    public DashboardAdapter(Context context,
                            ServerUtil serverUtil,
                            ArrayList<DevicesInfo> data,
                            switchesClickListener listener) {
        super(context, serverUtil, listener, "dashboard", 1, true);
        if (mCustomSorting == null)
            mCustomSorting = mSharedPrefs.getSortingList("dashboard");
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
}
