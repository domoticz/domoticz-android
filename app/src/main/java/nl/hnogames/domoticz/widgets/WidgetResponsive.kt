package nl.hnogames.domoticz.widgets

/**
 * The size map of the responsive widget (Android 12+, `RemoteViews(Map<SizeF, RemoteViews>)`): the launcher picks the
 * entry that fits the space it has. Pure, so the sizes and what they map to are unit tested; [WidgetRenderer] turns
 * the entries into SizeF and the bucket layouts. Android 8-11 keeps the [WidgetSizing] picker.
 */
object WidgetResponsive {
    /** The smallest space (dp) a [layout] is meant for. */
    data class Entry(val layout: WidgetSizing.Layout, val widthDp: Float, val heightDp: Float)

    private val entries = listOf(
        Entry(WidgetSizing.Layout.TINY, 40f, 40f),
        Entry(WidgetSizing.Layout.COMPACT, 110f, 40f),
        Entry(WidgetSizing.Layout.STANDARD, 200f, 72f),
        Entry(WidgetSizing.Layout.MEDIUM, 110f, 110f),
        // vertical: narrow (1x2 and up) and wider (2x3 and up)
        Entry(WidgetSizing.Layout.DETAILED, 40f, 130f),
        Entry(WidgetSizing.Layout.DETAILED, 140f, 160f)
    )

    @JvmStatic
    fun entries(): List<Entry> = entries

    /**
     * The entry the launcher uses for the space [widthDp] x [heightDp]: the largest one that fits, or the smallest
     * when none does.
     */
    @JvmStatic
    fun entryFor(widthDp: Float, heightDp: Float): Entry =
        entries.filter { it.widthDp <= widthDp && it.heightDp <= heightDp }.maxByOrNull { it.widthDp * it.heightDp }
            ?: entries.minByOrNull { it.widthDp * it.heightDp }!!
}
