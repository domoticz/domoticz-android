package nl.hnogames.domoticz.ui.sheet

import android.app.Dialog
import androidx.fragment.app.Fragment
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import nl.hnogames.domoticz.ui.message.AppMessages

/**
 * Every bottom sheet of the app. It opens fully: as high as its content, scrolling when that is more than the window.
 * Material would else only show a strip whose height comes from the window's width, which on a wide window is one row.
 */
abstract class AppBottomSheet : BottomSheetDialogFragment() {
    /** A sheet which sets itself up half expanded, and stays so in a tall window. */
    protected open val halfInPortrait: Boolean get() = false

    override fun onStart() {
        super.onStart()
        openSheet(dialog, halfInPortrait)
        AppMessages.sheetShown(this)
    }

    override fun onStop() {
        AppMessages.sheetStopped(this)
        super.onStop()
    }
}

/**
 * Opens a bottom sheet fully, unless it is one which stays half expanded in this window. For onStart and not
 * onCreateDialog: a state saved before a rotation is restored in between. Another kind of dialog is left alone.
 */
internal fun Fragment.openSheet(dialog: Dialog?, halfInPortrait: Boolean) {
    val behavior = (dialog as? BottomSheetDialog)?.behavior ?: return
    val window = resources.configuration
    if (!SheetOpening.expanded(halfInPortrait, window.screenWidthDp, window.screenHeightDp)) return
    behavior.isFitToContents = true
    behavior.skipCollapsed = true
    behavior.state = BottomSheetBehavior.STATE_EXPANDED
}
