package nl.hnogames.domoticz.ui.connection

import java.util.WeakHashMap

/**
 * The lists which the pages have on screen: how old each is, and whether it stayed because Domoticz could not be
 * reached ("stale"). [inView] tells the page the user looks at. Main thread only.
 */
class ShownLists<P : Any>(private val inView: (P) -> Boolean) {
    /** [at] must not hold on to the page. */
    private class Entry(var at: () -> Long?) {
        var stale = false
        var tried = false
    }

    private val pages = WeakHashMap<P, Entry>()

    /** Runs after a change of what [ageInView] may answer. */
    var onChange: (() -> Unit)? = null

    /**
     * The page shows [count] rows of the time [at]. Only an answer of the server ([fromServer]) ends a stale state; a
     * list from the cache does not.
     */
    fun shown(page: P, count: Int, fromServer: Boolean, at: () -> Long?) {
        if (count <= 0) return gone(page)
        val entry = pages[page] ?: Entry(at).also { pages[page] = it }
        entry.at = at
        if (fromServer) {
            entry.stale = false
            entry.tried = false
        }
        changed()
    }

    fun has(page: P): Boolean = pages.containsKey(page)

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
