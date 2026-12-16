package nl.hnogames.domoticz.ui.energy

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** What a week card counts in. Graph data of a counter is in kWh or m3 (water: m3 too); [LITER] is m3 times 1000. */
enum class WeekUnit { KWH, M3, LITER }

/** One day of a week card; [value] (in the card's unit) and [text] are null when the server had nothing for that day. */
data class WeekBarItem(val label: String, val value: Float?, val text: String?)

/** The last 7 days of a week card and the total of the days that have a value, formatted. */
data class WeekData(val items: List<WeekBarItem>, val total: String)

/** What the week graph of one meter is at the moment. */
sealed interface WeekFetch {
    data object Loading : WeekFetch

    /** Empty, failed or paused: the card is left out. */
    data object Unavailable : WeekFetch

    data class Rows(val bars: List<DayBar>) : WeekFetch
}

/** The pure part of the week cards: graph rows ([EnergyChartMath.weekBars]) to the 7 bars of a card. */
object EnergyWeek {
    const val DAYS = 7
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    /**
     * The 7 days ending with the newest of [bars], oldest first; a day without a (finite, non-negative) value is an
     * item without value. Null when no day has a value. Only the usage of a [DayBar] is used.
     */
    @JvmStatic
    fun data(bars: List<DayBar>, unit: WeekUnit, format: EnergyFormat, locale: Locale): WeekData? {
        val newest = bars.maxOfOrNull { it.t } ?: return null
        val byDay = HashMap<Long, Float>()
        for (b in bars) {
            val v = b.usageKwh ?: continue
            if (v.isFinite() && v >= 0f) byDay[b.t] = v
        }
        if (byDay.isEmpty()) return null
        val labelFormat = SimpleDateFormat("EEE", locale).apply { timeZone = TimeZone.getTimeZone("UTC") }
        var sum = 0.0
        var any = false
        val items = (DAYS - 1 downTo 0).map { back ->
            val t = newest - back * DAY_MS
            val v = byDay[t]
            if (v != null) { sum += v; any = true }
            WeekBarItem(
                label = labelFormat.format(java.util.Date(t)),
                value = v,
                text = v?.let { text(it.toDouble(), unit, format) },
            )
        }
        if (!any) return null
        return WeekData(items, text(sum, unit, format))
    }

    private fun text(v: Double, unit: WeekUnit, format: EnergyFormat): String = when (unit) {
        WeekUnit.KWH -> format.kwh(v)
        WeekUnit.M3 -> format.water(Quantity(v, EnergyUnit.M3))
        WeekUnit.LITER -> format.water(EnergyUnits.liters(Quantity(v, EnergyUnit.M3), true))
    }

    /** Sets the data of every [EnergyCard.Week] from [fetch] (by device id); a card without usable data is dropped, one still loading is kept bare. */
    @JvmStatic
    fun apply(cards: List<EnergyCard>, fetch: (Int) -> WeekFetch, format: EnergyFormat, locale: Locale): List<EnergyCard> =
        cards.mapNotNull { card ->
            if (card !is EnergyCard.Week) return@mapNotNull card
            when (val f = fetch(card.idx)) {
                WeekFetch.Loading -> card.copy(data = null)
                WeekFetch.Unavailable -> null
                is WeekFetch.Rows -> data(f.bars, card.unit, format, locale)?.let { card.copy(data = it) }
            }
        }
}

/** A bar of [EnergyWeekBarsView] in pixels. */
data class BarRect(val index: Int, val left: Float, val top: Float, val right: Float, val bottom: Float)

object EnergyWeekBarsMath {
    /**
     * The bars of [values] (null, NaN, infinite and negative values draw nothing) in the plot [left]..[right] x
     * [top]..[bottom], one slot per value, a bar [barFraction] of its slot wide; the tallest bar fills the plot height.
     */
    @JvmStatic
    fun bars(values: List<Float?>, left: Float, right: Float, top: Float, bottom: Float, barFraction: Float = 0.6f): List<BarRect> {
        if (values.isEmpty() || !(right > left) || !(bottom > top)) return emptyList()
        val max = values.filterNotNull().filter { it.isFinite() && it >= 0f }.maxOrNull() ?: return emptyList()
        val slot = (right - left) / values.size
        val width = slot * barFraction.coerceIn(0.1f, 1f)
        val out = ArrayList<BarRect>(values.size)
        values.forEachIndexed { i, v ->
            if (v == null || !v.isFinite() || v < 0f) return@forEachIndexed
            val h = if (max <= 0f) 0f else v / max * (bottom - top)
            val cx = left + slot * (i + 0.5f)
            out.add(BarRect(i, cx - width / 2f, bottom - h, cx + width / 2f, bottom))
        }
        return out
    }
}
