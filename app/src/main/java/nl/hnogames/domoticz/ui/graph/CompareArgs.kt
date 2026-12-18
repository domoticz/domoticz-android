package nl.hnogames.domoticz.ui.graph

import android.os.Bundle

/**
 * The extras of GraphActivity in compare mode: MODE=compare, IDXS (the device idxs, an int array; may be missing: the picker
 * opens first), TYPE (the graph sensor, "temp" by default) and RANGE (day, week, ...). Anything malformed gives an empty selection.
 */
class CompareArgs(val idxs: List<Int>, val type: String, val range: String) {
    companion object {
        const val EXTRA_MODE = "MODE"
        const val EXTRA_IDXS = "IDXS"
        const val MODE_COMPARE = "compare"

        /** The idxs in [raw]: only above 0, each once, first [PaletteSlots.MAX_COMPARE]. */
        @JvmStatic
        fun clean(raw: IntArray?): List<Int> = (raw ?: IntArray(0)).filter { it > 0 }.distinct().take(PaletteSlots.MAX_COMPARE)

        @JvmStatic
        fun parse(mode: String?, idxs: IntArray?, type: String?, range: String?): CompareArgs = CompareArgs(
            if (mode == MODE_COMPARE) clean(idxs) else emptyList(),
            type?.takeIf { it.isNotBlank() } ?: "temp",
            range?.takeIf { it.isNotBlank() } ?: "day"
        )

        @JvmStatic
        fun isCompare(extras: Bundle?): Boolean = extras?.getString(EXTRA_MODE) == MODE_COMPARE

        @JvmStatic
        fun from(extras: Bundle?): CompareArgs =
            parse(extras?.getString(EXTRA_MODE), extras?.getIntArray(EXTRA_IDXS), extras?.getString("TYPE"), extras?.getString("RANGE"))
    }
}
