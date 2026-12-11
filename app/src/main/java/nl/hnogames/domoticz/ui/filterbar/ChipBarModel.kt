package nl.hnogames.domoticz.ui.filterbar

/**
 * The filter chips of one page and which of them is selected (single choice, "all" by default).
 * Pure state, no views: the adapters render [keys] and ChipBar asks it whether the sun chip belongs.
 * The bar order is sun chip, filter chips, room chips (the order of the adapters in ChipBar's ConcatAdapter).
 */
class ChipBarModel(val set: FilterSet = FilterSet.NONE, selected: FilterKey? = null) {
    val keys: List<FilterKey> = FilterKey.of(set)

    var selected: FilterKey? = FilterKey.fromKey(selected?.name, set)
        private set

    /** Selects [key]. Returns the positions (among [keys]) whose checked state changed: none when it is already selected or not part of this set. */
    fun select(key: FilterKey): List<Int> {
        if (key.set != set || key == selected) return emptyList()
        val old = keys.indexOf(selected)
        selected = key
        return listOf(old, keys.indexOf(key)).filter { it >= 0 }.sorted()
    }

    /** The sun chip only belongs to the unfiltered list. */
    fun sunAllowed(): Boolean = selected?.isAll != false
}

/**
 * Scroll position of the chip bar, stored relative to the filter/room part so the async sun chip at
 * adapter index 0 does not shift it. [position] is -1 when the sun chip itself was the first visible item.
 */
data class BarScroll(val position: Int, val offset: Int) {
    /** The adapter position and offset to scroll to when [sunCount] sun items (0 or 1) are in front now. */
    fun restore(sunCount: Int): BarScroll =
        if (this == START) BarScroll(0, 0)
        else if (position + sunCount < 0 || (position < 0 && sunCount == 0)) BarScroll(0, 0) else BarScroll(position + sunCount, offset)

    companion object {
        /** From the first visible [adapterPosition] with its [offset] while [sunCount] sun items are in front. */
        fun save(adapterPosition: Int, offset: Int, sunCount: Int) =
            // an unscrolled bar stays at the start whatever loads in front of it later
            if (adapterPosition == 0 && offset == 0) START else BarScroll(adapterPosition - sunCount, offset)

        /**
         * The offset [BarScroll.save] and scrollToPositionWithOffset use: the distance of the first visible child from the
         * start edge of the list after its start padding (RTL: from the right edge, minus the start padding on that side).
         * An unscrolled bar, whose first chip sits behind the padding, gives 0.
         */
        fun offsetFromStart(rtl: Boolean, childLeft: Int, childRight: Int, listWidth: Int, paddingStart: Int): Int =
            if (rtl) listWidth - paddingStart - childRight else childLeft - paddingStart

        /** The bar at its very start (the sun chip, when there is one, fully visible). */
        val START = BarScroll(-1, 0)
    }
}
