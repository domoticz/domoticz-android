package nl.hnogames.domoticz.ads

/** Pure logic for the advertisement placeholder item that is mixed into device lists. */
object AdSlot {
    /** Idx of the fake item that stands for the ad. */
    const val ADS_IDX = -9998

    /**
     * Adapter view type reserved for the ad item (distinct from the existing row types).
     * No collision with EasyHeaderFooterAdapter 3.0.0: it uses Integer.MIN_VALUE and MIN_VALUE+1 for header and
     * footer and passes every other inner view type through unchanged.
     */
    const val VIEW_TYPE_AD = 1000

    /** View type of the ad item when it is shown as a grid tile (same holder, tile sized layout). */
    const val VIEW_TYPE_AD_TILE = 1001

    @JvmStatic
    fun isAdViewType(viewType: Int): Boolean = viewType == VIEW_TYPE_AD || viewType == VIEW_TYPE_AD_TILE

    /** Payload for notifyItemChanged on the ad row: reuses the holder, so no change animation. */
    const val PAYLOAD_AD_CHANGED = "ad_changed"

    /** The ad always sits at this position. */
    private const val AD_POSITION = 1

    @JvmStatic
    fun isAd(idx: Int): Boolean = idx == ADS_IDX

    /**
     * Returns the list with exactly one ad at index 1 (a list of one item gets the ad appended) when [showAds] is set.
     * Null or empty lists, and lists when ads are not shown, are returned unchanged (same instance).
     * If anything throws (e.g. a null element), the original list is returned.
     * Otherwise a new list is returned and [list] is not modified.
     */
    @JvmStatic
    fun <T> withAd(
        list: ArrayList<T>?,
        showAds: Boolean,
        isAd: (T) -> Boolean,
        makeAd: () -> T,
    ): ArrayList<T>? {
        if (list == null || list.isEmpty() || !showAds) return list
        return try {
            val result = ArrayList<T>(list.size + 1)
            for (item in list) if (!isAd(item)) result.add(item)
            result.add(minOf(AD_POSITION, result.size), makeAd())
            result
        } catch (e: Exception) {
            list
        }
    }

    /**
     * After a custom sort (which was done without the ad), puts [ad] back at index 1.
     * Nothing is inserted when there is no ad or the list is empty.
     */
    @JvmStatic
    fun <T> reinsertAfterSort(sorted: ArrayList<T>, ad: T?): ArrayList<T> {
        if (ad != null && sorted.isNotEmpty()) sorted.add(minOf(AD_POSITION, sorted.size), ad)
        return sorted
    }

    /** The ids that are saved as custom sort order: the ad is never part of it. */
    @JvmStatic
    fun <T> sortIds(items: List<T>, idxOf: (T) -> Int): List<String> {
        val ids = ArrayList<String>()
        for (item in items) {
            val idx = idxOf(item)
            if (!isAd(idx)) ids.add(idx.toString())
        }
        return ids
    }
}
