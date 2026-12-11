package nl.hnogames.domoticz.ui.filterbar

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import nl.hnogames.domoticz.R

/** The single-choice filter chips of a page. Tapping the checked chip keeps it checked. */
class FilterChipAdapter(
    private val onSelected: (FilterKey) -> Unit,
) : RecyclerView.Adapter<FilterChipAdapter.Holder>() {
    private var model = ChipBarModel(FilterSet.NONE)

    val selected: FilterKey? get() = model.selected

    /** Replaces the chips; [set] NONE shows none. Keeps [selected] when it belongs to the set. */
    fun setFilters(set: FilterSet, selected: FilterKey?) {
        if (set == model.set && selected == model.selected) return
        val old = model.keys.size
        model = ChipBarModel(set, selected)
        if (old == model.keys.size) {
            notifyItemRangeChanged(0, old)
        } else {
            @Suppress("NotifyDataSetChanged")
            notifyDataSetChanged()
        }
    }

    /** Selects [key] without calling the listener. */
    fun select(key: FilterKey) {
        model.select(key).forEach { notifyItemChanged(it) }
    }

    override fun getItemCount(): Int = model.keys.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val chip = LayoutInflater.from(parent.context).inflate(R.layout.chip_filter_item, parent, false) as Chip
        ViewCompat.setAccessibilityDelegate(chip, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: android.view.View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.RadioButton"
                info.isCheckable = true
                info.isChecked = (host as Chip).isChecked
            }
        })
        return Holder(chip)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val key = model.keys[position]
        val chip = holder.chip
        chip.setOnClickListener(null)
        chip.setText(key.label)
        chip.isChecked = key == model.selected
        chip.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos == RecyclerView.NO_POSITION) return@setOnClickListener
            val clicked = model.keys[pos]
            val changed = model.select(clicked)
            chip.isChecked = true // the checked chip stays checked
            if (changed.isNotEmpty()) {
                changed.filter { it != pos }.forEach { notifyItemChanged(it) }
                onSelected(clicked)
            }
        }
    }

    class Holder(val chip: Chip) : RecyclerView.ViewHolder(chip)
}
