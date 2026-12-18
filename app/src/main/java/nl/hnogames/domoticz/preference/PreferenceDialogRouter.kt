package nl.hnogames.domoticz.preference

import android.widget.Toast
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.dialog.ChoiceDialogFragment
import nl.hnogames.domoticz.ui.dialog.DevicePickerDialog
import nl.hnogames.domoticz.ui.dialog.NumberInputDialogFragment
import nl.hnogames.domoticz.utils.SharedPrefUtil

/**
 * Shows the Material 3 dialogs for the choice and number preferences listed in [CHOICE_KEYS] and [NUMBER_KEYS] and the device picker for
 * the Wear items, in place of the stock preference dialogs. The preferences keep their storage, defaults and change listeners: a result goes through
 * [Preference.callChangeListener] first, so an existing listener stays the last check, and is then stored with setValue / setValues /
 * setText as the stock dialog did. The dialogs live in the fragment's child fragment manager, so they survive a rotation (the settings
 * activities restore the preference fragment).
 *
 * A fragment calls [listen] in onCreate and [show] from onDisplayPreferenceDialog (falling back to super when it returns false).
 */
object PreferenceDialogRouter {
    private val CHOICE_KEYS = setOf("startup_nav", "displayLanguage", "show_nav_items", "suppressNotifications", "alarmNotifications")
    private val NUMBER_KEYS = setOf(PrefBounds.KEY_AUTO_REFRESH, PrefBounds.KEY_TEMP_MIN, PrefBounds.KEY_TEMP_MAX, PrefBounds.KEY_ALARM_TIMER)

    /** The Wear items: a set of device idxs, picked from the server's devices. */
    private const val KEY_WEAR_ITEMS = "wearItems"

    /** Keys of the multi-select preferences that must keep at least one entry. */
    private val AT_LEAST_ONE = setOf("show_nav_items")

    /**
     * Shows the dialog of [pref]; false when [pref] is not routed here, or has nothing to show (the caller falls back to the stock dialog).
     * [tempSign] is null while the server configuration is not known yet: the temperature dialogs are then not shown (a toast says so), as
     * their bounds depend on the unit and their change listeners are not attached yet.
     *
     * A dialog manager that cannot show now (its state is saved, the screen is going away) drops the tap on purpose and the result is still
     * true: falling back to the stock dialog there would hit the same state and crash.
     */
    @JvmStatic
    fun show(fragment: PreferenceFragmentCompat, pref: Preference, prefs: SharedPrefUtil, tempSign: String?): Boolean {
        val fm = fragment.childFragmentManager
        val key = pref.key ?: return false
        val title = (pref.dialogTitleOrTitle())?.toString()
        when {
            key in CHOICE_KEYS && pref is ListPreference -> {
                val values = pref.entryValues?.map { it.toString() } ?: return false
                val entries = pref.entries?.map { it.toString() } ?: return false
                if (values.size != entries.size) return false
                ChoiceDialogFragment.show(fm, key, title, entries, intArrayOf(pref.findIndexOfValue(pref.value)).filter { it >= 0 }.toIntArray(), false)
            }
            key in CHOICE_KEYS && pref is MultiSelectListPreference -> {
                val values = pref.entryValues?.map { it.toString() } ?: return false
                val entries = pref.entries?.map { it.toString() } ?: return false
                if (values.size != entries.size) return false
                ChoiceDialogFragment.show(
                    fm, key, title, entries, PrefChoice.checkedIndices(pref.values, values), true, if (key in AT_LEAST_ONE) 1 else 0,
                )
            }
            key == KEY_WEAR_ITEMS && pref is MultiSelectListPreference ->
                DevicePickerDialog.showMulti(fm, key, title, pref.values.toSet())
            key in NUMBER_KEYS && pref is EditTextPreference -> {
                val range = PrefBounds.rangeFor(key) ?: return false
                val isTemp = key == PrefBounds.KEY_TEMP_MIN || key == PrefBounds.KEY_TEMP_MAX
                if (isTemp && tempSign == null) {
                    Toast.makeText(fragment.requireContext(), R.string.settings_not_ready, Toast.LENGTH_SHORT).show()
                    return true
                }
                val sign = tempSign ?: "C"
                val below = if (key == PrefBounds.KEY_TEMP_MIN) prefs.getTemperatureSetMax(sign) else null
                val above = if (key == PrefBounds.KEY_TEMP_MAX) prefs.getTemperatureSetMin(sign) else null
                // 0 stops nothing: say what it means, the summary does not
                val message = if (key == PrefBounds.KEY_ALARM_TIMER) fragment.getString(R.string.alarm_timer_dialog_message) else pref.summary?.toString()
                NumberInputDialogFragment.show(
                    fm, key, title, message, pref.title?.toString(), pref.text,
                    range.first, range.last, below, above, PrefBounds.reservedFor(key),
                )
            }
            else -> return false
        }
        return true
    }

    /** Applies the results of the dialogs shown by [show] to the preferences of [fragment]; call once, in onCreate. */
    @JvmStatic
    fun listen(fragment: PreferenceFragmentCompat) {
        val fm = fragment.childFragmentManager
        ChoiceDialogFragment.listen(fm, fragment) { key, indices ->
            when (val pref = fragment.findPreference<Preference>(key)) {
                is ListPreference -> {
                    val value = indices.firstOrNull()?.let { pref.entryValues?.getOrNull(it) }?.toString() ?: return@listen
                    if (pref.callChangeListener(value)) pref.value = value
                }
                is MultiSelectListPreference -> {
                    val entryValues = pref.entryValues?.map { it.toString() } ?: return@listen
                    val merged = PrefChoice.merge(pref.values, entryValues, indices)
                    if (merged != pref.values && pref.callChangeListener(merged)) pref.values = merged
                }
            }
        }
        DevicePickerDialog.listenMulti(fm, fragment) { key, idxs ->
            val pref = fragment.findPreference<Preference>(key) as? MultiSelectListPreference ?: return@listenMulti
            val value = HashSet(idxs)
            if (value != pref.values && pref.callChangeListener(value)) pref.values = value
        }
        NumberInputDialogFragment.listen(fm, fragment) { key, value ->
            val pref = fragment.findPreference<Preference>(key) as? EditTextPreference ?: return@listen
            val text = value.toString()
            if (pref.callChangeListener(text)) pref.text = text
        }
    }

    private fun Preference.dialogTitleOrTitle(): CharSequence? =
        (this as? androidx.preference.DialogPreference)?.dialogTitle ?: title
}
