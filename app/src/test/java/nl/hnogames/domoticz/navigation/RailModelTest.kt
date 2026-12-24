package nl.hnogames.domoticz.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RailModelTest {
    private val fragments = listOf(
        "Dashboard", "Switch", "Scene", "Temperature", "Weather", "Utilities", "Energy", "Plans", "Camera",
    ).map { "nl.hnogames.domoticz.fragments.$it" }
    private val titles = fragments.map { it.substringAfterLast('.') }
    private val icons = List(fragments.size) { it + 1 }

    private fun groups(visible: List<String> = titles, rights: Int? = 2, loaded: Boolean = true) = DrawerDestinations.build(
        titles, fragments, icons, visible.toSet(), NavCaps(loaded, true, true, true, true, true, rights),
    )

    private fun check(groups: List<List<NavEntry>>) {
        val plan = DrawerMenuPlan.plan(groups)
        val rail = RailModel.of(groups)
        assertEquals(plan.map { it.entry }, rail.map { it.entry })
        assertEquals((groups.size - 1).coerceAtLeast(0), rail.count { it.divider })
        assertEquals(groups.drop(1).map { it.first() }, rail.filter { it.divider }.map { it.entry })
    }

    @Test fun theRailListsWhatTheDrawerLists() {
        check(groups())
        check(groups(visible = listOf("Dashboard", "Plans")))
        check(groups(rights = 0))
        check(groups(loaded = false))
        assertEquals(9, RailModel.of(groups()).size)
        assertTrue(RailModel.of(groups(rights = 0)).none { it.entry.title == "Camera" })
    }

    @Test fun theRailDrawablesExist() {
        for (name in listOf("menu_24px", "menu_open_24px", "account_24px", "settings_24px", "nav_rail_item_background")) {
            assertTrue(name, File("src/main/res/drawable/$name.xml").exists())
        }
    }
}
