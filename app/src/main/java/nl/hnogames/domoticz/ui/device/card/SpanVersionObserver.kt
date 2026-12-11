package nl.hnogames.domoticz.ui.device.card

import androidx.recyclerview.widget.RecyclerView

/**
 * Counts every change of an adapter's item list, for [TileSpanSource.spanVersion]. Register it before anything else
 * listens, so the version is already new when the layout hears of a change.
 */
class SpanVersionObserver : RecyclerView.AdapterDataObserver() {
    var version = 0L
        private set

    override fun onChanged() {
        version++
    }

    override fun onItemRangeChanged(positionStart: Int, itemCount: Int) {
        version++
    }

    override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) {
        version++
    }

    override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
        version++
    }

    override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
        version++
    }

    override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) {
        version++
    }
}
