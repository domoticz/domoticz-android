package nl.hnogames.domoticz.widgets

/** The size classes a widget is laid out for; [WidgetResponsive] maps the space the launcher gives to one of them. */
enum class WidgetBucket { SMALL, ROW, WIDE, TALL, SQUARE, LARGE }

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

    private val entries = listOf(
        Entry(WidgetBucket.SMALL, 40f, 40f),
        Entry(WidgetBucket.ROW, 110f, 40f),
        Entry(WidgetBucket.WIDE, 200f, 40f),
        Entry(WidgetBucket.TALL, 40f, 130f),
        Entry(WidgetBucket.TALL, 110f, 220f),
        Entry(WidgetBucket.SQUARE, 110f, 110f),
        Entry(WidgetBucket.LARGE, 180f, 180f)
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
