package nl.hnogames.domoticz.ui.device.range

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.skydoves.colorpickerview.ColorPickerView
import com.skydoves.colorpickerview.listeners.ColorListener
import nl.hnogames.domoticz.R

/** The colour choice of the range editor: the wheel, a few presets and a hex field, in an alert dialog. */
object RangeColorPicker {
    /** The presets, the default colour of a range first. */
    val PRESETS: List<Int> = listOf(0xFF66BB6A, 0xFFFFD54F, 0xFFFF9800, 0xFFF44336, 0xFF2196F3, 0xFF673AB7, 0xFF9E9E9E).map { it.toInt() }

    /** `#rrggbb` of [argb]. */
    fun hex(argb: Int): String = String.format("#%06x", argb and 0xFFFFFF)

    /** Shows the dialog on [initial]; [onPicked] gets the opaque colour when the user confirms. */
    fun show(context: Context, initial: Int, onPicked: (Int) -> Unit) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_range_color, null, false)
        val picker = view.findViewById<ColorPickerView>(R.id.range_color_picker)
        val preview = view.findViewById<MaterialCardView>(R.id.range_color_preview)
        val hexLayout = view.findViewById<TextInputLayout>(R.id.range_color_hex_layout)
        val hexField = view.findViewById<TextInputEditText>(R.id.range_color_hex)
        var chosen = initial or (0xFF shl 24)
        var updating = false

        fun showChosen(fromHex: Boolean, fromPicker: Boolean) {
            preview.setCardBackgroundColor(chosen)
            updating = true
            if (!fromHex) {
                hexField.setText(hex(chosen))
                hexLayout.error = null
            }
            updating = false
            if (!fromPicker) runCatching { picker.selectByHsvColor(chosen) }
        }
        picker.setColorListener(ColorListener { color, fromUser ->
            if (fromUser) {
                chosen = color or (0xFF shl 24)
                showChosen(fromHex = false, fromPicker = true)
            }
        })
        hexField.doAfterTextChanged { text ->
            if (updating) return@doAfterTextChanged
            val parsed = RangeBars.parseHex(text?.toString())
            if (parsed == null) {
                hexLayout.error = context.getString(R.string.range_editor_hex_invalid)
            } else {
                hexLayout.error = null
                chosen = parsed
                showChosen(fromHex = true, fromPicker = false)
            }
        }
        presets(context, view.findViewById(R.id.range_color_presets)) { argb ->
            chosen = argb
            showChosen(fromHex = false, fromPicker = false)
        }
        showChosen(fromHex = false, fromPicker = true)
        // the wheel is placed after layout: select the start colour once it has a size
        picker.post { runCatching { picker.selectByHsvColor(chosen) } }

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.range_editor_pick_title)
            .setView(view)
            .setPositiveButton(R.string.ok) { _, _ ->
                // a half typed hex keeps the last good colour
                onPicked(chosen)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun presets(context: Context, row: LinearLayout, onPick: (Int) -> Unit) {
        val density = context.resources.displayMetrics.density
        val size = (40 * density).toInt()
        val gap = (8 * density).toInt()
        for (argb in PRESETS) {
            val dot = View(context)
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(argb)
                setStroke(density.toInt().coerceAtLeast(1), com.google.android.material.color.MaterialColors.getColor(row, com.google.android.material.R.attr.colorOutline))
            }
            dot.contentDescription = context.getString(R.string.range_editor_preset, hex(argb))
            dot.isClickable = true
            dot.isFocusable = true
            dot.setOnClickListener { onPick(argb) }
            row.addView(dot, LinearLayout.LayoutParams(size, size).apply { marginEnd = gap })
        }
    }
}
