package nl.hnogames.domoticz.ui.device.card.controls

import nl.hnogames.domoticz.ui.device.DeviceControl.Selector

/** Pure decisions of the selector widgets. */
object SelectorState {
    /** The label of the selected option; null when none is selected (or the index is out of range). */
    @JvmStatic
    fun selectedLabel(selector: Selector): String? = selector.selectedIndex?.let { selector.options.getOrNull(it)?.label }

    /** The index to show as checked, or null for "nothing checked". */
    @JvmStatic
    fun checkedIndex(selector: Selector): Int? = selector.selectedIndex?.takeIf { it in selector.options.indices }

    /** Whether the buttons made for [shown] labels can be kept for [wanted]. */
    @JvmStatic
    fun sameOptions(shown: List<String>?, wanted: List<String>): Boolean = shown == wanted
}
