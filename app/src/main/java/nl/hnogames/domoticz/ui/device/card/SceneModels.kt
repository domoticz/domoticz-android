package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ads.AdSlot
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticzapi.Containers.SceneInfo

/** Builds the card models of the scenes screen, keyed by idx. */
object SceneModels {
    /** Maps every item except the ad placeholder. */
    @JvmStatic
    fun build(list: List<SceneInfo>, mapper: DeviceUiMapper): HashMap<Int, DeviceUiModel> {
        val result = HashMap<Int, DeviceUiModel>(list.size * 2)
        for (s in list) {
            if (AdSlot.isAd(s.idx)) continue
            result[s.idx] = mapper.fromScene(s)
        }
        return result
    }
}
