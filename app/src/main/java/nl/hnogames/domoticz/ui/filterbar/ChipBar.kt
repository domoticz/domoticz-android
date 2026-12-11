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
    private var model = ChipBarModel(FilterSet.NONE)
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

    private val observer = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = updateVisibility()
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = updateVisibility()
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = updateVisibility()
    }

    // Saves when the bar settles, so the position is in the state bundle before process death.
    private val scrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
            if (newState == RecyclerView.SCROLL_STATE_IDLE) saveScroll()
        }
    }

    init {
        concat.registerAdapterDataObserver(observer)
    }

    val selectedKey: FilterKey? get() = model.selected

    fun attach(rv: RecyclerView) {
        recycler = rv
        rv.isSaveEnabled = false // the bar scroll comes from the view model, not the instance state
        rv.layoutManager = LinearLayoutManager(rv.context, LinearLayoutManager.HORIZONTAL, false)
        rv.adapter = concat
        rv.itemAnimator = null
        rv.addOnScrollListener(scrollListener)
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
        recycler?.removeOnScrollListener(scrollListener)
        rooms?.let { concat.removeAdapter(it) }
        rooms = null
        recycler?.adapter = null
        recycler = null
        scrollRestored = false
        concat.unregisterAdapterDataObserver(observer)
    }

    fun setFilterSet(newSet: FilterSet) {
        val selected = state?.selected(page, newSet)
        if (newSet != model.set || selected != model.selected) {
            model = ChipBarModel(newSet, selected)
            filterAdapter.setModel(model)
        }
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
        sunAdapter.update(sunState, sunEnabled, model.sunAllowed())
    }

    fun saveScroll() {
        val rv = recycler ?: return
        val lm = rv.layoutManager as? LinearLayoutManager ?: return
        if (!scrollRestored) return // nothing was shown yet; do not overwrite the saved position
        val pos = lm.findFirstVisibleItemPosition()
        if (pos == RecyclerView.NO_POSITION) return
        val offset = lm.findViewByPosition(pos)?.let {
            BarScroll.offsetFromStart(ViewCompat.getLayoutDirection(rv) == ViewCompat.LAYOUT_DIRECTION_RTL, it.left, it.right, rv.width, ViewCompat.getPaddingStart(rv))
        } ?: 0
        val rel = BarScroll.save(pos, offset, sunAdapter.itemCount)
        state?.saveScroll(page, rel.position, rel.offset)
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
        val at = BarScroll(saved[0], saved[1]).restore(sunAdapter.itemCount)
        (rv.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(at.position, at.offset)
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
