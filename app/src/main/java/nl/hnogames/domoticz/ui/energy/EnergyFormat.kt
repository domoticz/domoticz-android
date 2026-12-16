package nl.hnogames.domoticz.ui.energy

import java.text.NumberFormat
import java.util.Locale

/** Locale aware display strings for the energy screen. */
class EnergyFormat(private val locale: Locale) {
    private fun number(v: Double, decimals: Int): String {
        if (!v.isFinite()) return "–"
        val f = NumberFormat.getNumberInstance(locale)
        f.minimumFractionDigits = decimals
        f.maximumFractionDigits = decimals
        f.isGroupingUsed = true
        val rounded = java.math.BigDecimal.valueOf(v).setScale(decimals, java.math.RoundingMode.HALF_EVEN)
        return f.format(if (rounded.signum() == 0) 0.0 else v)
    }

    fun power(watts: Double): String =
        if (kotlin.math.abs(watts) < 1000.0) "${number(watts, 0)} W" else "${number(watts / 1000.0, 1)} kW"

    fun kwh(value: Double): String = "${number(value, 2)} kWh"

    fun gas(m3: Double): String = "${number(m3, 3)} m³"

    fun waterLiters(liters: Double): String = "${number(liters, 0)} L"

    fun waterM3(m3: Double): String = "${number(m3, 3)} m³"

    /** Formats a water quantity in its own unit. */
    fun water(q: Quantity): String = when (q.unit) {
        EnergyUnit.LITER -> waterLiters(q.value)
        else -> waterM3(q.value)
    }

    fun celsius(c: Double): String = "${number(c, 1)} °C"

    fun percent(value: Double): String = "${number(value, 0)}%"
}
