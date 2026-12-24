package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.routines.SceneBlock
import nl.hnogames.domoticz.routines.SceneMemberGuard
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.SceneDevicesReceiver
import java.util.ArrayList

/** Reads the members of a scene or group and asks [SceneMemberGuard] about them. */
object SceneMembersReader {
    /** [done] gets null when nothing stands in the way. */
    fun read(domoticz: Domoticz, idx: Int, done: (SceneBlock?) -> Unit) {
        try {
            domoticz.getSceneDevicesFresh(object : SceneDevicesReceiver {
                override fun onReceiveSceneDevices(ids: List<Int>?) {
                    if (ids == null) {
                        done(SceneBlock.UNREADABLE)
                        return
                    }
                    domoticz.getDevicesByIdsFresh(object : DevicesReceiver {
                        override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) = done(SceneMemberGuard.refusal(ids, mDevicesInfo))
                        override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {}
                        override fun onError(error: Exception?) = done(SceneBlock.UNREADABLE)
                    }, ids)
                }

                override fun onError(error: Exception?) = done(SceneBlock.UNREADABLE)
            }, idx)
        } catch (e: Exception) {
            done(SceneBlock.UNREADABLE)
        }
    }
}
