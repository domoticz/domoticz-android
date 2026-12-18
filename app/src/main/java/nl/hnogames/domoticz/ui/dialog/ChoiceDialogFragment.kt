package nl.hnogames.domoticz.ui.dialog

import android.app.Dialog
import android.os.Bundle
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LifecycleOwner
import nl.hnogames.domoticz.R
import java.util.function.Consumer
import java.util.function.IntConsumer

/**
 * A Material 3 choice dialog that survives a rotation: a radio list that reports the tapped entry at once ([show] with multi = false), or a
 * checkbox list with OK / Cancel that can require a minimum of checked entries. Items, selection and title are in the arguments, the
 * current checks in the saved state, so a rotation brings it back as it was and never a second one.
 *
 * It reports through the fragment result [REQUEST_KEY] (see [listen]) with [RESULT_TAG] (the tag given to [show]) and [RESULT_INDICES]
 * (the picked index, or the checked indices ascending). Back, a tap outside and Cancel report nothing.
 */
class ChoiceDialogFragment : AppCompatDialogFragment() {
    private var state: BooleanArray = BooleanArray(0)

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        val items = (args.getStringArray(ARG_ITEMS) ?: emptyArray()).toList()
        val multi = args.getBoolean(ARG_MULTI)
        val selected = args.getIntArray(ARG_SELECTED) ?: IntArray(0)
        val tag = args.getString(ARG_TAG).orEmpty()
        val title = args.getString(ARG_TITLE)
        val ctx = requireContext()
        if (!multi) {
            return DialogFactory.buildSingleChoiceImmediate(ctx, title, items, selected.firstOrNull() ?: -1, IntConsumer { send(tag, intArrayOf(it)) }).forFragment()
        }
        state = savedInstanceState?.getBooleanArray(STATE_CHECKED)?.takeIf { it.size == items.size }
            ?: BooleanArray(items.size).also { s -> selected.forEach { if (it in s.indices) s[it] = true } }
        return DialogFactory.buildMultiChoice(
            ctx, title, items, state, getString(R.string.ok), getString(R.string.cancel), args.getInt(ARG_MIN_CHECKED),
            Consumer { checked -> send(tag, checked.indices.filter { checked[it] }.toIntArray()) },
        ).forFragment()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBooleanArray(STATE_CHECKED, state)
    }

    private fun send(tag: String, values: IntArray) {
        parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf(RESULT_TAG to tag, RESULT_INDICES to values))
    }

    companion object {
        const val REQUEST_KEY = "choice_dialog_result"
        const val RESULT_TAG = "tag"
        const val RESULT_INDICES = "indices"
        private const val ARG_TAG = "tag"
        private const val ARG_TITLE = "title"
        private const val ARG_ITEMS = "items"
        private const val ARG_SELECTED = "selected"
        private const val ARG_MULTI = "multi"
        private const val ARG_MIN_CHECKED = "min_checked"
        private const val STATE_CHECKED = "checked"

        /**
         * Shows the dialog in [fm] under [tag] (also the tag of its result). [selected] are the indices to mark; with [multi] the OK button
         * needs [minChecked] checks. Returns false when it could not be shown now (the state is saved); true when it is shown or one with
         * this tag is open already.
         */
        @JvmStatic
        @JvmOverloads
        fun show(fm: FragmentManager, tag: String, title: String?, items: List<String>, selected: IntArray, multi: Boolean, minChecked: Int = 0): Boolean {
            if (fm.findFragmentByTag(tag) != null) return true
            if (fm.isStateSaved) return false
            ChoiceDialogFragment().apply {
                arguments = bundleOf(
                    ARG_TAG to tag, ARG_TITLE to title, ARG_ITEMS to items.toTypedArray(), ARG_SELECTED to selected,
                    ARG_MULTI to multi, ARG_MIN_CHECKED to minChecked,
                )
            }.show(fm, tag)
            return true
        }

        /** [onResult] (tag, indices) for every result of a dialog shown in [fm]; also one given while [owner] was away, after a rotation. */
        @JvmStatic
        fun listen(fm: FragmentManager, owner: LifecycleOwner, onResult: (String, IntArray) -> Unit) {
            fm.setFragmentResultListener(REQUEST_KEY, owner) { _, b ->
                onResult(b.getString(RESULT_TAG).orEmpty(), b.getIntArray(RESULT_INDICES) ?: IntArray(0))
            }
        }
    }
}
