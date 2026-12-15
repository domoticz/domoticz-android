package nl.hnogames.domoticz.ui.energy

/** Maps the Domoticz energy icon names to drawable names, best candidate first. */
object EnergyIcons {
    const val FALLBACK = "dz_bolt_fill"

    val MAPPED: Map<String, List<String>> = mapOf(
        "car" to listOf("dz_directions_car_fill"),
        "heater" to listOf("dz_mode_heat_fill"),
        "power" to listOf("dz_electric_meter_fill", "dz_bolt_fill"),
        "wave" to listOf("dz_heat_pump_fill"),
    )

    fun candidates(name: String?): List<String> {
        val n = name?.trim().orEmpty()
        if (n.isEmpty()) return listOf(FALLBACK)
        MAPPED[n.lowercase(java.util.Locale.ROOT)]?.let { return it }
        return listOf(n, "dz_${n}_fill", FALLBACK).distinct()
    }
}
