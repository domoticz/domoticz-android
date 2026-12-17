package nl.hnogames.domoticz.widgets

/**
 * The buttons a bucket shows besides the icon tile, which is always the toggle (or opens the app). There is no
 * toggle button: only the blind buttons, the full row on the larger buckets and open / close on the wide strip.
 */
enum class WidgetControls {
    /** No button. */
    NONE,

    /** Open, stop and close buttons. */
    BLIND_ROW,

    /** Compact open and close buttons, no stop: the one-row wide strip. */
    BLIND_OPEN_CLOSE
}

/** Where a bucket shows the stale / offline / command notice. */
enum class WidgetNoticeMode {
    /** A small dot; no room for a line (the strips and the narrow buckets). */
    DOT,

    /** A text line of its own, next to the extras. */
    LINE
}

/**
 * What a bucket shows. The notice and the extras are separate: the notice never replaces the extras.
 * [extrasMaxLines] is how many extras fit in all; [extrasStacked] puts each on a line of its own instead of one
 * " • " joined text; [extrasColumns] (1 or 2) is how many columns the stacked extras are spread over.
 */
data class WidgetSpec(
    val notice: WidgetNoticeMode,
    val extrasMaxLines: Int,
    val extrasStacked: Boolean,
    val extrasColumns: Int,
    val showLastUpdate: Boolean,
    val showLevelBar: Boolean,
    val controls: WidgetControls
) {
    /** The full blind row: open, stop and close. */
    val showBlindRow: Boolean get() = controls == WidgetControls.BLIND_ROW

    /** The compact blind buttons: open and close only. */
    val showBlindOpenClose: Boolean get() = controls == WidgetControls.BLIND_OPEN_CLOSE
}

/** Which texts a layout draws in the strong colour (onSurface); the others use onSurfaceVariant. */
data class WidgetEmphasis(val title: Boolean, val status: Boolean)

/** What each [WidgetBucket] shows. Pure, so the per-bucket decisions are unit tested. */
object WidgetLayoutSpec {
    /** Stands for "all of them". */
    const val ALL_EXTRAS = Int.MAX_VALUE

    /**
     * The spec of [bucket] for a device of [kind]. [needsApp]: the device is protected and has no stored passcode, so
     * nothing can be sent from the widget. [levelPercent] is [WidgetContent.levelPercent]. [hasNotice]: a notice line
     * is shown (a bucket with [WidgetNoticeMode.LINE]); SQUARE has no height for it next to the extras, so there the
     * notice wins and the extras are dropped.
     */
    @JvmStatic
    @JvmOverloads
    fun spec(
        bucket: WidgetBucket,
        kind: WidgetButtonKind,
        needsApp: Boolean,
        levelPercent: Int? = null,
        hasNotice: Boolean = false
    ): WidgetSpec {
        val notice = when (bucket) {
            WidgetBucket.SMALL, WidgetBucket.NARROW, WidgetBucket.ROW, WidgetBucket.WIDE -> WidgetNoticeMode.DOT
            else -> WidgetNoticeMode.LINE
        }
        val blindRow = when (bucket) {
            WidgetBucket.TALL, WidgetBucket.PANEL, WidgetBucket.LARGE, WidgetBucket.XL ->
                kind == WidgetButtonKind.BLIND_STOP && !needsApp
            else -> false
        }
        val blindOpenClose = bucket == WidgetBucket.WIDE && kind == WidgetButtonKind.BLIND_STOP && !needsApp
        val levelBar = when (bucket) {
            WidgetBucket.SMALL, WidgetBucket.ROW, WidgetBucket.WIDE -> false
            else -> levelPercent != null
        }
        return WidgetSpec(
            notice = notice,
            extrasMaxLines = when (bucket) {
                WidgetBucket.SMALL, WidgetBucket.ROW -> 0
                // one line: at 40dp wide a longer one is cut anyway, and the height is for the value
                WidgetBucket.NARROW -> 1
                // one line: a strip has 32dp of height for the name, the value and these
                WidgetBucket.WIDE -> 1
                WidgetBucket.SQUARE -> if (hasNotice) 0 else 1
                WidgetBucket.TALL -> 4
                // the right column of PANEL shares its height with the blind row: two lines, so none is cut in half
                WidgetBucket.PANEL -> if (blindRow) 2 else 4
                WidgetBucket.LARGE -> 6
                WidgetBucket.XL -> ALL_EXTRAS
            },
            extrasStacked = bucket != WidgetBucket.SQUARE,
            extrasColumns = if (bucket == WidgetBucket.LARGE || bucket == WidgetBucket.XL) 2 else 1,
            showLastUpdate = when (bucket) {
                WidgetBucket.SMALL, WidgetBucket.NARROW, WidgetBucket.ROW, WidgetBucket.WIDE -> false
                else -> true
            },
            showLevelBar = levelBar,
            controls = when {
                blindRow -> WidgetControls.BLIND_ROW
                blindOpenClose -> WidgetControls.BLIND_OPEN_CLOSE
                else -> WidgetControls.NONE
            }
        )
    }

    /**
     * The first [max] of [extras] spread over [columns] (1 or 2) columns, filling the first column first: with an
     * odd count the first column gets the extra one. Always [columns] lists; empty ones when there are no extras.
     */
    @JvmStatic
    fun splitColumns(extras: List<String>, max: Int, columns: Int): List<List<String>> {
        val shown = extras.take(max.coerceAtLeast(0))
        if (columns <= 1) return listOf(shown)
        val firstSize = (shown.size + 1) / 2
        return listOf(shown.take(firstSize), shown.drop(firstSize))
    }

    /**
     * The value is always in the strong colour; the name is too from the square bucket up and in the row and wide
     * buckets, and the secondary colour in the small and narrow buckets, where it is a caption of the value.
     */
    @JvmStatic
    fun emphasis(bucket: WidgetBucket): WidgetEmphasis = when (bucket) {
        WidgetBucket.SMALL, WidgetBucket.NARROW -> WidgetEmphasis(title = false, status = true)
        else -> WidgetEmphasis(title = true, status = true)
    }
}
