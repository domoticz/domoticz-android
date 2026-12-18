package nl.hnogames.domoticz.ui.dialog

import android.app.Dialog
import android.os.Bundle
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LifecycleOwner
import nl.hnogames.domoticz.R
import java.util.function.IntConsumer

/**
 * A Material 3 number dialog that survives a rotation (see [DialogFactory.buildInputNumber]). The bounds, the value of the other end of a
 * pair and the refused values are in the arguments; the text the user typed is restored with the dialog's own view state, so a rotation
 * brings it back as it was and never a second one.
 *
 * It reports through the fragment result [REQUEST_KEY] (see [listen]) with [RESULT_TAG] (the tag given to [show]) and [RESULT_VALUE],
 * only for a valid number. Back, a tap outside and Cancel report nothing.
 */
class NumberInputDialogFragment : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        val tag = args.getString(ARG_TAG).orEmpty()
        return DialogFactory.buildInputNumber(
            requireContext(),
            args.getString(ARG_TITLE),
            args.getString(ARG_MESSAGE),
            args.getString(ARG_HINT),
            args.getString(ARG_PREFILL),
            getString(R.string.ok),
            getString(R.string.cancel),
            args.getInt(ARG_MIN),
            args.getInt(ARG_MAX),
            IntConsumer { parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf(RESULT_TAG to tag, RESULT_VALUE to it)) },
            if (args.containsKey(ARG_BELOW)) args.getInt(ARG_BELOW) else null,
            if (args.containsKey(ARG_ABOVE)) args.getInt(ARG_ABOVE) else null,
            args.getIntArray(ARG_RESERVED)?.toSet().orEmpty(),
        ).forFragment()
    }

    companion object {
        const val REQUEST_KEY = "number_input_dialog_result"
        const val RESULT_TAG = "tag"
        const val RESULT_VALUE = "value"
        private const val ARG_TAG = "tag"
        private const val ARG_TITLE = "title"
        private const val ARG_MESSAGE = "message"
        private const val ARG_HINT = "hint"
        private const val ARG_PREFILL = "prefill"
        private const val ARG_MIN = "min"
        private const val ARG_MAX = "max"
        private const val ARG_BELOW = "below"
        private const val ARG_ABOVE = "above"
        private const val ARG_RESERVED = "reserved"

        /**
         * Shows the dialog in [fm] under [tag] (also the tag of its result) for a number in [min]..[max]; [mustBeBelow] / [mustBeAbove] are
         * exclusive bounds from another value, [reserved] values are refused. Returns false when it could not be shown now (the state is
         * saved); true when it is shown or one with this tag is open already.
         */
        @JvmStatic
        @JvmOverloads
        fun show(
            fm: FragmentManager, tag: String, title: String?, message: String?, hint: String?, prefill: String?,
            min: Int, max: Int, mustBeBelow: Int? = null, mustBeAbove: Int? = null, reserved: Set<Int> = emptySet(),
        ): Boolean {
            if (fm.findFragmentByTag(tag) != null) return true
            if (fm.isStateSaved) return false
            NumberInputDialogFragment().apply {
                arguments = bundleOf(
                    ARG_TAG to tag, ARG_TITLE to title, ARG_MESSAGE to message, ARG_HINT to hint, ARG_PREFILL to prefill,
                    ARG_MIN to min, ARG_MAX to max, ARG_RESERVED to reserved.toIntArray(),
                ).also { b ->
                    mustBeBelow?.let { b.putInt(ARG_BELOW, it) }
                    mustBeAbove?.let { b.putInt(ARG_ABOVE, it) }
                }
            }.show(fm, tag)
            return true
        }

        /** [onResult] (tag, value) for every result of a dialog shown in [fm]; also one given while [owner] was away, after a rotation. */
        @JvmStatic
        fun listen(fm: FragmentManager, owner: LifecycleOwner, onResult: (String, Int) -> Unit) {
            fm.setFragmentResultListener(REQUEST_KEY, owner) { _, b ->
                onResult(b.getString(RESULT_TAG).orEmpty(), b.getInt(RESULT_VALUE))
            }
        }
    }
}
