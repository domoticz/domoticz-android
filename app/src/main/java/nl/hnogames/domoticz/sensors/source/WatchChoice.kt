package nl.hnogames.domoticz.sensors.source

/** A watch which is connected now. */
class FoundWatch(val id: String, val name: String, val hasApp: Boolean) {
    /** Without the id and the name: they are not for a log. */
    override fun toString() = "FoundWatch"
}

/** The search for the watches of a page. */
sealed class WatchSearch {
    object Looking : WatchSearch()

    /** Play services did not tell. */
    object Failed : WatchSearch()

    class Found(val watches: List<FoundWatch>) : WatchSearch()
}

/** What the row which chooses the watch says. */
sealed class WatchLine {
    object Looking : WatchLine()
    object Failed : WatchLine()
    object NoneFound : WatchLine()

    /** The chosen watch is not among those found. */
    object Away : WatchLine()

    /** Several watches, none chosen and none with the app. */
    object Unchosen : WatchLine()

    /** The watch with the id [id] is used. */
    data class Uses(val id: String) : WatchLine() {
        override fun toString() = "Uses"
    }
}

/** Which of several watches is used. */
object WatchChoice {
    /**
     * The watch to ask: the [chosen] one and no other, so that the values of two watches never end up on one device.
     * Without a choice the one with the lowest id among the [connected] ones with the app, which is the only one then:
     * with more, [keeps] makes it the choice first.
     */
    fun node(chosen: String?, connected: Set<String>, capable: Set<String>): String? =
        connected.filter { it in capable && (chosen == null || it == chosen) }.minOrNull()

    /**
     * The watch to store as the chosen one, or null. That is once more than one is connected and none is chosen: the
     * one used before, so that one which joins does not take over, else the one [node] gives. From then on another is
     * only used when the user chooses it. A single watch is used without that, so that a new one which replaces the
     * old one is just used.
     */
    fun keeps(chosen: String?, lastUsed: String?, connected: Set<String>, capable: Set<String>): String? =
        if (chosen != null || connected.size < 2) null else lastUsed ?: node(null, connected, capable)

    /** Null when there is nothing to choose: at most one watch, and no choice of another one. */
    fun line(chosen: String?, search: WatchSearch?): WatchLine? {
        if (search !is WatchSearch.Found) {
            if (chosen == null) return null
            return if (search == WatchSearch.Failed) WatchLine.Failed else WatchLine.Looking
        }
        val watches = search.watches
        val away = chosen != null && watches.none { it.id == chosen }
        if (watches.size < 2 && !away) return null
        if (watches.isEmpty()) return WatchLine.NoneFound
        if (away) return WatchLine.Away
        return selected(chosen, watches)?.let { WatchLine.Uses(it) } ?: WatchLine.Unchosen
    }

    /** The id of the watch which is used now; null when none of [watches] is. */
    fun selected(chosen: String?, watches: List<FoundWatch>): String? =
        node(chosen, watches.map { it.id }.toSet(), watches.filter { it.hasApp || it.id == chosen }.map { it.id }.toSet())

    /** The names to show by id, in the order of the ids; equal names are numbered. */
    fun names(watches: List<FoundWatch>, unnamed: String): Map<String, String> {
        val seen = HashMap<String, Int>()
        return watches.sortedBy { it.id }.associate { watch ->
            val name = watch.name.ifBlank { unnamed }
            val count = (seen[name] ?: 0) + 1
            seen[name] = count
            watch.id to if (count == 1) name else "$name ($count)"
        }
    }
}
