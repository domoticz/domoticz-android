package nl.hnogames.domoticz.ui.filterbar

/** One chip of the bar, in display order. */
sealed class BarItem {
    object Sun : BarItem() {
        override fun toString() = "Sun"
    }

    data class Filter(val key: FilterKey, val checked: Boolean) : BarItem()
    data class Room(val index: Int) : BarItem()
}

/**
 * The filter chips of one page and which of them is selected (single choice, "all" by default).
 * Pure state, no views: the adapters render [items].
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

    /** Chip order: [sun], filters, rooms. */
    fun items(sunVisible: Boolean, roomCount: Int): List<BarItem> {
        val out = ArrayList<BarItem>()
        if (sunVisible && sunAllowed()) out.add(BarItem.Sun)
        keys.forEach { out.add(BarItem.Filter(it, it == selected)) }
        for (i in 0 until roomCount) out.add(BarItem.Room(i))
        return out
    }

    /** The localized label of the selected filter, or "" when the page has no filters. */
    fun labelFor(resolve: (Int) -> String): String = selected?.let { resolve(it.label) } ?: ""
}
