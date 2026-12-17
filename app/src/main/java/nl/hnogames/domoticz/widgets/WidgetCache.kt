package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import org.json.JSONObject

/**
 * What goes into WidgetEntity.cacheJson and how it comes back. DevicesInfo and SceneInfo both keep the raw
 * JSON they were built from, so the cache is that raw object and a widget is rebuilt with the same constructor.
 */
object WidgetCache {
    @JvmStatic
    fun cacheJson(device: DevicesInfo): String? = device.jsonObject?.takeIf { it.isNotEmpty() }

    @JvmStatic
    fun cacheJson(scene: SceneInfo): String? = scene.jsonObject?.takeIf { it.isNotEmpty() }

    /** Rebuilds the device a widget shows; null when there is no (readable) cache. */
    @JvmStatic
    fun deviceFrom(cacheJson: String?, isScene: Boolean): DevicesInfo? {
        if (cacheJson.isNullOrEmpty()) return null
        return try {
            val row = JSONObject(cacheJson)
            if (isScene) sceneToDevice(SceneInfo(row)) else DevicesInfo(row)
        } catch (e: Exception) {
            null
        }
    }

    /** Scenes and groups come from their own endpoint; the widget code handles them as a DevicesInfo. */
    @JvmStatic
    fun sceneToDevice(scene: SceneInfo): DevicesInfo {
        val device = DevicesInfo()
        device.idx = scene.idx
        device.name = scene.name
        device.status = scene.statusInString // "On" / "Off"
        device.type = scene.type // "Scene" or "Group"
        device.lastUpdate = scene.lastUpdate
        // TypeImg drives the icon lookup in DomoticzIcons ("scene" / "group")
        device.typeImg = scene.type?.lowercase() ?: "scene"
        return device
    }

    /**
     * [cacheJson] with the position a command just set: Status always, Data only where the row has one. Used when the
     * command went through but the confirming fetch failed, so the cache does not go back to the old position.
     */
    @JvmStatic
    fun withPosition(cacheJson: String, status: String?, data: String?): String = try {
        val row = JSONObject(cacheJson)
        if (status != null) row.put("Status", status)
        if (data != null && row.has("Data")) row.put("Data", data)
        row.toString()
    } catch (e: Exception) {
        cacheJson
    }
}
