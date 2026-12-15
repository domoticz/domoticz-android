package nl.hnogames.domoticz.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerAccountsTest {
    private val names = listOf("Home", "Cabin")

    @Test
    fun serversHiddenWhenMultiServerIsOff() {
        assertEquals(emptyList<ServerRow>(), DrawerAccounts.servers(names, "Home", false))
    }

    @Test
    fun serversHiddenWithASingleServer() {
        assertEquals(emptyList<ServerRow>(), DrawerAccounts.servers(listOf("Home"), "Home", true))
        assertEquals(emptyList<ServerRow>(), DrawerAccounts.servers(emptyList(), null, true))
    }

    @Test
    fun theActiveServerIsMarked() {
        assertEquals(
            listOf(ServerRow("Home", false), ServerRow("Cabin", true)),
            DrawerAccounts.servers(names, "Cabin", true)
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
}
