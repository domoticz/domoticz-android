package nl.hnogames.domoticz.ui.energy

/** Instantaneous power flows in watts, all >= 0. */
data class PowerFlows(
    val solarToHouse: Double,
    val solarToGrid: Double,
    val solarToBattery: Double,
    val gridToHouse: Double,
    val gridToBattery: Double,
    val batteryToHouse: Double,
    val batteryToGrid: Double,
    val houseW: Double,
    val extraW: List<Double>,
)

/** Port of the Domoticz web dashboard flow algorithm. */
object PowerFlow {
    private const val FULL_SOC = 99.9

    private fun pos(v: Double?): Double = if (v == null || v.isNaN() || v.isInfinite() || v < 0.0) 0.0 else v

    /**
     * [gridNetW] is import minus export, [batteryW] is positive while charging. Solar charges the battery first, then
     * covers export, then the house; battery discharge covers the remaining export, then the house; grid import
     * covers the rest of the house and any battery charge solar did not cover. At [socPercent] >= 99.9 a reported
     * charge is not charging: that power goes to the house. [extras] are clamped to >= 0 (null counts as 0).
     */
    @JvmStatic
    fun compute(
        gridNetW: Double?,
        solarW: Double?,
        batteryW: Double?,
        socPercent: Double?,
        extras: List<Double?> = emptyList(),
    ): PowerFlows {
        val grid = if (gridNetW == null || gridNetW.isNaN() || gridNetW.isInfinite()) 0.0 else gridNetW
        val solar = pos(solarW)
        val battery = if (batteryW == null || batteryW.isNaN() || batteryW.isInfinite()) 0.0 else batteryW
        val import = maxOf(grid, 0.0)
        val export = maxOf(-grid, 0.0)
        val full = socPercent != null && socPercent >= FULL_SOC
        val charge = if (full) 0.0 else maxOf(battery, 0.0)
        val discharge = maxOf(-battery, 0.0)

        val solarToBattery = minOf(solar, charge)
        var solarLeft = solar - solarToBattery
        val solarToGrid = minOf(solarLeft, export)
        solarLeft -= solarToGrid
        val solarToHouse = solarLeft

        val batteryToGrid = minOf(discharge, export - solarToGrid)
        val batteryToHouse = discharge - batteryToGrid

        val gridToBattery = minOf(charge - solarToBattery, import)
        val gridToHouse = import - gridToBattery

        return PowerFlows(
            solarToHouse = solarToHouse,
            solarToGrid = solarToGrid,
            solarToBattery = solarToBattery,
            gridToHouse = gridToHouse,
            gridToBattery = gridToBattery,
            batteryToHouse = batteryToHouse,
            batteryToGrid = batteryToGrid,
            houseW = solarToHouse + batteryToHouse + gridToHouse,
            extraW = extras.map { pos(it) },
        )
    }

}
