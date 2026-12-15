package nl.hnogames.domoticz.ui.energy

enum class EnergyUnit { W, KW, KWH, WH, M3, LITER, PERCENT, CELSIUS, NONE }

data class Quantity(val value: Double, val unit: EnergyUnit)

/** Parses and converts the "705 Watt" / "0.044 m3" style strings Domoticz puts in getdevices. */
object EnergyUnits {
    private val PATTERN = Regex("""^([+-]?(?:\d+(?:\.\d*)?|\.\d+))\s*([A-Za-z%][A-Za-z0-9%]*)?$""")

    private val UNITS = mapOf(
        "w" to EnergyUnit.W, "watt" to EnergyUnit.W, "watts" to EnergyUnit.W,
        "kw" to EnergyUnit.KW,
        "kwh" to EnergyUnit.KWH,
        "wh" to EnergyUnit.WH,
        "m3" to EnergyUnit.M3,
        "l" to EnergyUnit.LITER, "liter" to EnergyUnit.LITER, "liters" to EnergyUnit.LITER,
        "litre" to EnergyUnit.LITER, "litres" to EnergyUnit.LITER,
        "%" to EnergyUnit.PERCENT,
        "c" to EnergyUnit.CELSIUS,
    )

    /** Null for blank or unparseable input. A number without unit gives [EnergyUnit.NONE]. */
    fun parse(text: String?): Quantity? {
        val m = PATTERN.matchEntire(text?.trim().orEmpty()) ?: return null
        val value = m.groupValues[1].toDoubleOrNull() ?: return null
        if (!value.isFinite()) return null
        val unitText = m.groupValues[2]
        val unit = if (unitText.isEmpty()) EnergyUnit.NONE
        else UNITS[unitText.lowercase(java.util.Locale.ROOT)] ?: return null
        return Quantity(value + 0.0, unit) // + 0.0 turns -0.0 into 0.0
    }

    /** Watts, or null when the unit is not a power unit. */
    fun watts(q: Quantity?): Double? = when (q?.unit) {
        EnergyUnit.W -> q.value
        EnergyUnit.KW -> q.value * 1000.0
        else -> null
    }?.takeIf { it.isFinite() }

    /** kWh; a unitless counter is taken as kWh. Null for other units. */
    fun kwh(q: Quantity?): Double? = when (q?.unit) {
        EnergyUnit.KWH, EnergyUnit.NONE -> q.value
        EnergyUnit.WH -> q.value / 1000.0
        else -> null
    }?.takeIf { it.isFinite() }

    /** With [convertM3ToLiter] a m3 quantity becomes liters; everything else (including an overflowing conversion) is returned unchanged. */
    fun liters(q: Quantity, convertM3ToLiter: Boolean): Quantity {
        if (!convertM3ToLiter || q.unit != EnergyUnit.M3) return q
        val l = q.value * 1000.0
        return if (l.isFinite()) Quantity(l, EnergyUnit.LITER) else q
    }
}
