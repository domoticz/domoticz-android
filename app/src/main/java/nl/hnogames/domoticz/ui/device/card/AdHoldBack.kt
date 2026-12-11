package nl.hnogames.domoticz.ui.device.card

/**
 * The ad item of a tile grid while no ad is loaded: it is held back (a hidden item would take a grid cell) and
 * inserted at index 1 once the ad has arrived. Shared by the adapters with a tile ad; the list type is theirs.
 * [dragActive] defers the insert while a custom-sort drag runs, since an insert shifts the positions the drag stored.
 */
class AdHoldBack<T : Any>(private val isAd: (T) -> Boolean) {
    /** The held-back ad item, null when nothing is held. */
    var pending: T? = null
        private set

    /** A custom-sort drag is running. */
    var dragActive = false
        private set
    private var insertDeferred = false

    /**
     * Returns [list] itself when nothing is held back, else a copy without the ad, which is kept as [pending].
     * [adLoaded] is asked only when the list has an ad; [active] false (not a tile grid) holds nothing back.
     */
    fun hold(list: ArrayList<T>, active: Boolean, adLoaded: () -> Boolean): ArrayList<T> {
        pending = null
        insertDeferred = false
        if (!active) return list
        val at = list.indexOfFirst(isAd)
        if (at < 0 || adLoaded()) return list
        pending = list[at]
        return ArrayList(list).also { it.removeAt(at) }
    }

    /** Gives the held ad back (the grid is left); null when nothing is held. */
    fun release(): T? {
        val ad = pending
        pending = null
        insertDeferred = false
        return ad
    }

    /** The ad has loaded: the item to insert now, or null when nothing is held or a drag defers it. */
    fun arrived(): T? {
        val ad = pending ?: return null
        if (dragActive) {
            insertDeferred = true
            return null
        }
        pending = null
        return ad
    }

    fun dragStarted() {
        dragActive = true
    }

    /** The drag is over: the insert that was deferred meanwhile, else null. */
    fun dragEnded(): T? {
        dragActive = false
        if (!insertDeferred) return null
        insertDeferred = false
        return arrived()
    }

    companion object {
        /** Where the ad goes in a list of [size] items: index 1, or the end of a shorter list. */
        @JvmStatic
        fun insertIndex(size: Int): Int = minOf(1, size)

        /**
         * Moves the item at [from] to [to] by adjacent swaps and puts the ad back where it was when the walk displaced
         * it (a tile dragged across the ad). Returns the adjacent moves (from, to) made, for notifyItemMoved.
         */
        @JvmStatic
        fun <T : Any> moveKeepingAd(list: MutableList<T>, from: Int, to: Int, isAd: (T) -> Boolean): List<IntArray> {
            val moves = ArrayList<IntArray>()
            fun walk(a: Int, b: Int) {
                val step = if (b > a) 1 else -1
                var i = a
                while (i != b) {
                    java.util.Collections.swap(list, i, i + step)
                    moves.add(intArrayOf(i, i + step))
                    i += step
                }
            }
            val adBefore = list.indexOfFirst(isAd)
            walk(from, to)
            if (adBefore >= 0) {
                val adNow = list.indexOfFirst(isAd)
                if (adNow >= 0 && adNow != adBefore) walk(adNow, adBefore)
            }
            return moves
        }

        /**
         * A filter result that lost the ad of [data] (an insert raced the filter): puts it back at [insertIndex].
         * Returns true when it did.
         */
        @JvmStatic
        fun <T : Any> restoreAd(result: MutableList<T>, data: List<T>?, isAd: (T) -> Boolean): Boolean {
            if (data == null || result.any(isAd)) return false
            val ad = data.firstOrNull(isAd) ?: return false
            result.add(insertIndex(result.size), ad)
            return true
        }
    }
}
