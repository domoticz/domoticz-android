package nl.hnogames.domoticz.fragments

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.adapters.DeviceCardListAdapter
import nl.hnogames.domoticz.adapters.WeatherCardAdapter
import nl.hnogames.domoticz.ui.device.LogKind
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** The Weather page: device tiles of `getdevices&filter=weather`. */
class Weather : SensorCardsFragment() {
    override val deviceFilter = "weather"

    override val cacheKey = "WeatherDevices"

    override val title = R.string.title_weather

    override val logKind = LogKind.WEATHER

    override fun createAdapter(context: Context, serverUtil: ServerUtil, data: ArrayList<DevicesInfo>): DeviceCardListAdapter =
        WeatherCardAdapter(context, serverUtil, data, this)
}
