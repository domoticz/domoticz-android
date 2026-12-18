package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.CustomRange
import java.time.LocalDate

/** Texts of the graph screen that need no Android types. */
object GraphLabels {
    /**
     * The names to use instead of the built-in series names: the device [title] names the counter series when it is the only
     * series (as the old graph did); otherwise none.
     */
    @JvmStatic
    fun names(series: List<ChartSeries>, title: String?): Map<String, String> {
        val t = title?.trim().orEmpty()
        val only = series.singleOrNull() ?: return emptyMap()
        return if (t.isNotEmpty() && only.id == SeriesMapper.COUNTER) mapOf(only.id to t) else emptyMap()
    }

    /** The short text of the custom period [text] ("YYYY-MM-DDTYYYY-MM-DD"), a day formatted by [format]: "a – b", or just "a" for one day; null when [text] is not a period. */
    @JvmStatic
    fun period(text: String?, format: (LocalDate) -> String): String? {
        val (from, to) = CustomRange.parse(text) ?: return null
        return if (from == to) format(from) else "${format(from)} – ${format(to)}"
    }
}
