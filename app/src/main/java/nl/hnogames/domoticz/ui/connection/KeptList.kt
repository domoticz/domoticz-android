package nl.hnogames.domoticz.ui.connection

import android.view.View
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import nl.hnogames.domoticz.utils.ListCache
import nl.hnogames.domoticzapi.Utils.RequestRules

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
        val failure = pages.failed(page, error, online, list?.adapter != null, server(page))
        if (list == null || failure == ShownLists.Failure.TELL) return false
        swipe?.isRefreshing = false
        hideError(page)
        list.visibility = View.VISIBLE
        ConnectionMonitor.listKept()
        val activity = page.activity
        // no bar on this screen: told once, not on every refresh
        if (failure == ShownLists.Failure.KEPT && activity != null && activity !is MainActivity) {
            val at = pages.ageInView() ?: return true
            val text = activity.getString(R.string.connection_unreachable) + "\n" +
                ConnectionBar.age(activity, at, true)
            AppMessages.show(activity, AppMessage(text, MessageKind.INFO, true))
        }
        return true
    }

    /** For a page which keeps its list by itself, when its load got no answer. */
    fun unanswered(page: Fragment) {
        pages.kept(page)
        ConnectionMonitor.listKept()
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
        pages.shown(page, count, fromServer, server(page), at)
    }

    private fun server(page: Fragment): String = page.context?.let { ListCache.key(it, "") }.orEmpty()

    private fun hideError(page: Fragment) {
        page.view?.findViewById<View>(R.id.errorLayout)?.visibility = View.GONE
    }
}
