package nl.hnogames.domoticz.ui.energy

import kotlin.math.abs

data class GridReading(
    val importW: Double?,
    val exportW: Double?,
    val todayImportKwh: Double?,
    val todayExportKwh: Double?,
    val meterImportKwh: Double?,
    val meterExportKwh: Double?,
    val isP1: Boolean,
)

data class SolarReading(val watts: Double?, val todayKwh: Double?)

/** [watts] is positive while charging. */
data class BatteryReading(
    val watts: Double?,
    val socPercent: Double?,
    val todayInKwh: Double?,
    val todayOutKwh: Double?,
)

data class MeterReading(val today: Quantity?, val total: Quantity?)

data class ExtraReading(
    val slot: Int,
    val iconName: String,
    val value: String,
    val watts: Double?,
    val subtitle: String?,
)

data class EnergyReadings(
    val grid: GridReading?,
    val solar: SolarReading?,
    val battery: BatteryReading?,
    val gas: MeterReading?,
    val water: MeterReading?,
    val outsideTempC: Double?,
    val text: String?,
    val extras: List<ExtraReading>,
    val missingIds: List<Int>,
) {
    companion object {
        private const val P1_TYPE = "P1 Smart Meter"

        private fun DeviceFields.q(key: String) = EnergyUnits.parse(fields[key])

        /** Counter text; a unitless value is taken to be [default]. */
        private fun DeviceFields.counter(key: String, default: EnergyUnit): Quantity? =
            q(key)?.let { if (it.unit == EnergyUnit.NONE) it.copy(unit = default) else it }

        private fun DeviceFields.todayKwh(): Double? = EnergyUnits.kwh(q("CounterToday") ?: q("Data"))

        fun from(setup: EnergySetup, devices: Map<Int, DeviceFields>): EnergyReadings {
            val missing = setup.deviceIds().filter { it !in devices }
            fun dev(id: Int?): DeviceFields? = id?.let { devices[it] }

            val grid = dev(setup.p1)?.let { d ->
                val p1 = d.type == P1_TYPE
                GridReading(
                    importW = EnergyUnits.watts(d.q("Usage")),
                    exportW = if (p1) EnergyUnits.watts(d.q("UsageDeliv")) else null,
                    todayImportKwh = EnergyUnits.kwh(d.q("CounterToday")),
                    todayExportKwh = if (p1) EnergyUnits.kwh(d.q("CounterDelivToday")) else null,
                    meterImportKwh = EnergyUnits.kwh(d.q("Counter")),
                    meterExportKwh = if (p1) EnergyUnits.kwh(d.q("CounterDeliv")) else null,
                    isP1 = p1,
                )
            }

            val solar = dev(setup.solar)?.let { d ->
                SolarReading(
                    watts = (EnergyUnits.watts(d.q("Usage") ?: d.q("Data")))?.let { abs(it) },
                    todayKwh = d.todayKwh()?.let { abs(it) },
                )
            }

            val battery = if (setup.batteryWatt == null && setup.batterySoc == null &&
                setup.batteryEnergyIn == null && setup.batteryEnergyOut == null
            ) null else {
                val w = dev(setup.batteryWatt)?.let { d ->
                    val data = d.q("Data")
                    val dataIsEnergy = data?.unit == EnergyUnit.KWH || data?.unit == EnergyUnit.WH
                    if (dataIsEnergy) EnergyUnits.watts(d.q("Usage"))
                    else EnergyUnits.watts(data) ?: EnergyUnits.watts(d.q("Usage"))
                }
                BatteryReading(
                    watts = w,
                    socPercent = dev(setup.batterySoc)?.q("Data")?.takeIf { it.unit == EnergyUnit.PERCENT }?.value,
                    todayInKwh = dev(setup.batteryEnergyIn)?.todayKwh(),
                    todayOutKwh = dev(setup.batteryEnergyOut)?.todayKwh(),
                )
            }

            fun meter(d: DeviceFields?, convert: Boolean): MeterReading? = d?.let {
                fun fix(q: Quantity?) = q?.let { v -> EnergyUnits.liters(v, convert) }
                MeterReading(
                    today = fix(it.counter("CounterToday", EnergyUnit.M3) ?: it.counter("Data", EnergyUnit.M3)),
                    total = fix(it.counter("Counter", EnergyUnit.M3)),
                )
            }

            val extras = setup.extras.mapNotNull { s ->
                val d = devices[s.id] ?: return@mapNotNull null
                val value = d.fields[s.field] ?: return@mapNotNull null
                val today = d.fields["CounterToday"]
                val subtitle = if (s.field != "CounterToday" && today != null &&
                    (today.contains("kwh", true) || today.contains("m3", true))
                ) today else null
                ExtraReading(s.slot, s.icon.orEmpty(), value, EnergyUnits.watts(EnergyUnits.parse(value)), subtitle)
            }

            return EnergyReadings(
                grid = grid,
                solar = solar,
                battery = battery,
                gas = meter(dev(setup.gas), false),
                water = meter(dev(setup.water), setup.convertWaterM3ToLiter),
                outsideTempC = dev(setup.outsideTemp)?.let { d ->
                    (d.q("Temp") ?: d.q("Data"))?.value
                },
                text = dev(setup.text)?.fields?.get("Data"),
                extras = extras,
                missingIds = missing,
            )
        }
    }
}
