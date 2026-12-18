package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/** One model per family, built like the card tests do. */
object DetailFixtures {
    private val m = mapper()

    fun toggle(idx: Int = 3) = m.fromDevice(device(idx = idx, status = "On") { put("Timers", "false") })
    fun push() = m.fromDevice(device(switchTypeVal = 9, status = "Off"))
    fun dimmer() = m.fromDevice(device(switchTypeVal = 7, status = "On") { put("LevelInt", 40); put("MaxDimLevel", 100) })
    fun colour() = m.fromDevice(device(subType = "RGB", switchTypeVal = 7) { put("LevelInt", 40); put("MaxDimLevel", 100) })
    fun blinds() = m.fromDevice(device(switchTypeVal = 3, status = "Closed"))
    fun blindsPercent() = m.fromDevice(device(switchTypeVal = 13, status = "Open") { put("LevelInt", 30); put("MaxDimLevel", 100) })
    fun selector(hidden: Boolean = false) = m.fromDevice(device(switchTypeVal = 18) {
        put("LevelNames", "Off|A|B"); put("LevelInt", 20); put("LevelOffHidden", hidden)
    })
    fun security() = m.fromDevice(
        device(type = "Security", subType = "Security Panel", switchTypeVal = 0, switchType = "Security", status = "Normal", typeImg = "security")
    )
    fun evohomeController() = m.fromDevice(
        device(type = "Heating", subType = "Evohome", switchTypeVal = 0, switchType = "evohome", status = "Auto", typeImg = "override_mini")
    )
    fun sensor(spark: Boolean = true): DeviceUiModel {
        val model = m.fromDevice(DeviceFixtures.sensor())
        return if (spark) model else model.copy(spark = null)
    }
    fun rangeSensor() = m.fromDevice(
        DeviceFixtures.sensor(data = "21.5 C", idx = 15) {
            put("Temp", 21.5)
            put("Color", """{"temp":[{"from":0,"to":20,"color":"#2196f3"},{"from":20,"to":40,"color":"#f44336"}]}""")
        }
    )
    fun textSensor() = m.fromDevice(DeviceFixtures.sensor(type = "General", subType = "Text", data = "hello", typeImg = "text"))
    fun binarySensor() = m.fromDevice(device(switchTypeVal = 4))
    fun thermostat(protected: Boolean = false, modes: Boolean = false) = m.fromDevice(
        DeviceFixtures.sensor(type = "Thermostat", subType = "SetPoint", data = "21.0", idx = 12) {
            put("SetPoint", "21.0"); put("Protected", protected)
            if (modes) { put("Modes", "0;Off;1;Heat;"); put("Mode", 1) }
        }
    )
    fun evohomeZone(protected: Boolean = false, status: String = "TemporaryOverride") = m.fromDevice(
        DeviceFixtures.sensor(type = "Heating", subType = "Zone", data = "20.5 C, 21.0", typeImg = "override_mini", idx = 13) {
            put("Temp", 20.5); put("SetPoint", "21.0"); put("HardwareName", "evohome"); put("Status", status); put("Protected", protected)
        }
    )
    fun thermostatMode() = m.fromDevice(
        DeviceFixtures.sensor(type = "General", subType = "Thermostat Mode", data = "Heat", idx = 14) {
            put("Modes", "0;Off;1;Heat;"); put("Mode", 1)
        }
    )
    fun scene(timers: Boolean = false) = m.fromScene(DeviceFixtures.scene(type = "Scene", timers = timers, idx = 7))
    fun group(status: String = "On") = m.fromScene(DeviceFixtures.scene(type = "Group", status = status, idx = 9))

    /** Every family at least once. */
    fun all(): List<DeviceUiModel> = listOf(
        toggle(), push(), dimmer(), colour(), blinds(), blindsPercent(), selector(), security(), evohomeController(), sensor(), rangeSensor(),
        textSensor(), binarySensor(), thermostat(), thermostat(modes = true), evohomeZone(), thermostatMode(), scene(), group()
    )

}
