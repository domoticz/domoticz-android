package nl.hnogames.domoticz.ads

import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.rubengees.easyheaderfooteradapter.EasyHeaderFooterAdapter

/**
 * Gives the ad item the full row in a [GridLayoutManager], so a hidden ad (0 height) never leaves an empty cell.
 *
 * Install it on the layout manager before the adapter is wrapped in an EasyHeaderFooterAdapter: that wrapper
 * keeps the existing lookup, answers for header/footer itself and calls this one with the position in the
 * inner adapter. [innerAdapter] must therefore return the inner (unwrapped) adapter.
 */
class AdSpanSizeLookup(
    private val layoutManager: GridLayoutManager,
    private val innerAdapter: () -> RecyclerView.Adapter<*>?,
) : GridLayoutManager.SpanSizeLookup() {
    override fun getSpanSize(position: Int): Int {
        val adapter = innerAdapter() ?: return 1
        if (position < 0 || position >= adapter.itemCount) return 1
        return if (adapter.getItemViewType(position) == AdSlot.VIEW_TYPE_AD) layoutManager.spanCount else 1
    }

    companion object {
        /** Installs the lookup on [layoutManager]; the adapter is read from [recyclerView] on every call. */
        @JvmStatic
        fun install(layoutManager: GridLayoutManager, recyclerView: RecyclerView) {
            layoutManager.spanSizeLookup = AdSpanSizeLookup(layoutManager) {
                val adapter = recyclerView.adapter
                if (adapter is EasyHeaderFooterAdapter) adapter.innerAdapter else adapter
            }
        }
    }
}
