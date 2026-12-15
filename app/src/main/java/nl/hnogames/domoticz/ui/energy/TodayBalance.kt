package nl.hnogames.domoticz.ui.energy

import nl.hnogames.domoticzapi.Containers.EnergyBalanceInfo

/**
 * Today's energy totals in kWh. Server values win; a missing one is derived from the device counters and
 * [estimated] is set. [selfSufficiency] is a fraction 0..1 (the server sends percent).
 */
data class TodayBalance(
    val houseKwh: Double?,
    val importKwh: Double?,
    val exportKwh: Double?,
    val solarKwh: Double?,
    val fromGridKwh: Double?,
    val fromSolarKwh: Double?,
    val fromBatteryKwh: Double?,
    val selfSufficiency: Double?,
    val estimated: Boolean,
) {
    companion object {
        private fun ok(v: Double?): Double? = v?.takeIf { !it.isNaN() && !it.isInfinite() }

        @JvmStatic
        fun from(balance: EnergyBalanceInfo?, readings: EnergyReadings): TodayBalance {
            var estimated = false
            fun pick(server: Double?, fallback: () -> Double?): Double? {
                ok(server)?.let { return it }
                val f = ok(fallback())
                if (f != null) estimated = true
                return f
            }

            val imp = pick(balance?.importKwh) { readings.grid?.todayImportKwh }
            val exp = pick(balance?.export) { readings.grid?.todayExportKwh }
            val sol = pick(balance?.solar) { readings.solar?.todayKwh }
            val battIn = readings.battery?.todayInKwh
            val battOut = readings.battery?.todayOutKwh
            val house = pick(balance?.house) {
                if (imp == null) null
                else imp + (sol ?: 0.0) - (exp ?: 0.0) + (battOut ?: 0.0) - (battIn ?: 0.0)
            }?.let { maxOf(it, 0.0) }

            val fromGrid = pick(balance?.gridToHouse) { imp }
            val fromBattery = pick(balance?.batteryToHouse) { battOut }
            val fromSolar = pick(balance?.solarToHouse) {
                if (house == null || fromGrid == null) null else maxOf(house - fromGrid - (fromBattery ?: 0.0), 0.0)
            }

            val server = ok(balance?.selfSufficiency)?.let { (it / 100.0).coerceIn(0.0, 1.0) }
            val self = server ?: if (house != null && house > 0.0 && imp != null) {
                estimated = true
                ((house - imp) / house).coerceIn(0.0, 1.0)
            } else null

            return TodayBalance(house, imp, exp, sol, fromGrid, fromSolar, fromBattery, self, estimated)
        }
    }
}
