package nl.hnogames.domoticz.ui.device.color

import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.slider.Slider
import nl.hnogames.domoticz.R

/** What the sheets on `sheet_color_light` share. */

/** The gradient behind the transparent kelvin track: inset by the side padding of the slider, mirrored in RTL. */
internal fun setUpKelvinTrack(root: View, slider: Slider) {
    val track = root.findViewById<View>(R.id.color_kelvin_track)
    // the view's own direction is not resolved yet in onViewCreated; the configuration's is
    val rtl = root.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    val stops = intArrayOf(0, 25, 50, 75, 100).map { KelvinColors.at(it) }.toIntArray()
    track.background = GradientDrawable(
        if (rtl) GradientDrawable.Orientation.RIGHT_LEFT else GradientDrawable.Orientation.LEFT_RIGHT, stops
    ).apply { cornerRadius = 8f * root.resources.displayMetrics.density }
    slider.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        val pad = slider.trackSidePadding
        val lp = track.layoutParams as ViewGroup.MarginLayoutParams
        if (lp.marginStart != pad || lp.marginEnd != pad) {
            lp.marginStart = pad
            lp.marginEnd = pad
            track.layoutParams = lp
        }
    }
}

/**
 * The sheet drags, and so does the scroll view in it, on every vertical move: a drag on the palette moved the sheet
 * and the palette got ACTION_CANCEL, so the selection stopped following the finger. While a finger is on the
 * palette or the slider the sheet is not draggable and the parents do not intercept; the handle still drags.
 * The end of a touch on anything but a slider is told to [onRelease].
 */
@SuppressLint("ClickableViewAccessibility")
internal fun keepTouches(target: View, behavior: () -> BottomSheetBehavior<*>?, onRelease: () -> Unit = {}) {
    target.setOnTouchListener { v, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.parent?.requestDisallowInterceptTouchEvent(true)
                behavior()?.isDraggable = false
            }
            MotionEvent.ACTION_UP -> {
                behavior()?.isDraggable = true
                // after the view took the event, so its last position is the chosen colour
                // the slider releases from its own touch listener
                if (v !is Slider) v.post { onRelease() }
            }
            MotionEvent.ACTION_CANCEL -> behavior()?.isDraggable = true
        }
        false
    }
}

/**
 * The colour of the header: the dot and its name (a kelvin value shows the colour of its track). [text] makes the line
 * from the name.
 */
internal fun showColorHeader(root: View, value: ColorValue?, text: (String) -> String) {
    val context = root.context
    val dot = ColorChipRow.dot(root, value?.let { ColorChipRow.swatchColor(it) })
    root.findViewById<ImageView>(R.id.color_swatch).setImageDrawable(dot)
    val name = context.getString(if (value == null) R.string.color_unknown else ColorNames.of(value))
    val line = text(name)
    root.findViewById<TextView>(R.id.color_current).text = line
    root.findViewById<ImageView>(R.id.color_swatch).contentDescription = line
}
