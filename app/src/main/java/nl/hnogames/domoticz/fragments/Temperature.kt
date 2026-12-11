package nl.hnogames.domoticz.fragments

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.adapters.DeviceCardListAdapter
import nl.hnogames.domoticz.adapters.TemperatureCardAdapter
import nl.hnogames.domoticz.ui.device.LogKind
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** The Temperature page: device tiles of `getdevices&filter=temp`. */
class Temperature : SensorCardsFragment() {
    override val deviceFilter = "temp"

    override val cacheKey = "TemperatureDevices"

    override val title = R.string.title_temperature

    override val logKind = LogKind.TEMPERATURE

    override fun createAdapter(context: Context, serverUtil: ServerUtil, data: ArrayList<DevicesInfo>): DeviceCardListAdapter =
        TemperatureCardAdapter(context, serverUtil, data, this)
}
