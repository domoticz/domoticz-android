package nl.hnogames.domoticz.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerDestinationsTest {
    private val names = listOf("Dashboard", "Switches", "Scenes", "Temperature", "Weather", "Utilities", "Energy", "Plans", "Cameras")
    private val fragments = listOf("Dashboard", "Switches", "Scenes", "Temperature", "Weather", "Utilities", "Energy", "Plans", "Cameras")
        .map { "nl.hnogames.domoticz.fragments.$it" }
    private val icons = (100..108).toList()
    private val all = names.toSet()
    private val full = NavCaps(true, true, true, true, true, true, 2)

    private fun build(caps: NavCaps = full, visible: Set<String> = all) =
        DrawerDestinations.build(names, fragments, icons, visible, caps)

    private fun titles(groups: List<List<NavEntry>>) = groups.map { g -> g.map { it.title } }

    @Test
    fun noConfigGivesNoItems() {
        assertEquals(emptyList<List<NavEntry>>(), build(full.copy(configLoaded = false)))
    }

    @Test
    fun groupsAndOrder() {
        assertEquals(
            listOf(
                listOf("Dashboard", "Switches", "Scenes"),
                listOf("Temperature", "Weather"),
                listOf("Utilities", "Energy", "Plans", "Cameras")
            ),
            titles(build())
        )
    }

    @Test
    fun entriesCarryFragmentAndIcon() {
        val e = build()[1][0]
        assertEquals(NavEntry(3, "Temperature", fragments[3], 103), e)
    }

    @Test
    fun eachFlagHidesItsEntry() {
        assertEquals(false, titles(build(full.copy(lights = false))).flatten().contains("Switches"))
        assertEquals(false, titles(build(full.copy(scenes = false))).flatten().contains("Scenes"))
        assertEquals(false, titles(build(full.copy(temp = false))).flatten().contains("Temperature"))
        assertEquals(false, titles(build(full.copy(weather = false))).flatten().contains("Weather"))
        assertEquals(false, titles(build(full.copy(utility = false))).flatten().contains("Utilities"))
        assertEquals(false, titles(build(full.copy(utility = false))).flatten().contains("Energy"))
    }

    @Test
    fun energyIsInTheThirdGroupAfterUtilities() {
        assertEquals(listOf("Utilities", "Energy", "Plans", "Cameras"), titles(build())[2])
        val noUtility = titles(build(full.copy(utility = false)))
        assertEquals(listOf("Plans", "Cameras"), noUtility[2])
    }

    @Test
    fun plansIsAlwaysShown() {
        val caps = NavCaps(true, false, false, false, false, false, null)
        assertEquals(listOf(listOf("Dashboard"), listOf("Plans")), titles(build(caps)))
    }

    @Test
    fun camerasNeedRightsOfTwoOrMore() {
        assertEquals(false, titles(build(full.copy(userRights = null))).flatten().contains("Cameras"))
        assertEquals(false, titles(build(full.copy(userRights = 1))).flatten().contains("Cameras"))
        assertEquals(true, titles(build(full.copy(userRights = 2))).flatten().contains("Cameras"))
        assertEquals(true, titles(build(full.copy(userRights = 3))).flatten().contains("Cameras"))
    }

    @Test
    fun noEmptyGroups() {
        val caps = full.copy(temp = false, weather = false, userRights = 0)
        val groups = build(caps)
        assertEquals(2, groups.size)
        assertTrue(groups.all { it.isNotEmpty() })
        assertEquals(emptyList<List<NavEntry>>(), build(full.copy(userRights = 0), visible = emptySet()))
    }

    @Test
    fun idsStayStableWhenEntriesAreHidden() {
        val groups = build(visible = all - "Switches" - "Weather")
        val ids = groups.flatten().associate { it.title to it.id }
        assertEquals(0, ids["Dashboard"])
        assertEquals(2, ids["Scenes"])
        assertEquals(5, ids["Utilities"])
        assertEquals(6, ids["Energy"])
        assertEquals(8, ids["Cameras"])
    }

    @Test
    fun idForFragment() {
        val groups = build()
        assertEquals(7, DrawerDestinations.idForFragment(groups, fragments[7]))
        assertEquals(6, DrawerDestinations.idForFragment(groups, fragments[6]))
        assertNull(DrawerDestinations.idForFragment(groups, "nl.hnogames.domoticz.fragments.Loading"))
        assertNull(DrawerDestinations.idForFragment(groups, "nl.hnogames.domoticz.fragments.Error"))
        assertNull(DrawerDestinations.idForFragment(groups, "something.Else"))
        assertNull(DrawerDestinations.idForFragment(groups, null))
    }

    @Test
    fun aHiddenDestinationHasNoId() {
        val groups = build(full.copy(lights = false))
        assertNull(DrawerDestinations.idForFragment(groups, fragments[1]))
        assertNull(DrawerDestinations.idForFragment(build(visible = all - "Plans"), fragments[7]))
    }
}
