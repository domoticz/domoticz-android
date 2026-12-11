package nl.hnogames.domoticz.ui.filterbar

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel

/**
 * Selected filter and bar scroll position per page, scoped to the activity so they survive
 * the fragment's view being recreated (rotation, back stack) and process death.
 * Pages are keyed by fragment class name; the filter is stored as its key, not its label.
 */
class FilterStateViewModel(private val state: SavedStateHandle) : ViewModel() {
    fun selected(page: String, set: FilterSet): FilterKey? =
        FilterKey.fromKey(state.get<String>(FILTER + page), set)

    fun select(page: String, key: FilterKey) {
        state[FILTER + page] = key.name
    }

    /** Scroll of the bar as {adapter position, pixel offset}, or null when never scrolled. */
    fun scroll(page: String): IntArray? = state.get<IntArray>(SCROLL + page)

    fun saveScroll(page: String, position: Int, offset: Int) {
        state[SCROLL + page] = intArrayOf(position, offset)
    }

    private companion object {
        const val FILTER = "filter:"
        const val SCROLL = "scroll:"
    }
}
