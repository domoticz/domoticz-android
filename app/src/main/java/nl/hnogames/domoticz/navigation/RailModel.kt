package nl.hnogames.domoticz.navigation

/** One button of the icon rail; [divider] is set on the first button of a later group. */
data class RailItem(val entry: NavEntry, val divider: Boolean)

/** Pure: the rail shows what the drawer shows, from the same plan. */
object RailModel {
    @JvmStatic
    fun of(groups: List<List<NavEntry>>): List<RailItem> {
        val plan = DrawerMenuPlan.plan(groups)
        return plan.mapIndexed { i, item -> RailItem(item.entry, i > 0 && plan[i - 1].groupId != item.groupId) }
    }
}
