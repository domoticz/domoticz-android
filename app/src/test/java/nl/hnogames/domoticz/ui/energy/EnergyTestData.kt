package nl.hnogames.domoticz.ui.energy

import nl.hnogames.domoticzapi.Containers.EnergyBalanceInfo
import nl.hnogames.domoticzapi.Containers.EnergyDashboardInfo
import org.json.JSONObject
import java.util.Locale

/** Fixtures shared by the energy screen tests. */
object EnergyTestData {
    const val FULL = """{"idP1":1417,"idSolar":1661,"idBatteryWatt":2169,"idBatterySoc":2170,
        "idGas":1434,"idWater":1536,"idOutsideTempSensor":1452,"idTextSensor":1672,
        "idExtra1":2174,"Extra1Icon":"car","idExtra2":1685,"Extra2Icon":"heater","Extra2Field":"Usage",
        "DisplayOutsideTemp":true,"DisplayTime":false,"ConvertWaterM3ToLiter":false}"""

    val format = EnergyFormat(Locale.US)

    private fun text(name: String): String =
        (EnergyTestData::class.java.classLoader!!.getResourceAsStream(name) ?: error("missing $name"))
            .readBytes().toString(Charsets.UTF_8)

    fun devices(): Map<Int, DeviceFields> = DeviceJson.parseResult(JSONObject(text("energy/getdevices_energy.json")))

    fun balance(day: String = "2026-12-15"): EnergyBalanceInfo {
        val o = JSONObject(text("energy/getenergybalance.json"))
        o.put("Day", day)
        return EnergyBalanceInfo.parse(o)
    }

    fun dashboard(json: String = FULL): EnergyDashboardInfo = EnergyDashboardInfo.parse(JSONObject(json))

    fun setup(json: String = FULL): EnergySetup = EnergySetup.from(dashboard(json))
}
