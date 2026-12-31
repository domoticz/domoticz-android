package nl.hnogames.domoticz.ui.connection

import java.util.WeakHashMap

/**
 * The lists which the pages have on screen: how old each is, and whether it stayed because Domoticz could not be
 * reached ("stale"). [inView] tells the page the user looks at. Main thread only.
 */
class ShownLists<P : Any>(private val inView: (P) -> Boolean) {
    /** What a page does with an error of its list: tell it, or keep the list, for the first time or again. */
    enum class Failure { TELL, KEPT, KEPT_BEFORE }

    /** [at] must not hold on to the page. [server] is the one the list is of. */
    private class Entry(var at: () -> Long?, var server: String) {
        var stale = false
        var tried = false
    }

    private val pages = WeakHashMap<P, Entry>()

    /** Runs after a change of what [ageInView] may answer. */
    var onChange: (() -> Unit)? = null

    /**
     * The page shows [count] rows of [server] of the time [at], 0 for an unknown one. Only an answer of the server
     * ([fromServer]) ends a stale state; a list from the cache does not.
     */
    fun shown(page: P, count: Int, fromServer: Boolean, server: String, at: () -> Long?) {
        if (count <= 0) return gone(page)
        val entry = pages[page] ?: Entry(at, server).also { pages[page] = it }
        entry.at = at
        if (fromServer || entry.server != server) {
            entry.server = server
            entry.stale = false
            entry.tried = false
        }
        changed()
    }

    fun has(page: P): Boolean = pages.containsKey(page)

    /** The list of the page got [error]. It stays when [KeptList.stays] and it is a list of [server]. */
    fun failed(page: P, error: Throwable?, online: Boolean, hasList: Boolean, server: String): Failure {
        val entry = pages[page]
        if (entry == null || entry.server != server || !KeptList.stays(error, online, hasList)) {
            gone(page)
            return Failure.TELL
        }
        val before = entry.stale
        kept(page)
        return if (before) Failure.KEPT_BEFORE else Failure.KEPT
    }

    /** Whether the list in view is one which stayed. */
    fun staleInView(): Boolean = entryInView()?.stale == true

    fun kept(page: P) {
        val entry = pages[page] ?: return
        entry.stale = true
        changed()
    }

    fun gone(page: P) {
        if (pages.remove(page) != null) changed()
    }

    fun ageInView(): Long? = entryInView()?.at?.invoke()

    /** Whether the page in view is stale and should load again. True once until the server filled it again. */
    fun takeStale(): Boolean {
        val entry = entryInView() ?: return false
        if (!entry.stale || entry.tried) return false
        entry.tried = true
        return true
    }

    /** A load of the page in view starts anyway. */
    fun reloading() {
        entryInView()?.let { if (it.stale) it.tried = true }
    }

    fun changed() {
        onChange?.invoke()
    }

    private fun entryInView(): Entry? = pages.entries.firstOrNull { inView(it.key) }?.value
}
