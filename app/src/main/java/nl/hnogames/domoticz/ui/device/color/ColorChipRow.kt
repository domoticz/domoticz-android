package nl.hnogames.domoticz.ui.device.color

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R

/**
 * A row of colour dots (32dp in 48dp touch targets) filled into [container], a horizontal LinearLayout inside a
 * scroll view. It knows nothing of the sheet: the caller gives the values, the current one (its dot gets the checked
 * ring) and what a tap does.
 */
class ColorChipRow(private val container: LinearLayout) {
    fun bind(values: List<ColorValue>, current: ColorValue?, onTap: (ColorValue) -> Unit) {
        container.removeAllViews()
        val inflater = LayoutInflater.from(container.context)
        val checked = checkedIndex(values, current)
        values.forEachIndexed { i, value ->
            val chip = inflater.inflate(R.layout.item_color_chip, container, false)
            chip.findViewById<ImageView>(R.id.color_chip_dot).setImageDrawable(dot(chip, swatchColor(value), i == checked))
            chip.contentDescription = container.context.getString(R.string.color_chip_apply, container.context.getString(ColorNames.of(value)))
            chip.isSelected = i == checked
            chip.setOnClickListener { onTap(value) }
            container.addView(chip)
        }
    }

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()

        /** The index of the first of [values] that is the [current] colour (as the recents count it), or -1. */
        fun checkedIndex(values: List<ColorValue>, current: ColorValue?): Int =
            if (current == null) -1 else values.indexOfFirst { RecentColors.matches(it, current) }

        /** The opaque colour that shows [value]: the colour itself, or the point of the kelvin track. */
        fun swatchColor(value: ColorValue): Int = when (value) {
            is ColorValue.Rgb -> value.argb or OPAQUE
            is ColorValue.Kelvin -> KelvinColors.at(value.value)
        }

        /** An oval of [argb] (null: an empty one) with a thin outline, or a thick ring of the primary colour when [checked]. */
        fun dot(view: View, argb: Int?, checked: Boolean = false): GradientDrawable {
            val density = view.resources.displayMetrics.density
            return GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (checked) setStroke((3 * density).toInt(), MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary, Color.GRAY))
                else setStroke(density.toInt().coerceAtLeast(1), MaterialColors.getColor(view, com.google.android.material.R.attr.colorOutline, Color.GRAY))
                setColor(argb ?: MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY))
            }
        }
    }
}
