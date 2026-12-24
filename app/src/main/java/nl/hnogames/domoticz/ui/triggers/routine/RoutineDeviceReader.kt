package nl.hnogames.domoticz.ui.triggers.routine

import android.content.Context
import nl.hnogames.domoticz.triggers.routine.SceneMembersReader
import nl.hnogames.domoticz.widgets.WidgetDomoticz
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver

/** Reads one device, scene or group of [server], with the members of a scene or group. */
internal object RoutineDeviceReader {
    private const val NO_RESULT = "No value for result"

    fun read(context: Context, server: ServerInfo?, idx: Int, isSceneOrGroup: Boolean, done: (DeviceRead) -> Unit) {
        if (server == null) {
            done(DeviceRead.NoServer)
            return
        }
        try {
            val domoticz = WidgetDomoticz.forServer(context, server)
            domoticz.getDeviceFresh(object : DevicesReceiver {
                override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {}

                override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {
                    if (mDevicesInfo == null) done(DeviceRead.Missing)
                    else if (!isSceneOrGroup) done(DeviceRead.Found(mDevicesInfo, null))
                    else SceneMembersReader.read(domoticz, idx) { done(DeviceRead.Found(mDevicesInfo, it)) }
                }

                override fun onError(error: Exception?) =
                    // the server answered, without a result for this idx
                    done(if (error?.message?.contains(NO_RESULT) == true) DeviceRead.Missing else DeviceRead.Offline)
            }, idx, isSceneOrGroup)
        } catch (e: Exception) {
            done(DeviceRead.Offline)
        }
    }
}
