package nl.hnogames.domoticz.ui.device.card

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Rect
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.ListPopupWindow
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import nl.hnogames.domoticz.R

/**
 * The overflow menu of a device card: a rounded surface-container popup with an icon and a label per row.
 * A [ListPopupWindow] rather than a PopupMenu because PopupMenu only shows icons from API 29 (minSdk is 26) and
 * its look cannot be set up per menu. Colours come from the theme of the anchor, so every theme and Dynamic
 * Color get a matching popup, and no global popup style changes.
 */
object DeviceMenuPopup {
    fun interface Listener {
        fun onPick(item: DeviceMenuItem)
    }

    @JvmStatic
    fun show(anchor: View, rows: List<MenuRow>, listener: Listener) {
        val context = anchor.context
        val popupRows = rows.map { PopupRow(context.getString(it.label), it.icon, it.highlighted) }
        showRows(anchor, popupRows) { position -> listener.onPick(rows[position].item) }
    }

    /**
     * A list of choices in the same popup, without icons; the entry at [selectedIndex] (when not null) is tinted with
     * the primary colour. [onPick] gets the position of the chosen entry.
     */
    @JvmStatic
    fun showOptions(anchor: View, labels: List<CharSequence>, selectedIndex: Int?, onPick: (Int) -> Unit) {
        showRows(anchor, labels.mapIndexed { i, label -> PopupRow(label, 0, i == selectedIndex) }, onPick)
    }

    /** A row of the popup; [icon] 0 means none. */
    private class PopupRow(val label: CharSequence, @DrawableRes val icon: Int, val highlighted: Boolean)

    private fun showRows(anchor: View, rows: List<PopupRow>, onPick: (Int) -> Unit) {
        val context = anchor.context
        val res = context.resources
        val density = res.displayMetrics.density
        val edge = res.getDimensionPixelSize(R.dimen.device_menu_edge_padding)
        val popup = ListPopupWindow(context)
        val adapter = RowAdapter(context, rows)
        popup.setAdapter(adapter)
        popup.anchorView = anchor
        popup.isModal = true
        popup.setDropDownGravity(Gravity.END)
        popup.width = adapter.contentWidth().coerceIn((MIN_WIDTH_DP * density).toInt(), (MAX_WIDTH_DP * density).toInt())
        // The popup padding keeps the rows (and their rectangular ripple) off the rounded corners; the popup
        // window adds it to the measured height. No elevation: a MaterialShapeDrawable only casts a shadow below API 21.
        popup.setBackgroundDrawable(
            object : MaterialShapeDrawable(
                ShapeAppearanceModel.builder().setAllCornerSizes(res.getDimension(R.dimen.device_menu_corner)).build()
            ) {
                override fun getPadding(padding: Rect): Boolean {
                    padding.set(0, edge, 0, edge)
                    return true
                }
            }.apply {
                fillColor = ColorStateList.valueOf(MaterialColors.getColor(anchor, com.google.android.material.R.attr.colorSurfaceContainer))
            }
        )
        popup.setOnItemClickListener { _, _, position, _ ->
            popup.dismiss()
            onPick(position)
        }
        popup.show()
    }

    private const val MIN_WIDTH_DP = 196
    private const val MAX_WIDTH_DP = 280

    private class RowAdapter(private val context: Context, private val rows: List<PopupRow>) : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_device_menu_row, parent, false)
            val r = rows[position]
            val label = row.findViewById<TextView>(R.id.dz_menu_label)
            label.text = r.label
            val icon = row.findViewById<ImageView>(R.id.dz_menu_icon)
            val primary = MaterialColors.getColor(row, androidx.appcompat.R.attr.colorPrimary)
            if (r.icon == 0) {
                // a plain choice: no icon, so the label starts at the row padding; the highlight is on the label
                icon.visibility = View.GONE
                (label.layoutParams as ViewGroup.MarginLayoutParams).marginStart = 0
                label.setTextColor(if (r.highlighted) primary else MaterialColors.getColor(row, com.google.android.material.R.attr.colorOnSurface))
                // the selected choice also gets a checkmark and the selected state, not only the colour
                row.isSelected = r.highlighted
                if (r.highlighted) {
                    label.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.check_24px, 0)
                    label.compoundDrawablePadding = context.resources.getDimensionPixelSize(R.dimen.dz_space_m)
                    label.compoundDrawableTintList = ColorStateList.valueOf(primary)
                } else {
                    label.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
                }
            } else {
                icon.visibility = View.VISIBLE
                label.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
                row.isSelected = false
                (label.layoutParams as ViewGroup.MarginLayoutParams).marginStart = context.resources.getDimensionPixelSize(R.dimen.dz_space_m)
                icon.setImageDrawable(ContextCompat.getDrawable(context, r.icon))
                // the remove-from-dashboard star is primary, every other icon keeps the layout tint
                ImageViewCompat.setImageTintList(
                    icon,
                    ColorStateList.valueOf(if (r.highlighted) primary else MaterialColors.getColor(row, com.google.android.material.R.attr.colorOnSurfaceVariant))
                )
                label.setTextColor(MaterialColors.getColor(row, com.google.android.material.R.attr.colorOnSurface))
            }
            return row
        }

        /** Width of the widest row, measured. */
        fun contentWidth(): Int {
            val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            var widest = 0
            for (i in 0 until count) {
                val row = getView(i, null, null)
                row.measure(spec, spec)
                widest = maxOf(widest, row.measuredWidth)
            }
            return widest
        }
    }
}
