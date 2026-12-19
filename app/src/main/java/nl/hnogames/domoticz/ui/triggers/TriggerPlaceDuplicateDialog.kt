package nl.hnogames.domoticz.ui.triggers

import android.app.Dialog
import android.os.Bundle
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import nl.hnogames.domoticz.R

/**
 * "A place with this location and radius already exists. Add anyway?" As a fragment, so a rotation keeps it. Only "Add anyway" reports
 * (see [listen]); Cancel, back and a tap outside report nothing, and the add flow stays where it is.
 */
class TriggerPlaceDuplicateDialog : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.trigger_place_duplicate_title)
            .setMessage(R.string.trigger_place_duplicate_message)
            .setPositiveButton(R.string.trigger_place_duplicate_add) { _, _ -> parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf()) }
            .setNegativeButton(R.string.cancel, null)
            .create()

    companion object {
        private const val REQUEST_KEY = "place_duplicate_result"
        private const val TAG = "place_duplicate_dialog"

        fun show(fm: FragmentManager) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            TriggerPlaceDuplicateDialog().show(fm, TAG)
        }

        fun listen(fm: FragmentManager, owner: LifecycleOwner, onAdd: () -> Unit) {
            fm.setFragmentResultListener(REQUEST_KEY, owner) { _, _ -> onAdd() }
        }
    }
}
