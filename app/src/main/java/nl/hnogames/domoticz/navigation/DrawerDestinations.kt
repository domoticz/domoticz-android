package nl.hnogames.domoticz.navigation

/** One destination in the navigation drawer. [id] is the index in the full drawer_fragments array. */
data class NavEntry(val id: Int, val title: String, val fragment: String, val iconRes: Int)

/**
 * The server configuration flags that decide which destinations are shown.
 * [userRights] is the rights level of the logged in user, or null when unknown.
 */
data class NavCaps(
    val configLoaded: Boolean,
    val lights: Boolean,
    val scenes: Boolean,
    val temp: Boolean,
    val weather: Boolean,
    val utility: Boolean,
    val userRights: Int?
)

object DrawerDestinations {
    private const val MIN_CAMERA_RIGHTS = 2

    /**
     * Builds the drawer groups: Dashboard/Switches/Scenes, Temperature/Weather, Utilities/Energy/Plans (plus
     * Cameras when the user rights allow it). Empty groups are left out. Entries keep the order of the arrays; ids refer to the
     * full arrays so they stay stable when entries are hidden.
     */
    @JvmStatic
    fun build(
        allTitles: List<String>,
        allFragments: List<String>,
        allIcons: List<Int>,
        visibleTitles: Set<String>,
        caps: NavCaps
    ): List<List<NavEntry>> {
        if (!caps.configLoaded) return emptyList()

        val count = minOf(allTitles.size, allFragments.size, allIcons.size)
        val entries = (0 until count)
            .filter { allTitles[it] in visibleTitles }
            .map { NavEntry(it, allTitles[it], allFragments[it], allIcons[it]) }

        fun group(predicate: (String) -> Boolean) = entries.filter { predicate(it.fragment) }

        val groups = listOf(
            group {
                it.contains("fragments.Dashboard") ||
                    (it.contains("fragments.Switch") && caps.lights) ||
                    (it.contains("fragments.Scene") && caps.scenes)
            },
            group {
                (it.contains("fragments.Temperature") && caps.temp) ||
                    (it.contains("fragments.Weather") && caps.weather)
            },
            group {
                it.contains("fragments.Plans") ||
                    (it.contains("fragments.Utilities") && caps.utility) ||
                    (it.contains("fragments.Energy") && caps.utility) ||
                    (it.contains("fragments.Camera") && (caps.userRights ?: -1) >= MIN_CAMERA_RIGHTS)
            }
        )
        return groups.filter { it.isNotEmpty() }
    }

    /** The id of the destination showing [className], or null (Loading, Error, unknown, hidden). */
    @JvmStatic
    fun idForFragment(groups: List<List<NavEntry>>, className: String?): Int? =
        groups.asSequence().flatten().firstOrNull { it.fragment == className }?.id
}

/** One menu item to add to the drawer: [groupId] and [order] are the values passed to Menu.add. */
data class PlannedItem(val groupId: Int, val itemId: Int, val order: Int, val entry: NavEntry)

object DrawerMenuPlan {
    /**
     * Flattens the groups into menu items. MenuBuilder sorts all items by order across groups, so the
     * order is one running counter over every group; group ids (1-based) only drive the dividers.
     */
    @JvmStatic
    fun plan(groups: List<List<NavEntry>>): List<PlannedItem> {
        var order = 0
        return groups.flatMapIndexed { index, group ->
            group.map { PlannedItem(index + 1, it.id, order++, it) }
        }
    }
}
