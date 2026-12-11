package nl.hnogames.domoticz.ui.filterbar

import android.content.Context
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerViewAccessibilityDelegate
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.adapters.SmallPlansAdapter
import nl.hnogames.domoticz.ui.sun.SunChipState

/**
 * The horizontal chip bar of a page: [sun chip][filter chips][room chips] in one RecyclerView.
 * The selected filter and the scroll position live in [FilterStateViewModel] under [page].
 * [onFilterChanged] runs when the user picks another filter.
 */
class ChipBar(
    private val context: Context,
    private val page: String,
    private val state: FilterStateViewModel?,
    private val hasRooms: Boolean,
    private val onFilterChanged: OnFilterChanged,
    onSunClick: OnSunClick,
) {
    fun interface OnFilterChanged {
        fun onChanged(key: FilterKey)
    }

    fun interface OnSunClick {
        fun onClick(state: SunChipState)
    }

    private val sunAdapter = SunChipAdapter(context) { onSunClick.onClick(it) }
    private val filterAdapter = FilterChipAdapter { key ->
        state?.select(page, key)
        refreshSun()
        onFilterChanged.onChanged(key)
    }
    private val concat = ConcatAdapter(
        ConcatAdapter.Config.Builder().setIsolateViewTypes(true).setStableIdMode(ConcatAdapter.Config.StableIdMode.NO_STABLE_IDS).build(),
        sunAdapter, filterAdapter
    )
    private var recycler: RecyclerView? = null
    private var rooms: SmallPlansAdapter? = null
    private var sunState: SunChipState? = null
    private var sunEnabled = true
    private var scrollRestored = false
    private var set = FilterSet.NONE

    private val observer = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = updateVisibility()
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = updateVisibility()
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = updateVisibility()
    }

    init {
        concat.registerAdapterDataObserver(observer)
    }

    /** Localized label of the selected filter, "" when the page has no filters. */
    val selectedLabel: String
        get() = filterAdapter.selected?.let { context.getString(it.label) } ?: ""

    val selectedKey: FilterKey? get() = filterAdapter.selected

    fun attach(rv: RecyclerView) {
        recycler = rv
        rv.isSaveEnabled = false // the bar scroll comes from the view model, not the instance state
        rv.layoutManager = LinearLayoutManager(rv.context, LinearLayoutManager.HORIZONTAL, false)
        rv.adapter = concat
        rv.itemAnimator = null
        val title = rv.context.getString(R.string.filter_bar_description)
        rv.setAccessibilityDelegateCompat(object : RecyclerViewAccessibilityDelegate(rv) {
            override fun onInitializeAccessibilityNodeInfo(host: android.view.View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.containerTitle = title
            }
        })
        updateVisibility()
        restoreScrollIfReady()
    }

    /** Saves the scroll position and releases the views and the room adapter. */
    fun detach() {
        saveScroll()
        rooms?.let { concat.removeAdapter(it) }
        rooms = null
        recycler?.adapter = null
        recycler = null
        scrollRestored = false
        concat.unregisterAdapterDataObserver(observer)
    }

    fun setFilterSet(newSet: FilterSet) {
        set = newSet
        filterAdapter.setFilters(newSet, state?.selected(page, newSet))
        refreshSun()
        restoreScrollIfReady()
    }

    /** Adds the room chips of [adapter]; calling again with the same adapter changes nothing. */
    fun setRooms(adapter: SmallPlansAdapter?) {
        if (adapter === rooms) return
        rooms?.let { concat.removeAdapter(it) }
        rooms = adapter
        if (adapter != null) concat.addAdapter(adapter)
        restoreScrollIfReady()
    }

    /** Sets the sun chip data; null removes the chip. */
    fun setSun(sun: SunChipState?, enabled: Boolean) {
        sunState = sun
        sunEnabled = enabled
        refreshSun()
    }

    private fun refreshSun() {
        val allowed = filterAdapter.selected?.isAll != false
        sunAdapter.update(sunState, sunEnabled, allowed)
    }

    fun saveScroll() {
        val rv = recycler ?: return
        val lm = rv.layoutManager as? LinearLayoutManager ?: return
        if (!scrollRestored) return // nothing was shown yet; do not overwrite the saved position
        val pos = lm.findFirstVisibleItemPosition()
        if (pos == RecyclerView.NO_POSITION) return
        val offset = lm.findViewByPosition(pos)?.let { if (ViewCompat.getLayoutDirection(rv) == ViewCompat.LAYOUT_DIRECTION_RTL) rv.width - it.right else it.left } ?: 0
        state?.saveScroll(page, pos, offset)
    }

    /**
     * Restores the saved scroll once the bar has its content: the first room chips on pages with rooms
     * (before that the bar is too short to scroll), the filter chips on the others.
     */
    private fun restoreScrollIfReady() {
        val rv = recycler ?: return
        if (scrollRestored || concat.itemCount == 0) return
        if (hasRooms && (rooms?.itemCount ?: 0) == 0) return
        scrollRestored = true
        val saved = state?.scroll(page) ?: return
        (rv.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(saved[0], saved[1])
    }

    companion object {
        /** A bar for [fragment] attached to [rv]; its filter state lives in the activity's [FilterStateViewModel], keyed by the fragment class. */
        @JvmStatic
        fun create(
            fragment: androidx.fragment.app.Fragment,
            rv: RecyclerView,
            hasRooms: Boolean,
            onFilterChanged: OnFilterChanged,
            onSunClick: OnSunClick,
        ): ChipBar {
            val vm = androidx.lifecycle.ViewModelProvider(fragment.requireActivity())[FilterStateViewModel::class.java]
            return ChipBar(fragment.requireContext(), fragment.javaClass.name, vm, hasRooms, onFilterChanged, onSunClick).also { it.attach(rv) }
        }
    }

    private fun updateVisibility() {
        recycler?.visibility = if (concat.itemCount == 0) android.view.View.GONE else android.view.View.VISIBLE
    }
}
