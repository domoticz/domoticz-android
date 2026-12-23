package nl.hnogames.domoticz.ui.triggers

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.TriggerKind

/** What the edit screen tells the screen that shows it (the hub). */
interface TriggerHubHost {
    /** The stored entry changed: reload the list. */
    fun onTriggerChanged()

    /** The entry was deleted; the host offers the undo. */
    fun onTriggerDeleted(removed: TriggerRemoved, name: String)

    /** "Make this a routine" was chosen for the entry. */
    fun onMakeRoutine(kind: TriggerKind, key: TriggerKey)
}

/** The host of [fragment]: the closest parent fragment or the activity that implements [TriggerHubHost]. */
internal fun hubHostOf(fragment: Fragment): TriggerHubHost? =
    generateSequence(fragment.parentFragment) { it.parentFragment }.filterIsInstance<TriggerHubHost>().firstOrNull()
        ?: fragment.activity as? TriggerHubHost

/**
 * Bottom sheet around [TriggerDetailFragment]. The detail is a separate fragment so a later two-pane layout can host it
 * without the sheet. Everything it shows is saved at once, so closing the sheet never loses an edit.
 */
class TriggerEditSheet : BottomSheetDialogFragment() {
    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_trigger_edit, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (savedInstanceState == null) {
            val args = requireArguments()
            childFragmentManager.beginTransaction()
                .replace(
                    R.id.trigger_detail_container,
                    TriggerDetailFragment.newInstance(TriggerKind.valueOf(args.getString(ARG_KIND)!!), TriggerKey(args.getString(ARG_ID), args.getInt(ARG_OCC))),
                )
                .commit()
        }
    }

    companion object {
        private const val ARG_KIND = "kind"
        private const val ARG_ID = "id"
        private const val ARG_OCC = "occurrence"
        const val TAG = "trigger_edit_sheet"

        fun show(fm: FragmentManager, kind: TriggerKind, key: TriggerKey) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            TriggerEditSheet().apply {
                arguments = androidx.core.os.bundleOf(ARG_KIND to kind.name, ARG_ID to key.id, ARG_OCC to key.occurrence)
            }.show(fm, TAG)
        }
    }
}
