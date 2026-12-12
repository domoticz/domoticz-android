package nl.hnogames.domoticz.ui.device.card

import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.rubengees.easyheaderfooteradapter.EasyHeaderFooterAdapter

/**
 * Span sizes of the tile grids: used by Dashboard, Plan and DomoticzRecyclerFragment.createTileLayoutManager
 * (Switches, the sensor pages and so on). The header and the footer take the full row, every item the span
 * [TilePacking] computed for it. [spanAt] is pure and JVM-tested. [PackCache] repacks via [TilePacking.pack] when the
 * adapter, its [TileSpanSource.spanVersion], its item count or the span count changes, and the lookup then calls
 * invalidateSpanIndexCache. Works with the adapter wrapped by an [EasyHeaderFooterAdapter].
 */
class TileSpanSizeLookup(
    private val layoutManager: GridLayoutManager,
    private val currentAdapter: () -> RecyclerView.Adapter<*>?,
) : GridLayoutManager.SpanSizeLookup() {
    private val cache = PackCache()

    init {
        isSpanIndexCacheEnabled = true
    }

    override fun getSpanSize(position: Int): Int {
        var adapter = currentAdapter() ?: return 1
        var headerCount = 0
        var isFooter = false
        if (adapter is EasyHeaderFooterAdapter) {
            val outermost = layoutManager.spanSizeLookup === this
            if (outermost) {
                isFooter = adapter.isFooter(position)
                headerCount = if (adapter.header != null) 1 else 0
            }
            adapter = adapter.innerAdapter ?: return 1
        }
        val spanCount = layoutManager.spanCount
        if (isFooter || position < headerCount) return spanCount
        val source = adapter as? TileSpanSource ?: return 1
        val before = cache.packs
        val packed = cache.packed(adapter, source, adapter.itemCount, spanCount)
        if (cache.packs != before) invalidateSpanIndexCache()
        return spanAt(position, headerCount, isFooter, spanCount, packed)
    }

    /** Packing of a [TileSpanSource], recomputed only when something that changes it did. */
    class PackCache {
        private var owner: Any? = null
        private var version = -1L
        private var count = -1
        private var spanCount = -1
        private var cached = IntArray(0)

        /** How often the packing has been computed. */
        var packs = 0
            private set

        fun needsRepack(owner: Any, version: Long, count: Int, spanCount: Int): Boolean =
            this.owner !== owner || this.version != version || this.count != count || this.spanCount != spanCount

        fun packed(owner: Any, source: TileSpanSource, count: Int, spanCount: Int): IntArray {
            val version = source.spanVersion()
            if (needsRepack(owner, version, count, spanCount)) {
                cached = TilePacking.pack(source.wantedSpans(), spanCount, source.adPosition())
                this.owner = owner
                this.version = version
                this.count = count
                this.spanCount = spanCount
                packs++
            }
            return cached
        }
    }

    companion object {
        /**
         * Span of [position] (a position of the outermost adapter): the full row for the footer and for the
         * [headerCount] header rows, else the packed span of the item behind them; 1 for a position past the end.
         */
        @JvmStatic
        fun spanAt(position: Int, headerCount: Int, isFooter: Boolean, spanCount: Int, packed: IntArray): Int {
            if (isFooter || position < headerCount) return spanCount
            val inner = position - headerCount
            return if (inner in packed.indices) packed[inner] else 1
        }

        /** Installs the lookup on [layoutManager]; the adapter is read from [recyclerView] on every call. */
        @JvmStatic
        fun install(layoutManager: GridLayoutManager, recyclerView: RecyclerView) {
            layoutManager.spanSizeLookup = TileSpanSizeLookup(layoutManager, { recyclerView.adapter })
        }
    }
}
