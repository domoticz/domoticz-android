package nl.hnogames.domoticz.adapters

import android.content.Context
import nl.hnogames.domoticz.interfaces.switchesClickListener
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil

/*
 * The Temperature, Utilities and Weather pages as device cards. Each keeps the sort name its old adapter saved under;
 * the entries are bare idx values, which DeviceCardModels.sortToken still writes and reads for a device, so the
 * orders saved by the old adapters keep working.
 */

class TemperatureCardAdapter(
    context: Context, serverUtil: ServerUtil, data: ArrayList<DevicesInfo>, listener: switchesClickListener
) : DeviceCardListAdapter(context, serverUtil, listener, SORT_NAME, 0) {
    init {
        if (sorting == null) sorting = mSharedPrefs.getSortingList(SORT_NAME)
        setData(data)
    }

    override fun getCustomSorting(): List<String>? = sorting

    override fun setCustomSorting(sorting: List<String>?) {
        TemperatureCardAdapter.sorting = sorting
    }

    companion object {
        const val SORT_NAME = "temperature"

        @JvmStatic
        var sorting: List<String>? = null
    }
}

class UtilityCardAdapter(
    context: Context, serverUtil: ServerUtil, data: ArrayList<DevicesInfo>, listener: switchesClickListener
) : DeviceCardListAdapter(context, serverUtil, listener, SORT_NAME, 0) {
    init {
        if (sorting == null) sorting = mSharedPrefs.getSortingList(SORT_NAME)
        setData(data)
    }

    override fun getCustomSorting(): List<String>? = sorting

    override fun setCustomSorting(sorting: List<String>?) {
        UtilityCardAdapter.sorting = sorting
    }

    companion object {
        const val SORT_NAME = "utilities"

        @JvmStatic
        var sorting: List<String>? = null
    }
}

class WeatherCardAdapter(
    context: Context, serverUtil: ServerUtil, data: ArrayList<DevicesInfo>, listener: switchesClickListener
) : DeviceCardListAdapter(context, serverUtil, listener, SORT_NAME, 0) {
    init {
        if (sorting == null) sorting = mSharedPrefs.getSortingList(SORT_NAME)
        setData(data)
    }

    override fun getCustomSorting(): List<String>? = sorting

    override fun setCustomSorting(sorting: List<String>?) {
        WeatherCardAdapter.sorting = sorting
    }

    companion object {
        const val SORT_NAME = "weather"

        @JvmStatic
        var sorting: List<String>? = null
    }
}
