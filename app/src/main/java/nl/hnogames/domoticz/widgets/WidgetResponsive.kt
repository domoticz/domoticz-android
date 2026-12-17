package nl.hnogames.domoticz.widgets

/** The size classes a widget is laid out for; [WidgetResponsive] maps the space the launcher gives to one of them. */
enum class WidgetBucket { SMALL, NARROW, ROW, WIDE, SQUARE, TALL, PANEL, LARGE, XL }

/**
 * The size map of the responsive widget (`RemoteViews(Map<SizeF, RemoteViews>)` on Android 12+, and the portrait and
 * landscape pair `RemoteViews(landscape, portrait)` on Android 8-11): the launcher picks the entry that suits the
 * space it has. Pure, so the sizes and what they map to are unit tested; [WidgetRenderer] turns the entries into
 * SizeF and the bucket layouts.
 */
object WidgetResponsive {
    /** The smallest space (dp) a [bucket] is meant for. */
    data class Entry(val bucket: WidgetBucket, val widthDp: Float, val heightDp: Float)

    /** The launcher treats an entry as fitting when it is at most this much (dp) larger than the space. */
    const val FIT_TOLERANCE_DP = 0.5f

    /**
     * A full grid of width classes {40, 100, 230} and height classes {40, 100, 270, 380}: one entry per bucket.
     * The second height class is 100 so that a default 2x2 (widget_info: 110x110) and the typical 2-row cell (100dp
     * and more) reach SQUARE, NARROW or PANEL, while a 1-row cell (about 50-90dp) stays on SMALL, ROW or WIDE. Keep
     * 110, the default size, off every class: it has to fall inside a class, not on its edge.
     */
    private val entries = listOf(
        Entry(WidgetBucket.SMALL, 40f, 40f),
        Entry(WidgetBucket.NARROW, 40f, 100f),
        Entry(WidgetBucket.ROW, 100f, 40f),
        Entry(WidgetBucket.WIDE, 230f, 40f),
        Entry(WidgetBucket.SQUARE, 100f, 100f),
        Entry(WidgetBucket.TALL, 100f, 270f),
        Entry(WidgetBucket.PANEL, 230f, 100f),
        Entry(WidgetBucket.LARGE, 230f, 270f),
        Entry(WidgetBucket.XL, 230f, 380f)
    )

    private val smallest = entries.first()

    @JvmStatic
    fun entries(): List<Entry> = entries

    /**
     * The entry the launcher uses for the space [widthDp] x [heightDp]: of the entries that fit (within
     * [FIT_TOLERANCE_DP]) the one closest to the space by squared distance, or the smallest entry when none fits.
     */
    @JvmStatic
    fun entryFor(widthDp: Float, heightDp: Float): Entry =
        entries.filter { it.widthDp <= widthDp + FIT_TOLERANCE_DP && it.heightDp <= heightDp + FIT_TOLERANCE_DP }
            .minByOrNull {
                val dw = widthDp - it.widthDp
                val dh = heightDp - it.heightDp
                dw * dw + dh * dh
            } ?: smallest
}
