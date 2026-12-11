package nl.hnogames.domoticz.ui.device.detail

import android.util.Log
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import java.util.Collections
import java.util.WeakHashMap

/**
 * Adds a sheet to a page's child fragment manager at once, so the open check of a second tap sees it. Called from
 * inside a running fragment transaction the immediate add is refused; the sheet is then queued, and a second request
 * is ignored until the queued add has run. Main thread only.
 */
object SheetShow {
    private const val LOG_TAG = "SheetShow"
    private val queued: MutableSet<FragmentManager> = Collections.newSetFromMap(WeakHashMap())

    /** Whether a sheet with [tag] is open or waits to be added on [fm]. */
    @JvmStatic
    fun isOpen(fm: FragmentManager, tag: String): Boolean = fm in queued || fm.findFragmentByTag(tag) != null

    /** Shows [sheet] unless [isOpen]. */
    @JvmStatic
    fun show(fm: FragmentManager, sheet: DialogFragment, tag: String) {
        if (isOpen(fm, tag)) return
        try {
            sheet.showNow(fm, tag)
        } catch (e: IllegalStateException) {
            // an exception from the sheet's own lifecycle (it is added by then) is not ours to hide
            if (sheet.isAdded) throw e
            Log.w(LOG_TAG, "show of $tag queued: ${e.message}", e)
            sheet.show(fm, tag)
            queued.add(fm) // only once the add was accepted: a refused one must not block the next request
            fm.beginTransaction().runOnCommit { queued.remove(fm) }.commit()
        }
    }
}
