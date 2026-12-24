package nl.hnogames.domoticz.ui.routines

import android.app.Dialog
import android.content.res.Resources
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.UUID

/**
 * A yes or no question, or a list to pick from, that survives a rotation. Only "yes" or a pick is reported, with the action
 * and payload given to [show]; for a list it is the payload of the picked item. It has its own result key, so it does not take
 * the listener of another dialog in the same fragment manager. Each action has a tag of its own ([tagOf]): a dialog that was
 * just answered is still there when the question that follows is shown, and must not stand in its way.
 *
 * Cancel has the focus. A question shown with `freshOnly` is not answered after the process died: it goes away, and is
 * asked again when the user does what led to it again.
 */
class RoutineConfirmDialog : AppCompatDialogFragment() {
    /** A question of an earlier process that may not be answered any more. */
    private val stale: Boolean
        get() = requireArguments().getString(PROCESS)?.let { it != process } == true

    override fun onStart() {
        super.onStart()
        if (stale) {
            dismissAllowingStateLoss()
            return
        }
        // the answer a key press gives is "cancel"
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply {
            isFocusableInTouchMode = true
            requestFocus()
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(args.getString(TITLE))
            .setNegativeButton(android.R.string.cancel, null)
        val items = args.getStringArray(ITEMS)
        if (items != null) {
            val payloads = args.getStringArray(PAYLOADS)
            return builder.setItems(items) { _, index -> send(payloads?.getOrNull(index).orEmpty()) }.create()
        }
        if (args.getBoolean(NOTICE)) {
            builder.setNegativeButton(null, null)
            isCancelable = false
        }
        return builder
            .setMessage(args.getString(MESSAGE))
            .setPositiveButton(args.getString(POSITIVE)) { _, _ -> send(args.getString(PAYLOAD).orEmpty()) }
            .create()
    }

    private fun send(payload: String) {
        if (stale) return
        parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf(ACTION to requireArguments().getString(ACTION), PAYLOAD to payload))
    }

    companion object {
        private const val REQUEST_KEY = "routine_confirm_result"
        private const val TAG_DIALOG = "routine_confirm"
        private const val ACTION_NOTICE = "notice"
        private const val ACTION = "action"
        private const val PAYLOAD = "payload"
        private const val TITLE = "title"
        private const val MESSAGE = "message"
        private const val POSITIVE = "positive"
        private const val ITEMS = "items"
        private const val PAYLOADS = "payloads"
        private const val NOTICE = "notice"
        private const val PROCESS = "process"

        /** Another in every process. */
        private val process = UUID.randomUUID().toString()

        /** The fragment tag of the question for [action]; the same question is not shown twice. */
        fun tagOf(action: String) = "$TAG_DIALOG:$action"

        /** False when it could not be shown: the state is saved already, or the same question is still up. */
        private fun free(fm: FragmentManager, action: String) = !fm.isStateSaved && fm.findFragmentByTag(tagOf(action)) == null

        /** Whether a dialog of this kind is up or on its way. Not for use inside a fragment transaction. */
        fun isUp(fm: FragmentManager): Boolean {
            fm.executePendingTransactions()
            return fm.fragments.any { it is RoutineConfirmDialog }
        }

        /** [payloads] belong to [items] by position and are stored with the dialog. */
        fun showList(fm: FragmentManager, action: String, title: String, items: List<String>, payloads: List<String>) {
            if (!free(fm, action)) return
            RoutineConfirmDialog().apply {
                arguments = bundleOf(ACTION to action, TITLE to title, ITEMS to items.toTypedArray(), PAYLOADS to payloads.toTypedArray())
            }.show(fm, tagOf(action))
        }

        /** True when the question was shown; false when the caller has to ask again later. */
        @JvmStatic
        @JvmOverloads
        fun show(
            fm: FragmentManager, action: String, payload: String, title: String, message: String, positive: String,
            freshOnly: Boolean = false,
        ): Boolean {
            if (!free(fm, action)) return false
            RoutineConfirmDialog().apply {
                arguments = bundleOf(ACTION to action, PAYLOAD to payload, TITLE to title, MESSAGE to message, POSITIVE to positive)
                if (freshOnly) requireArguments().putString(PROCESS, process)
            }.show(fm, tagOf(action))
            return true
        }

        /** Something to read, with one button that is reported as a yes. It cannot be closed another way. */
        @JvmStatic
        fun notice(fm: FragmentManager, title: String, message: String) {
            if (!free(fm, ACTION_NOTICE)) return
            RoutineConfirmDialog().apply {
                arguments = bundleOf(
                    TITLE to title, MESSAGE to message, POSITIVE to Resources.getSystem().getString(android.R.string.ok),
                    NOTICE to true,
                )
            }.show(fm, tagOf(ACTION_NOTICE))
        }

        @JvmStatic
        fun listen(fm: FragmentManager, owner: LifecycleOwner, onYes: (action: String, payload: String) -> Unit) {
            fm.setFragmentResultListener(REQUEST_KEY, owner) { _, b -> onYes(b.getString(ACTION).orEmpty(), b.getString(PAYLOAD).orEmpty()) }
        }
    }
}
