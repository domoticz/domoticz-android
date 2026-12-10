package nl.hnogames.domoticz.ui.device.card

import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.rubengees.easyheaderfooteradapter.EasyHeaderFooterAdapter
import nl.hnogames.domoticz.adapters.DeviceCardListAdapter
import nl.hnogames.domoticz.ads.AdSlot
import nl.hnogames.domoticz.ads.AdSpanSizeLookup
import nl.hnogames.domoticz.ads.AdVisibility

/**
 * Span sizes of the device cards in a [GridLayoutManager] (Dashboard and Plan):
 * - the header gets the full row;
 * - the ad gets the full row only while it is shown, otherwise one cell (see [AdSpanSizeLookup]);
 * - in list mode every card is one cell (one per row on a phone, two columns on a tablet);
 * - in grid mode a card is as wide as its model asks ([nl.hnogames.domoticz.ui.device.DeviceUiModel.tileSpan]), at
 *   most the whole row.
 *
 * Works on its own or wrapped by an [EasyHeaderFooterAdapter], the same way [AdSpanSizeLookup] does: when the
 * adapter was attached with the wrapper, the wrapper answers for the header and calls this lookup with positions of the
 * inner adapter; when the lookup is installed on an adapter that is already wrapped it is the outermost one and gets
 * the positions of the wrapper.
 */
class DeviceSpanSizeLookup(
    private val layoutManager: GridLayoutManager,
    private val currentAdapter: () -> RecyclerView.Adapter<*>?,
    private val listMode: Boolean,
) : GridLayoutManager.SpanSizeLookup() {
    override fun getSpanSize(position: Int): Int {
        var adapter = currentAdapter() ?: return 1
        var pos = position
        var headerCount = 0
        if (adapter is EasyHeaderFooterAdapter) {
            val outermost = layoutManager.spanSizeLookup === this
            if (outermost) {
                if (adapter.isFooter(pos)) return layoutManager.spanCount
                headerCount = if (adapter.header != null) 1 else 0
            }
            adapter = adapter.innerAdapter ?: return 1
        }
        val itemCount = adapter.itemCount
        val inner = pos - headerCount
        val isAd = inner in 0 until itemCount && adapter.getItemViewType(inner) == AdSlot.VIEW_TYPE_AD
        return spanSize(
            position = pos,
            headerCount = headerCount,
            itemCount = itemCount,
            spanCount = layoutManager.spanCount,
            isAdItem = isAd,
            adShown = (adapter as? AdVisibility)?.isAdShown() ?: false,
            tileSpan = if (inner in 0 until itemCount) (adapter as? DeviceCardListAdapter)?.tileSpanAt(inner) ?: 1 else 1,
            listMode = listMode,
        )
    }

    companion object {
        /**
         * Pure span logic. [position] counts [headerCount] header rows in front of the [itemCount] items; [tileSpan] is
         * what the model of the item asks for.
         */
        @JvmStatic
        fun spanSize(
            position: Int,
            headerCount: Int,
            itemCount: Int,
            spanCount: Int,
            isAdItem: Boolean,
            adShown: Boolean,
            tileSpan: Int,
            listMode: Boolean,
        ): Int {
            if (position < headerCount) return spanCount
            val inner = position - headerCount
            if (inner >= itemCount) return 1
            if (isAdItem) return AdSpanSizeLookup.spanSize(inner, spanCount, itemCount, true, adShown)
            if (listMode) return 1
            return minOf(tileSpan, spanCount).coerceAtLeast(1)
        }

        /** Installs the lookup on [layoutManager]; the adapter is read from [recyclerView] on every call. */
        @JvmStatic
        fun install(layoutManager: GridLayoutManager, recyclerView: RecyclerView, listMode: Boolean) {
            layoutManager.spanSizeLookup = DeviceSpanSizeLookup(layoutManager, { recyclerView.adapter }, listMode)
        }
    }
}
