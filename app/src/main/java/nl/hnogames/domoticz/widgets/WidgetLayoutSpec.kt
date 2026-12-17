package nl.hnogames.domoticz.widgets

/**
 * The buttons a bucket shows besides the icon tile, which is always the toggle (or opens the app). There is no
 * toggle or stop button: only the blind row, on the largest bucket.
 */
enum class WidgetControls {
    /** No button. */
    NONE,

    /** Open, stop and close buttons. */
    BLIND_ROW
}

/** Where a bucket shows the stale / offline / command notice. */
enum class WidgetNoticeMode {
    /** A small dot; no room for a line. */
    DOT,

    /** A text line of its own, next to the extras. */
    LINE
}

/**
 * What a bucket shows. The notice and the extras are separate: the notice never replaces the extras.
 * [extrasMaxLines] is how many extras fit; [extrasStacked] puts each on a line of its own (end-aligned column in
 * the wide bucket) instead of one wrapped text.
 */
data class WidgetSpec(
    val notice: WidgetNoticeMode,
    val extrasMaxLines: Int,
    val extrasStacked: Boolean,
    val showLastUpdate: Boolean,
    val showLevelBar: Boolean,
    val controls: WidgetControls
) {
    val showBlindRow: Boolean get() = controls == WidgetControls.BLIND_ROW
}

/** Which texts a layout draws in the strong colour (onSurface); the others use onSurfaceVariant. */
data class WidgetEmphasis(val title: Boolean, val status: Boolean)

/** What each [WidgetBucket] shows. Pure, so the per-bucket decisions are unit tested. */
object WidgetLayoutSpec {
    /** Stands for "all of them". */
    const val ALL_EXTRAS = Int.MAX_VALUE

    /**
     * The spec of [bucket] for a device of [kind]. [needsApp]: the device is protected and has no stored passcode, so
     * nothing can be sent from the widget. [levelPercent] is [WidgetContent.levelPercent].
     */
    @JvmStatic
    @JvmOverloads
    fun spec(bucket: WidgetBucket, kind: WidgetButtonKind, needsApp: Boolean, levelPercent: Int? = null): WidgetSpec {
        val notice = when (bucket) {
            WidgetBucket.SMALL, WidgetBucket.ROW -> WidgetNoticeMode.DOT
            else -> WidgetNoticeMode.LINE
        }
        val blindRow = (bucket == WidgetBucket.LARGE || bucket == WidgetBucket.PANEL || bucket == WidgetBucket.XL) && kind == WidgetButtonKind.BLIND_STOP && !needsApp
        return WidgetSpec(
            notice = notice,
            extrasMaxLines = when (bucket) {
                WidgetBucket.SMALL, WidgetBucket.ROW -> 0
                WidgetBucket.WIDE -> 3
                WidgetBucket.TALL, WidgetBucket.NARROW -> ALL_EXTRAS
                WidgetBucket.SQUARE -> 2
                WidgetBucket.LARGE, WidgetBucket.PANEL, WidgetBucket.XL -> 4
            },
            extrasStacked = bucket != WidgetBucket.SQUARE && bucket != WidgetBucket.SMALL && bucket != WidgetBucket.ROW,
            showLastUpdate = bucket != WidgetBucket.SMALL && bucket != WidgetBucket.ROW &&
                bucket != WidgetBucket.WIDE && bucket != WidgetBucket.SQUARE,
            showLevelBar = (bucket == WidgetBucket.LARGE || bucket == WidgetBucket.PANEL || bucket == WidgetBucket.XL) && levelPercent != null,
            controls = if (blindRow) WidgetControls.BLIND_ROW else WidgetControls.NONE
        )
    }

    /**
     * The layouts put the value first in the small, tall, square and large buckets (the name is the secondary line
     * there), and the name first in the row and wide buckets.
     */
    @JvmStatic
    fun emphasis(bucket: WidgetBucket): WidgetEmphasis = when (bucket) {
        WidgetBucket.SMALL, WidgetBucket.TALL, WidgetBucket.NARROW -> WidgetEmphasis(title = false, status = true)
        WidgetBucket.ROW, WidgetBucket.WIDE -> WidgetEmphasis(title = true, status = false)
        WidgetBucket.SQUARE, WidgetBucket.LARGE, WidgetBucket.PANEL, WidgetBucket.XL -> WidgetEmphasis(title = true, status = true)
    }
}
