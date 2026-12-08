package nl.hnogames.domoticz.ads

import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.rubengees.easyheaderfooteradapter.EasyHeaderFooterAdapter

/**
 * Gives the ad item the full row in a [GridLayoutManager], but only while the ad is shown. A hidden ad (0 height)
 * gets span 1. It still occupies one grid cell (at zero size), so the next item does not move up into that
 * cell; the row may look like it has a gap. A hidden full-span item would instead leave a whole empty row.
 * The span changes when the adapter rebinds the ad item (notifyItemChanged), which also relays out the grid.
 * Span index caching is not enabled on our layout managers, so no invalidation is needed.
 *
 * Works whether it is the only lookup or is wrapped by an EasyHeaderFooterAdapter:
 * - EasyHeaderFooterAdapter wraps the lookup that is installed at the moment the adapter is attached, answers
 *   header/footer itself and calls this lookup with the position in the inner adapter. Then
 *   `layoutManager.spanSizeLookup` is no longer this instance.
 * - If the lookup is installed on an already wrapped adapter (e.g. setGridViewLayout on a configuration change),
 *   it is the outermost one (`layoutManager.spanSizeLookup === this`) and receives positions of the wrapper, so
 *   header/footer positions get the full span here and the others are translated with getRealPosition.
 */
class AdSpanSizeLookup(
    private val layoutManager: GridLayoutManager,
    private val currentAdapter: () -> RecyclerView.Adapter<*>?,
) : GridLayoutManager.SpanSizeLookup() {
    override fun getSpanSize(position: Int): Int {
        var adapter = currentAdapter() ?: return 1
        var pos = position
        if (adapter is EasyHeaderFooterAdapter) {
            val outermost = layoutManager.spanSizeLookup === this
            if (outermost) {
                if (adapter.isHeader(pos) || adapter.isFooter(pos)) return layoutManager.spanCount
                pos = adapter.getRealPosition(pos)
            }
            adapter = adapter.innerAdapter ?: return 1
        }
        return spanSize(
            pos,
            layoutManager.spanCount,
            adapter.itemCount,
            adapter.getItemViewType(pos.coerceIn(0, maxOf(adapter.itemCount - 1, 0))) == AdSlot.VIEW_TYPE_AD,
            (adapter as? AdVisibility)?.isAdShown() ?: false,
        )
    }

    companion object {
        /**
         * Pure span logic for a position of the inner adapter: the full row only for an ad item that is shown,
         * otherwise 1 (also for out of range positions).
         */
        @JvmStatic
        fun spanSize(position: Int, spanCount: Int, itemCount: Int, isAdItem: Boolean, adShown: Boolean): Int {
            if (position < 0 || position >= itemCount) return 1
            return if (isAdItem && adShown) spanCount else 1
        }

        /** Installs the lookup on [layoutManager]; the adapter is read from [recyclerView] on every call. */
        @JvmStatic
        fun install(layoutManager: GridLayoutManager, recyclerView: RecyclerView) {
            layoutManager.spanSizeLookup = AdSpanSizeLookup(layoutManager) { recyclerView.adapter }
        }
    }
}
