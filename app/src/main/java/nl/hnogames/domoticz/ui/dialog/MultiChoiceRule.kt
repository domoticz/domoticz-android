package nl.hnogames.domoticz.ui.dialog

/** When a multi-choice dialog may be confirmed. */
object MultiChoiceRule {
    /** True when at least [minChecked] entries are checked (0 allows an empty choice). */
    @JvmStatic
    fun canConfirm(checked: BooleanArray, minChecked: Int): Boolean = checked.count { it } >= minChecked
}
