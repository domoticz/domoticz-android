package nl.hnogames.domoticz.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerAccountsTest {
    private val names = listOf("Home", "Cabin")

    @Test
    fun serversHiddenWhenMultiServerIsOff() {
        assertEquals(emptyList<ServerRow>(), DrawerAccounts.servers(names, 0, false))
    }

    @Test
    fun serversHiddenWithASingleServer() {
        assertEquals(emptyList<ServerRow>(), DrawerAccounts.servers(listOf("Home"), 0, true))
        assertEquals(emptyList<ServerRow>(), DrawerAccounts.servers(emptyList(), -1, true))
    }

    @Test
    fun theActiveServerIsMarked() {
        assertEquals(
            listOf(ServerRow("Home", false), ServerRow("Cabin", true)),
            DrawerAccounts.servers(names, 1, true)
        )
    }

    @Test
    fun usersAreDeduplicatedWithTheCurrentUserFirst() {
        val rows = DrawerAccounts.users(
            "bob",
            listOf(ConfigUser("alice", "Admin", true), ConfigUser("bob", "User", true), ConfigUser("alice", "Admin", true))
        )
        assertEquals(
            listOf(UserRow("bob", null, true, true), UserRow("alice", "Admin", true, false)),
            rows
        )
    }

    @Test
    fun aDisabledUserIsKept() {
        val rows = DrawerAccounts.users("bob", listOf(ConfigUser("carl", "Viewer", false)))
        assertEquals(UserRow("carl", "Viewer", false, false), rows[1])
    }

    @Test
    fun userClickDecisionTable() {
        assertEquals(UserClick.NONE, DrawerAccounts.onUserClick(isCurrent = true, isPremium = true))
        assertEquals(UserClick.NONE, DrawerAccounts.onUserClick(isCurrent = true, isPremium = false))
        assertEquals(UserClick.UPSELL, DrawerAccounts.onUserClick(isCurrent = false, isPremium = false))
        assertEquals(UserClick.ASK_PASSWORD, DrawerAccounts.onUserClick(isCurrent = false, isPremium = true))
    }

    @Test
    fun clickingTheActiveServerDoesNothing() {
        assertEquals(false, DrawerAccounts.onServerClick(true))
        assertEquals(true, DrawerAccounts.onServerClick(false))
    }

    @Test
    fun duplicateNamesAreToldApartByIndex() {
        assertEquals(
            listOf(ServerRow("Unknown", false), ServerRow("Unknown", true)),
            DrawerAccounts.servers(listOf("Unknown", "Unknown"), 1, true)
        )
    }

    @Test
    fun noServerIsMarkedWithoutAnActiveIndex() {
        assertEquals(
            listOf(ServerRow("Home", false), ServerRow("Cabin", false)),
            DrawerAccounts.servers(names, -1, true)
        )
    }

    @Test
    fun activeIndexMatchesByIdAndIgnoresNull() {
        assertEquals(1, DrawerAccounts.activeIndex(listOf("a", "b"), "b"))
        assertEquals(-1, DrawerAccounts.activeIndex(listOf("a", "b"), "c"))
        assertEquals(-1, DrawerAccounts.activeIndex(listOf(null, "b"), null))
    }

    @Test
    fun aDisabledUserIsNotSwitchedTo() {
        assertEquals(UserClick.DISABLED, DrawerAccounts.onUserClick(false, true, false))
        assertEquals(UserClick.UPSELL, DrawerAccounts.onUserClick(false, false, false))
        assertEquals(UserClick.NONE, DrawerAccounts.onUserClick(true, true, false))
    }

    @Test
    fun switchingNeedsAServerOrASecondUser() {
        assertEquals(false, DrawerAccounts.canSwitch(0, 0))
        assertEquals(false, DrawerAccounts.canSwitch(0, 1))
        assertEquals(true, DrawerAccounts.canSwitch(0, 2))
        assertEquals(true, DrawerAccounts.canSwitch(2, 0))
    }
}
