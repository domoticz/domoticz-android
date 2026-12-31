package nl.hnogames.domoticz.ui.connection

import android.text.format.DateUtils
import android.view.View
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import nl.hnogames.domoticzapi.Utils.RequestRules
import java.text.DateFormat

/** A list page keeps its list, with the time of it, while Domoticz cannot be reached. */
object KeptList {
    @Suppress("DEPRECATION")
    val pages = ShownLists<Fragment> { it.isAdded && it.isResumed && it.userVisibleHint }

    /**
     * Whether the list stays after [error]: there is one, and the server said nothing. A reply, also a refusal or an
     * error, is told as before.
     */
    fun stays(error: Throwable?, online: Boolean, hasList: Boolean): Boolean =
        hasList && (!online || RequestRules.wasAnswered(error) == false)

    /** Keeps the list on screen; false when the page has to tell [error] itself. */
    @JvmStatic
    fun keep(page: Fragment, list: RecyclerView?, swipe: SwipeRefreshLayout?, error: Throwable?, online: Boolean): Boolean {
        if (list?.adapter == null || !stays(error, online, pages.has(page))) {
            pages.gone(page)
            return false
        }
        swipe?.isRefreshing = false
        hideError(page)
        list.visibility = View.VISIBLE
        pages.kept(page)
        val activity = page.activity
        if (activity is MainActivity) ConnectionMonitor.listKept()
        else if (activity != null) {
            // no bar on this screen
            val at = pages.ageInView() ?: return true
            val time = DateUtils.formatSameDayTime(at, System.currentTimeMillis(), DateFormat.MEDIUM, DateFormat.SHORT)
            val text = activity.getString(R.string.connection_unreachable) + "\n" +
                activity.getString(R.string.connection_last_update, time)
            AppMessages.show(activity, AppMessage(text, MessageKind.INFO, true))
        }
        return true
    }

    /** The page shows [rows] from the cache, saved at [savedAt]. */
    @JvmStatic
    fun cached(page: Fragment, rows: Collection<*>, savedAt: Long) = show(page, rows.size, false) { savedAt }

    /** The page shows [rows] which the server just sent. */
    @JvmStatic
    fun fresh(page: Fragment, rows: Collection<*>?) {
        val now = System.currentTimeMillis()
        show(page, rows?.size ?: 0, true) { now }
    }

    /** For a page which knows the age of its list itself; [at] must not hold on to the page. */
    fun show(page: Fragment, count: Int, fromServer: Boolean, at: () -> Long?) {
        if (count > 0) hideError(page)
        pages.shown(page, count, fromServer, at)
    }

    private fun hideError(page: Fragment) {
        page.view?.findViewById<View>(R.id.errorLayout)?.visibility = View.GONE
    }
}
