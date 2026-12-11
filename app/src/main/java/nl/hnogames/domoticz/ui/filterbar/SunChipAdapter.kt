package nl.hnogames.domoticz.ui.filterbar

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.sun.SunChipBinder
import nl.hnogames.domoticz.ui.sun.SunChipState

/**
 * Zero or one sun chip at the start of the bar. It reports no item at all (a GONE item would still take
 * space) unless there is a state, the preference is on, the active filter allows it and there is text to show.
 */
class SunChipAdapter(private val context: Context, private val onClick: (SunChipState) -> Unit) :
    RecyclerView.Adapter<SunChipAdapter.Holder>() {
    private var state: SunChipState? = null
    private var enabled = false
    private var allowed = true
    private var shown = false

    val isShown: Boolean get() = shown

    /** Sets what the chip is built from and re-evaluates whether it shows; rebinds it when it stays. */
    fun update(state: SunChipState?, enabled: Boolean, allowed: Boolean) {
        this.state = state
        this.enabled = enabled
        this.allowed = allowed
        val show = state != null && enabled && allowed && SunChipBinder.hasText(context, state)
        when {
            show && shown -> notifyItemChanged(0)
            show -> { shown = true; notifyItemInserted(0) }
            shown -> { shown = false; notifyItemRemoved(0) }
        }
    }

    override fun getItemCount(): Int = if (shown) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.chip_sun_item, parent, false) as Chip)

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val s = state ?: return
        SunChipBinder.bind(holder.chip, s)
        holder.chip.setOnClickListener { state?.let(onClick) }
    }

    class Holder(val chip: Chip) : RecyclerView.ViewHolder(chip)
}
