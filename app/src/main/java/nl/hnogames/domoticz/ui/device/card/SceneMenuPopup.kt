package nl.hnogames.domoticz.ui.device.card

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.ListPopupWindow
import android.widget.TextView
import androidx.core.widget.ImageViewCompat
import androidx.core.content.ContextCompat
import android.content.res.ColorStateList
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/**
 * The overflow menu of a scene or group card: a rounded surface-container popup with an icon and a label per row.
 * A [ListPopupWindow] rather than a PopupMenu because PopupMenu only shows icons from API 29 (minSdk is 26) and
 * its look cannot be set up per menu. Colours come from the theme of the anchor, so every theme and Dynamic
 * Color get a matching popup, and no global popup style changes.
 */
object SceneMenuPopup {
    fun interface Listener {
        fun onItem(item: SceneMenuItem)
    }

    @JvmStatic
    fun show(anchor: View, model: DeviceUiModel, items: List<SceneMenuItem>, listener: Listener) {
        val context = anchor.context
        val density = context.resources.displayMetrics.density
        val popup = ListPopupWindow(context)
        val adapter = RowAdapter(context, model, items, density)
        popup.setAdapter(adapter)
        popup.anchorView = anchor
        popup.isModal = true
        popup.setDropDownGravity(Gravity.END)
        popup.width = adapter.contentWidth().coerceIn((MIN_WIDTH_DP * density).toInt(), (MAX_WIDTH_DP * density).toInt())
        popup.setBackgroundDrawable(
            MaterialShapeDrawable(ShapeAppearanceModel.builder().setAllCornerSizes(CORNER_DP * density).build()).apply {
                fillColor = ColorStateList.valueOf(MaterialColors.getColor(anchor, com.google.android.material.R.attr.colorSurfaceContainer))
                elevation = ELEVATION_DP * density
            }
        )
        popup.setOnItemClickListener { _, _, position, _ ->
            popup.dismiss()
            listener.onItem(items[position])
        }
        popup.show()
    }

    private const val MIN_WIDTH_DP = 196
    private const val MAX_WIDTH_DP = 280
    private const val CORNER_DP = 12f
    private const val ELEVATION_DP = 3f
    private const val EDGE_PADDING_DP = 8

    private class RowAdapter(
        private val context: Context,
        private val model: DeviceUiModel,
        private val items: List<SceneMenuItem>,
        private val density: Float
    ) : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_device_menu_row, parent, false)
            val item = items[position]
            row.findViewById<TextView>(R.id.dz_menu_label).setText(SceneCardActions.labelRes(item, model))
            val icon = row.findViewById<ImageView>(R.id.dz_menu_icon)
            icon.setImageDrawable(ContextCompat.getDrawable(context, SceneCardActions.iconRes(item, model)))
            // the remove-from-dashboard star is primary, every other icon keeps the layout tint
            ImageViewCompat.setImageTintList(
                icon,
                ColorStateList.valueOf(
                    MaterialColors.getColor(
                        row,
                        if (SceneCardActions.isHighlighted(item, model)) androidx.appcompat.R.attr.colorPrimary else com.google.android.material.R.attr.colorOnSurfaceVariant
                    )
                )
            )
            // the list has no padding of its own, so the first and last row carry the 8dp of the popup edge
            val edge = (EDGE_PADDING_DP * density).toInt()
            val base = (12 * density).toInt()
            row.setPadding(row.paddingLeft, base + if (position == 0) edge else 0, row.paddingRight, base + if (position == count - 1) edge else 0)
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
