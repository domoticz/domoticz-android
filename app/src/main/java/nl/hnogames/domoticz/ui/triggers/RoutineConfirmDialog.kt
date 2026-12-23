package nl.hnogames.domoticz.ui.triggers

import android.app.Dialog
import android.os.Bundle
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * A yes or no question, or a list to pick from, that survives a rotation. Only "yes" or a pick is reported, with the action
 * and payload given to [show]; for a list it is the payload of the picked item. It has its own result key, so it does not take
 * the listener of another dialog in the same fragment manager.
 */
class RoutineConfirmDialog : AppCompatDialogFragment() {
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
        return builder
            .setMessage(args.getString(MESSAGE))
            .setPositiveButton(args.getString(POSITIVE)) { _, _ -> send(args.getString(PAYLOAD).orEmpty()) }
            .create()
    }

    private fun send(payload: String) {
        parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf(ACTION to requireArguments().getString(ACTION), PAYLOAD to payload))
    }

    companion object {
        private const val REQUEST_KEY = "routine_confirm_result"
        private const val TAG_DIALOG = "routine_confirm"
        private const val ACTION = "action"
        private const val PAYLOAD = "payload"
        private const val TITLE = "title"
        private const val MESSAGE = "message"
        private const val POSITIVE = "positive"
        private const val ITEMS = "items"
        private const val PAYLOADS = "payloads"

        /** [payloads] belong to [items] by position and are stored with the dialog. */
        fun showList(fm: FragmentManager, action: String, title: String, items: List<String>, payloads: List<String>) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG_DIALOG) != null) return
            RoutineConfirmDialog().apply {
                arguments = bundleOf(ACTION to action, TITLE to title, ITEMS to items.toTypedArray(), PAYLOADS to payloads.toTypedArray())
            }.show(fm, TAG_DIALOG)
        }

        fun show(fm: FragmentManager, action: String, payload: String, title: String, message: String, positive: String) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG_DIALOG) != null) return
            RoutineConfirmDialog().apply {
                arguments = bundleOf(ACTION to action, PAYLOAD to payload, TITLE to title, MESSAGE to message, POSITIVE to positive)
            }.show(fm, TAG_DIALOG)
        }

        fun listen(fm: FragmentManager, owner: LifecycleOwner, onYes: (action: String, payload: String) -> Unit) {
            fm.setFragmentResultListener(REQUEST_KEY, owner) { _, b -> onYes(b.getString(ACTION).orEmpty(), b.getString(PAYLOAD).orEmpty()) }
        }
    }
}
