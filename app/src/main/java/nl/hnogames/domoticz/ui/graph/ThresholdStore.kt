package nl.hnogames.domoticz.ui.graph

import java.text.NumberFormat
import java.text.ParsePosition
import java.util.Locale

/** The two calls [ThresholdStore] needs of a preference store (Float values; null for a missing key). */
interface ThresholdValues {
    fun get(key: String): Float?
    fun put(key: String, value: Float)
}

/**
 * The threshold line of a graph. Stored per server and device as `graph_threshold_<serverKey>_<idx>`: NaN means the user
 * cleared it (the legacy value is then ignored) and 0 is a valid threshold. Without a value there the legacy
 * `threshold_<idx>` of the old graph is read, where 0 meant none. An empty [serverKey] uses the legacy key only. No Android types.
 */
class ThresholdStore(private val values: ThresholdValues) {
    /** The threshold of device [idx], or null for none. */
    fun read(serverKey: String, idx: Int): Double? {
        if (serverKey.isNotEmpty()) {
            val v = values.get(newKey(serverKey, idx))
            if (v != null) return if (v.isNaN() || v.isInfinite()) null else exact(v)
        }
        val legacy = values.get(legacyKey(idx)) ?: return null
        return if (legacy == 0f || legacy.isNaN() || legacy.isInfinite()) null else exact(legacy)
    }

    /** Saves [value] (null clears). */
    fun write(serverKey: String, idx: Int, value: Double?) {
        if (serverKey.isEmpty()) values.put(legacyKey(idx), value?.toFloat() ?: 0f)
        else values.put(newKey(serverKey, idx), value?.toFloat() ?: Float.NaN)
    }

    sealed interface Parsed {
        data object Cleared : Parsed
        data class Value(val v: Double) : Parsed
        data object Invalid : Parsed
    }

    companion object {
        fun newKey(serverKey: String, idx: Int) = "graph_threshold_${serverKey}_$idx"
        fun legacyKey(idx: Int) = "threshold_$idx"

        /** The decimal text of a stored float, without float noise (0.1f is 0.1). */
        private fun exact(f: Float): Double = f.toString().toDouble()

        /**
         * The input text as a threshold: empty clears; a comma is a decimal separator as well as a point (the last separator of
         * a text with both is the decimal one); digits of [locale] are read. Anything else is [Parsed.Invalid].
         */
        @JvmStatic
        fun parse(text: String?, locale: Locale): Parsed {
            val s = text?.trim().orEmpty().replace(" ", "")
            if (s.isEmpty()) return Parsed.Cleared
            val lastComma = s.lastIndexOf(',')
            val lastDot = s.lastIndexOf('.')
            val normal = when {
                lastComma >= 0 && lastDot >= 0 ->
                    if (lastComma > lastDot) s.replace(".", "").replace(',', '.') else s.replace(",", "")
                lastComma >= 0 -> s.replace(',', '.')
                else -> s
            }
            val d = normal.toDoubleOrNull() ?: run {
                val pos = ParsePosition(0)
                val n = NumberFormat.getInstance(locale).parse(s, pos)
                if (n != null && pos.index == s.length) n.toDouble() else null
            }
            return if (d == null || d.isNaN() || d.isInfinite()) Parsed.Invalid else Parsed.Value(d)
        }

        /** [v] as text for the input field, in [locale]: no grouping, up to 4 decimals. */
        @JvmStatic
        fun format(v: Double, locale: Locale): String =
            NumberFormat.getNumberInstance(locale).apply {
                isGroupingUsed = false
                maximumFractionDigits = 4
            }.format(v)
    }
}
