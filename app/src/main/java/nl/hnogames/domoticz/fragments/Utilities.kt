package nl.hnogames.domoticz.fragments

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.adapters.DeviceCardListAdapter
import nl.hnogames.domoticz.adapters.UtilityCardAdapter
import nl.hnogames.domoticz.ui.device.LogKind
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** The Utilities page: device tiles of `getdevices&filter=utility`. */
class Utilities : SensorCardsFragment() {
    override val deviceFilter = "utility"

    override val cacheKey = "UtilityDevices"

    override val title = R.string.title_utilities

    override val logKind = LogKind.UTILITY

    override fun createAdapter(context: Context, serverUtil: ServerUtil, data: ArrayList<DevicesInfo>): DeviceCardListAdapter =
        UtilityCardAdapter(context, serverUtil, data, this)
}
