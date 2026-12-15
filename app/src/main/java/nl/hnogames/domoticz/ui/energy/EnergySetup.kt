package nl.hnogames.domoticz.ui.energy

import nl.hnogames.domoticzapi.Containers.EnergyDashboardInfo

data class ExtraSlot(val slot: Int, val id: Int, val field: String, val icon: String?)

/** The configured energy dashboard: which device sits in which slot, plus display flags. */
data class EnergySetup(
    val p1: Int?,
    val solar: Int?,
    val batteryWatt: Int?,
    val batterySoc: Int?,
    val batteryVolt: Int?,
    val batteryEnergyIn: Int?,
    val batteryEnergyOut: Int?,
    val gas: Int?,
    val water: Int?,
    val outsideTemp: Int?,
    val text: Int?,
    val extras: List<ExtraSlot>,
    val airco: List<Int>,
    val convertWaterM3ToLiter: Boolean,
    val displayFlowWithLines: Boolean,
    val displayOutsideTemp: Boolean,
    val displayTime: Boolean,
    val useCustomIcons: Boolean,
) {
    fun deviceIds(): List<Int> {
        val ids = LinkedHashSet<Int>()
        listOf(p1, solar, batteryWatt, batterySoc, batteryVolt, batteryEnergyIn, batteryEnergyOut,
            gas, water, outsideTemp, text).forEach { if (it != null) ids.add(it) }
        extras.forEach { ids.add(it.id) }
        ids.addAll(airco)
        return ids.toList()
    }

    val isEmpty: Boolean get() = deviceIds().isEmpty()

    companion object {
        private fun id(v: Int): Int? = if (v > 0) v else null

        private fun extra(slot: Int, id: Int, field: String?, icon: String?, default: String): ExtraSlot? {
            if (id <= 0) return null
            return ExtraSlot(slot, id, field?.takeIf { it.isNotBlank() } ?: default, icon?.takeIf { it.isNotBlank() })
        }

        fun from(info: EnergyDashboardInfo): EnergySetup = EnergySetup(
            p1 = id(info.idP1),
            solar = id(info.idSolar),
            batteryWatt = id(info.idBatteryWatt),
            batterySoc = id(info.idBatterySoc),
            batteryVolt = id(info.idBatteryVolt),
            batteryEnergyIn = id(info.idBatteryEnergyIn),
            batteryEnergyOut = id(info.idBatteryEnergyOut),
            gas = id(info.idGas),
            water = id(info.idWater),
            outsideTemp = id(info.idOutsideTempSensor),
            text = id(info.idTextSensor),
            extras = listOfNotNull(
                extra(1, info.idExtra1, info.extra1Field, info.extra1Icon, "Usage"),
                extra(2, info.idExtra2, info.extra2Field, info.extra2Icon, "CounterToday"),
                extra(3, info.idExtra3, info.extra3Field, info.extra3Icon, "Data"),
            ),
            airco = info.idAirco.filter { it > 0 },
            convertWaterM3ToLiter = info.isConvertWaterM3ToLiter,
            displayFlowWithLines = info.isDisplayFlowWithLines,
            displayOutsideTemp = info.isDisplayOutsideTemp,
            displayTime = info.isDisplayTime,
            useCustomIcons = info.isUseCustomIcons,
        )
    }
}
