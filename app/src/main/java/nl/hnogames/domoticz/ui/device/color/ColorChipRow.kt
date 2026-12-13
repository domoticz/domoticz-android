package nl.hnogames.domoticz.ui.device.color

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R

/**
 * A row of colour dots (32dp in 48dp touch targets) filled into [container], a horizontal LinearLayout inside a
 * scroll view. It knows nothing of the sheet: the caller gives the values, the current one (its dot gets the checked
 * ring) and what a tap does.
 */
class ColorChipRow(private val container: LinearLayout) {
    /** [onMore], when given, adds a trailing "+" chip. */
    fun bind(values: List<ColorValue>, current: ColorValue?, onMore: (() -> Unit)? = null, onTap: (ColorValue) -> Unit) {
        container.removeAllViews()
        val inflater = LayoutInflater.from(container.context)
        val checked = checkedIndex(values, current)
        values.forEachIndexed { i, value ->
            val chip = inflater.inflate(R.layout.item_color_chip, container, false)
            chip.findViewById<ImageView>(R.id.color_chip_dot).setImageDrawable(dot(chip, swatchColor(value), i == checked))
            chip.contentDescription = container.context.getString(R.string.color_chip_apply, container.context.getString(ColorNames.of(value)))
            chip.isSelected = i == checked
            asButton(chip)
            chip.setOnClickListener { onTap(value) }
            container.addView(chip)
        }
        if (onMore != null) {
            val more = inflater.inflate(R.layout.item_color_chip, container, false)
            more.findViewById<ImageView>(R.id.color_chip_dot).apply {
                setImageResource(R.drawable.add_24px)
                scaleType = ImageView.ScaleType.CENTER
                background = dot(more, null)
            }
            more.contentDescription = container.context.getString(R.string.color_choose_other)
            asButton(more)
            more.setOnClickListener { onMore() }
            container.addView(more)
        }
    }

    companion object {
        /** Announces [view] as a button to TalkBack. */
        fun asButton(view: View) {
            ViewCompat.setAccessibilityDelegate(view, object : androidx.core.view.AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = android.widget.Button::class.java.name
                }
            })
        }

        private const val OPAQUE = 0xFF000000.toInt()

        /** The index of the first of [values] that is the [current] colour (as the recents count it), or -1. */
        fun checkedIndex(values: List<ColorValue>, current: ColorValue?): Int =
            if (current == null) -1 else values.indexOfFirst { RecentColors.matches(it, current) }

        /** The opaque colour that shows [value]: the colour itself, or the point of the kelvin track. */
        fun swatchColor(value: ColorValue): Int = when (value) {
            is ColorValue.Rgb -> value.argb or OPAQUE
            is ColorValue.Kelvin -> KelvinColors.at(value.value)
        }

        /**
         * An oval of [argb] (null: an empty one) with a thin outline. When [checked] the colour is inset and a ring of the
         * primary colour runs round it with a gap, so the ring shows even for a colour close to the primary one.
         */
        fun dot(view: View, argb: Int?, checked: Boolean = false): Drawable {
            val density = view.resources.displayMetrics.density
            val fill = argb ?: MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY)
            val outline = MaterialColors.getColor(view, com.google.android.material.R.attr.colorOutline, Color.GRAY)
            fun oval(stroke: Int, strokeColor: Int, color: Int?) = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(stroke, strokeColor)
                if (color != null) setColor(color)
            }
            if (!checked) return oval(density.toInt().coerceAtLeast(1), outline, fill)
            val ring = oval((2 * density).toInt(), MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary, Color.GRAY), null)
            val inner = oval(density.toInt().coerceAtLeast(1), outline, fill)
            return LayerDrawable(arrayOf(ring, inner)).apply { setLayerInset(1, (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt()) }
        }
    }
}
