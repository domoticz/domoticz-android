package nl.hnogames.domoticz.ui.graph

import android.content.Context
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import java.util.ArrayList

/** Loads the devices that have a graph, as [CompareCandidate]s: those with a spark key of [DeviceUiMapper] and a [CompareKind]. */
object CompareDeviceLoader {
    /** Calls [onResult] once, on the main thread, with the devices (in server order) or null when they could not be loaded. */
    @JvmStatic
    fun load(context: Context, onResult: (List<CompareCandidate>?) -> Unit) {
        val app = context.applicationContext
        try {
            StaticHelper.getDomoticz(app).getDevices(object : DevicesReceiver {
                override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {
                    onResult(candidates(mDevicesInfo.orEmpty()))
                }

                override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {}

                override fun onError(error: Exception?) = onResult(null)
            }, 0, null)
        } catch (_: Exception) {
            onResult(null)
        }
    }

    private fun candidates(devices: List<DevicesInfo>): List<CompareCandidate> {
        val mapper = DeviceUiMapper(MapperConfig(), AndroidLabelSource)
        val out = ArrayList<CompareCandidate>()
        for (d in devices) {
            try {
                val spark = mapper.fromDevice(d).spark ?: continue
                val kind = CompareKind.of(spark.sensor, d.type, d.subType) ?: continue
                if (d.idx > 0) out.add(CompareCandidate(d.idx, d.name.orEmpty().ifBlank { "#${d.idx}" }, kind))
            } catch (_: Exception) {
                // a device the mapper cannot read is not offered
            }
        }
        return out
    }
}
