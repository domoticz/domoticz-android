package nl.hnogames.domoticz.navigation

/** Changes to the stored "show_nav_items" selection when the drawer gets a new entry. */
object NavSelectionMigration {
    /**
     * [stored] with [title] added, or null when nothing changes: no selection stored (all entries show), an empty
     * one (the app starts over with all entries) or one that already has [title].
     */
    @JvmStatic
    fun addEntry(stored: Set<String>?, title: String): Set<String>? {
        if (stored == null || stored.isEmpty() || title in stored) return null
        return stored + title
    }
}
