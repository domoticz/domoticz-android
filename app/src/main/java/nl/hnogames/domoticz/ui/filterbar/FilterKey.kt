package nl.hnogames.domoticz.ui.filterbar

import androidx.annotation.StringRes
import nl.hnogames.domoticz.R

/** Which group of filter chips a page offers. */
enum class FilterSet { NONE, DEVICE, LOG }

/** A filter a page can apply. The key is stored, never the localized label. */
enum class FilterKey(val set: FilterSet, @StringRes val label: Int, val isAll: Boolean = false) {
    DEVICE_ALL(FilterSet.DEVICE, R.string.filterOn_all, true),
    DEVICE_ON(FilterSet.DEVICE, R.string.filterOn_on),
    DEVICE_OFF(FilterSet.DEVICE, R.string.filterOn_off),
    DEVICE_STATIC(FilterSet.DEVICE, R.string.filterOn_static),
    LOG_ALL(FilterSet.LOG, R.string.filter_all, true),
    LOG_NORMAL(FilterSet.LOG, R.string.filter_normal),
    LOG_STATUS(FilterSet.LOG, R.string.filter_status),
    LOG_ERROR(FilterSet.LOG, R.string.filter_error);

    companion object {
        /** The keys of [set] in chip order; empty for [FilterSet.NONE]. */
        @JvmStatic
        fun of(set: FilterSet): List<FilterKey> = entries.filter { it.set == set }

        /** The "all" key of [set], or null for [FilterSet.NONE]. */
        @JvmStatic
        fun all(set: FilterSet): FilterKey? = entries.firstOrNull { it.set == set && it.isAll }

        /** The key stored as [name] if it belongs to [set]; otherwise the "all" key of [set] (null for NONE). */
        @JvmStatic
        fun fromKey(name: String?, set: FilterSet): FilterKey? =
            entries.firstOrNull { it.name == name && it.set == set } ?: all(set)
    }
}
