package nl.hnogames.domoticz.ui.device

import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import org.json.JSONObject

/**
 * Builds [DevicesInfo] and [SceneInfo] from getdevices-style JSON, modelled on the device() helper of DomoticzIconsTest.
 * LevelNames and Modes are plain text here: the DevicesInfo constructor decodes them with android.util.Base64 when
 * they look like base64, which does not exist on the JVM ("Off|Low|Mid|High" and "0;Off;1;Heat;" never match).
 */
object DeviceFixtures {
    /** Switch type names as Domoticz reports them, by SwitchTypeVal. */
    val SWITCH_TYPE_NAMES = mapOf(
        0 to "On/Off", 1 to "Doorbell", 2 to "Contact", 3 to "Blinds", 4 to "X10 Siren", 5 to "Smoke Detector",
        6 to "Blinds Inverted", 7 to "Dimmer", 8 to "Motion Sensor", 9 to "Push On Button", 10 to "Push Off Button",
        11 to "Door Contact", 12 to "Dusk Sensor", 13 to "Blinds Percentage", 14 to "Venetian Blinds US",
        15 to "Venetian Blinds EU", 16 to "Blinds Percentage Inverted", 17 to "Media Player", 18 to "Selector",
        19 to "Door Lock", 20 to "Door Lock Inverted", 21 to "Blinds + Stop", 22 to "Blinds + Stop"
    )

    /** A light/switch device. Pass null for [type], [subType] or [switchType] to leave the key out of the JSON. */
    fun device(
        type: String? = "Light/Switch",
        subType: String? = "Switch",
        switchTypeVal: Int = 0,
        switchType: String? = SWITCH_TYPE_NAMES[switchTypeVal],
        status: String? = "On",
        data: String? = status,
        image: String? = "Light",
        typeImg: String? = "lightbulb",
        customImage: Int = 0,
        idx: Int = 1,
        name: String = "Test",
        extra: JSONObject.() -> Unit = {}
    ): DevicesInfo {
        val o = JSONObject()
        o.put("idx", idx.toString())
        o.put("Name", name)
        type?.let { o.put("Type", it) }
        subType?.let { o.put("SubType", it) }
        switchType?.let { o.put("SwitchType", it) }
        o.put("SwitchTypeVal", switchTypeVal)
        status?.let { o.put("Status", it) }
        data?.let { o.put("Data", it) }
        image?.let { o.put("Image", it) }
        typeImg?.let { o.put("TypeImg", it) }
        o.put("CustomImage", customImage)
        o.extra()
        return DevicesInfo(o)
    }

    /** A utility or sensor device: no switch type keys, as Domoticz reports them. */
    fun sensor(
        type: String = "Temp",
        subType: String = "LaCrosse TX3",
        data: String? = "21.5 C",
        typeImg: String? = "temperature",
        idx: Int = 1,
        extra: JSONObject.() -> Unit = {}
    ): DevicesInfo {
        val o = JSONObject()
        o.put("idx", idx.toString())
        o.put("Name", "Sensor")
        o.put("Type", type)
        o.put("SubType", subType)
        data?.let { o.put("Data", it) }
        typeImg?.let { o.put("TypeImg", it) }
        o.extra()
        return DevicesInfo(o)
    }

    fun scene(
        type: String = "Scene",
        status: String = "Off",
        protected: Boolean = false,
        timers: Boolean = false,
        idx: Int = 5,
        favorite: Int = 0
    ): SceneInfo {
        val o = JSONObject()
        o.put("idx", idx.toString())
        o.put("Name", "Scene $idx")
        o.put("Type", type)
        o.put("Status", status)
        o.put("Protected", protected)
        o.put("Timers", timers.toString())
        o.put("Favorite", favorite)
        o.put("LastUpdate", "2024-03-05 12:30:00")
        return SceneInfo(o)
    }

    /** Splits the raw LevelNames and Modes strings of the JSON like the real LabelSource, minus Html decoding. */
    object FakeLabels : LabelSource {
        override fun levelNames(d: DevicesInfo): List<String>? =
            DeviceJson.parse(d.jsonObject).optString("LevelNames", "").takeIf { it.isNotEmpty() }?.split("|")

        override fun modes(d: DevicesInfo): List<String>? =
            DeviceJson.parse(d.jsonObject).optString("Modes", "").takeIf { it.isNotEmpty() }
                ?.split(";")?.filter { it.isNotEmpty() && it.toIntOrNull() == null }
    }

    fun mapper(config: MapperConfig = MapperConfig()) = DeviceUiMapper(config, FakeLabels)
}
