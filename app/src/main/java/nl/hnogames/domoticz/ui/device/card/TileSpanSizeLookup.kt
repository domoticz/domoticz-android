package nl.hnogames.domoticz.ui.device.card

import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.rubengees.easyheaderfooteradapter.EasyHeaderFooterAdapter

/**
 * Span sizes of the tile grid (Dashboard and Plan): the header and the footer get the full row, every item the span
 * [TilePacking] computed for it. The packing is cached and recomputed when the adapter, its [TileSpanSource.spanVersion],
 * its item count or the span count change. Works with the adapter wrapped by an [EasyHeaderFooterAdapter] the same
 * way [DeviceSpanSizeLookup] does.
 */
class TileSpanSizeLookup(
    private val layoutManager: GridLayoutManager,
    private val currentAdapter: () -> RecyclerView.Adapter<*>?,
    private val sortMode: () -> Boolean = { false },
) : GridLayoutManager.SpanSizeLookup() {
    private var cachedFor: RecyclerView.Adapter<*>? = null
    private var cachedVersion = -1L
    private var cachedCount = -1
    private var cachedSpanCount = -1
    private var cachedSort = false
    private var cached = IntArray(0)

    init {
        isSpanIndexCacheEnabled = true
    }

    override fun getSpanSize(position: Int): Int {
        var adapter = currentAdapter() ?: return 1
        var headerCount = 0
        if (adapter is EasyHeaderFooterAdapter) {
            val outermost = layoutManager.spanSizeLookup === this
            if (outermost) {
                if (adapter.isFooter(position)) return layoutManager.spanCount
                headerCount = if (adapter.header != null) 1 else 0
            }
            adapter = adapter.innerAdapter ?: return 1
        }
        if (position < headerCount) return layoutManager.spanCount
        val source = adapter as? TileSpanSource ?: return 1
        val packed = packed(adapter, source)
        val inner = position - headerCount
        return if (inner in packed.indices) packed[inner] else 1
    }

    private fun packed(adapter: RecyclerView.Adapter<*>, source: TileSpanSource): IntArray {
        val version = source.spanVersion()
        val count = adapter.itemCount
        val spanCount = layoutManager.spanCount
        val sort = sortMode()
        if (cachedFor !== adapter || cachedVersion != version || cachedCount != count ||
            cachedSpanCount != spanCount || cachedSort != sort
        ) {
            val wanted = source.wantedSpans()
            cached = TilePacking.pack(wanted, spanCount, source.adPosition(), source.isAdShown(), sort)
            cachedFor = adapter
            cachedVersion = version
            cachedCount = count
            cachedSpanCount = spanCount
            cachedSort = sort
            invalidateSpanIndexCache()
        }
        return cached
    }

    companion object {
        /** Installs the lookup on [layoutManager]; the adapter is read from [recyclerView] on every call. */
        @JvmStatic
        fun install(layoutManager: GridLayoutManager, recyclerView: RecyclerView, sortMode: () -> Boolean) {
            layoutManager.spanSizeLookup = TileSpanSizeLookup(layoutManager, { recyclerView.adapter }, sortMode)
        }
    }
}
