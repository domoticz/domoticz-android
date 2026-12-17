package nl.hnogames.domoticz.widgets

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import nl.hnogames.domoticz.R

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

/** The drawables and colours of one state; the icon tile is tinted when the device is on. */
enum class WidgetTone(
    @DrawableRes val container: Int,
    @ColorRes val iconColor: Int
) {
    ON(R.drawable.widget_icon_background_on, R.color.widget_on_primary_container),
    OFF(R.drawable.widget_icon_background, R.color.widget_on_surface_variant);

    companion object {
        @JvmStatic
        fun of(isOn: Boolean): WidgetTone = if (isOn) ON else OFF
    }
}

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
        val blindRow = bucket == WidgetBucket.LARGE && kind == WidgetButtonKind.BLIND_STOP && !needsApp
        return WidgetSpec(
            notice = notice,
            extrasMaxLines = when (bucket) {
                WidgetBucket.SMALL, WidgetBucket.ROW -> 0
                WidgetBucket.WIDE -> 3
                WidgetBucket.TALL -> ALL_EXTRAS
                WidgetBucket.SQUARE -> 2
                WidgetBucket.LARGE -> 4
            },
            extrasStacked = bucket == WidgetBucket.WIDE || bucket == WidgetBucket.TALL,
            showLastUpdate = bucket == WidgetBucket.TALL || bucket == WidgetBucket.LARGE,
            showLevelBar = bucket == WidgetBucket.LARGE && levelPercent != null,
            controls = if (blindRow) WidgetControls.BLIND_ROW else WidgetControls.NONE
        )
    }
}
