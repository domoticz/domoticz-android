package nl.hnogames.domoticz.ui.dialog

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.color.MaterialColors

/**
 * The rows of the device picker: name, then "idx | type". Shared by the single and the multi picker; with [checkable] each row starts with
 * a checkbox that shows [isChecked] (the row itself handles the tap, the box is not clickable).
 */
class DevicePickerRowAdapter(
    private val ctx: Context,
    private val checkable: Boolean,
    private val isChecked: (DevicePickerRow) -> Boolean = { false },
) : BaseAdapter() {
    var shown: List<DevicePickerRow> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    private class Holder(val name: TextView, val detail: TextView, val check: MaterialCheckBox?)

    private val density = ctx.resources.displayMetrics.density
    private val subtle = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)
    private val primary = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurface, 0)

    override fun getCount() = shown.size
    override fun getItem(position: Int) = shown[position]
    override fun getItemId(position: Int) = shown[position].pos.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = convertView ?: createRow()
        val holder = row.tag as Holder
        val item = shown[position]
        holder.name.text = item.name
        holder.detail.text = if (item.type.isEmpty()) "${item.idx}" else "${item.idx} | ${item.type}"
        holder.check?.isChecked = isChecked(item)
        return row
    }

    private fun createRow(): View {
        val pad = (24 * density).toInt()
        val vPad = (10 * density).toInt()
        val name = TextView(ctx).apply {
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
            setTextColor(primary)
        }
        val detail = TextView(ctx).apply {
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(subtle)
        }
        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(name)
            addView(detail)
        }
        if (!checkable) {
            texts.setPadding(pad, vPad, pad, vPad)
            texts.tag = Holder(name, detail, null)
            return texts
        }
        val check = MaterialCheckBox(ctx).apply {
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((12 * density).toInt(), vPad, pad, vPad)
            addView(check)
            addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            tag = Holder(name, detail, check)
        }
    }
}
