package nl.hnogames.domoticz.ui.device.card.controls

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import android.content.res.ColorStateList
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceColors
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/** The colour of a colour lamp as a 28dp dot inside a 48dp touch target; a tap opens the colour picker. */
object ColorSwatchBinder : ControlBinder<DeviceControl.ColorSwatch> {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_device_control_color, parent, false)

    override fun bind(view: View, control: DeviceControl.ColorSwatch, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit) {
        view.setOnClickListener(null)
        val swatch = view.findViewById<ImageView>(R.id.dz_color_swatch)
        val context = view.context
        val color = control.color
        val dot = GradientDrawable().apply { shape = GradientDrawable.OVAL }
        if (color != null) {
            // the lamp colour itself, outlined in the colour the card uses for text on that lamp colour
            dot.setColor(color or OPAQUE)
            dot.setStroke((STROKE_DP * context.resources.displayMetrics.density).toInt(), DeviceColors.forRgb(context, color).onContainer)
            swatch.setImageDrawable(null)
        } else {
            // white or colour temperature: no colour to show, so a palette glyph on a neutral dot
            dot.setColor(MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurfaceContainerHighest))
            swatch.setImageDrawable(ContextCompat.getDrawable(context, nl.hnogames.domoticzapi.R.drawable.dz_palette))
            ImageViewCompat.setImageTintList(
                swatch, ColorStateList.valueOf(MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurfaceVariant))
            )
        }
        swatch.background = dot
        view.setOnClickListener { send(control, 0) }
    }

    private const val OPAQUE = 0xFF000000.toInt()
    private const val STROKE_DP = 1.5f
}
