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

    private val VALID_NAME = Regex("^[A-Za-z0-9_]{1,64}$")

    fun candidates(name: String?): List<String> {
        val trimmed = name?.trim().orEmpty()
        // the name comes from the server: only a plain resource name may reach Resources.getIdentifier
        if (!VALID_NAME.matches(trimmed)) return listOf(FALLBACK)
        val n = trimmed.lowercase(java.util.Locale.ROOT)
        MAPPED[n]?.let { return it }
        return listOf(n, "dz_${n}_fill", FALLBACK).distinct()
    }
}
