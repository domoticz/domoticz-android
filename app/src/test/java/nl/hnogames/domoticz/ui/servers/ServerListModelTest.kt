package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticz.routines.engine.RoutineJson
import nl.hnogames.domoticz.routines.engine.RoutineList
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerListModelTest {
    private fun server(id: String, name: String, on: Boolean = true) = ServerInfo().apply {
        serverUniqueId = id
        serverName = name
        remoteServerUrl = "me:pw@$name.example.org"
        isEnabled = on
    }

    private val a = server("1", "a")
    private val b = server("2", "b", on = false)
    private val c = server("3", "c")
    private val all = listOf(a, b, c)

    @Test fun rowsMarkTheActiveOneAndHideALogin() {
        val rows = ServerListModel.rows(all, b)
        assertEquals(listOf(false, true, false), rows.map { it.active })
        assertEquals("a.example.org", rows.first().address)
        assertFalse(rows.first().toString().contains("example"))
    }

    @Test fun aCardAsksForAPasswordWhichIsMissingOrUnreadable() {
        fun needs(change: ServerInfo.() -> Unit) = ServerListModel.rows(listOf(server("1", "a").apply(change)), null)
            .single().needsPassword
        assertFalse(needs {})
        assertTrue(needs { setSealedLogin("v1:1:00:00") })
        assertTrue(needs { remoteServerUsername = "me" })
        assertFalse(needs { remoteServerUsername = "me"; remoteServerPassword = "pw" })
        assertFalse(needs { localServerUsername = "me" })
        assertTrue(needs { localServerUsername = "me"; setIsLocalServerAddressDifferent(true) })
        assertTrue(needs { localServerUsername = "me"; useOnlyLocal = true; setIsLocalServerAddressDifferent(true) })
    }

    @Test fun aCardFlagsNoSideWhichTheEditorDoesNotShow() {
        fun needs(change: ServerInfo.() -> Unit) = ServerListModel.rows(listOf(server("1", "a").apply(change)), null)
            .single().needsPassword
        assertFalse(needs { localServerUsername = "me"; useOnlyLocal = true })
        // the main fields are what the editor shows then
        assertTrue(needs { remoteServerUsername = "me"; useOnlyLocal = true })
        assertFalse(needs { remoteServerUsername = "me"; useOnlyLocal = true; setIsLocalServerAddressDifferent(true) })
    }

    @Test fun onlyAnUnreadablePasswordIsAskedAgain() {
        fun row(change: ServerInfo.() -> Unit) = ServerListModel.rows(listOf(server("1", "a").apply(change)), null).single()
        assertTrue(row { setSealedLogin("v1:1:00:00") }.unreadable)
        assertFalse(row { remoteServerUsername = "me" }.unreadable)
    }

    @Test fun aDamagedListCountsOverAnIncompleteOne() {
        assertEquals(ListProblem.DAMAGED, ServerListModel.problem(damaged = true, unreadable = true))
        assertEquals(ListProblem.INCOMPLETE, ServerListModel.problem(damaged = false, unreadable = true))
        assertEquals(ListProblem.NONE, ServerListModel.problem(damaged = false, unreadable = false))
    }

    @Test fun theNextEnabledServerTakesOverFromTheActiveOne() {
        assertEquals(Successor("c", false), ServerListModel.successor(all, a, "1", "a"))
        assertEquals(Successor("a", false), ServerListModel.successor(all, c, "3", "c"))
        assertNull(ServerListModel.successor(all, a, "3", "c"))
    }

    @Test fun aSwitchedOffSuccessorIsSaidToBeSwitchedOn() {
        assertEquals(Successor("b", true), ServerListModel.successor(listOf(a, b), a, "1", "a"))
        assertNull(ServerListModel.successor(listOf(a), a, "1", "a"))
        assertNull(ServerListModel.successor(all, a, "9", "a"))
        assertNull(ServerListModel.successor(all, null, "1", "a"))
    }

    @Test fun pinsOfARenamedAndOfASharedId() {
        assertEquals(1, ServerListModel.uses(all, "1", "a", listOf("1" to "old name")))
        assertEquals(1, ServerListModel.uses(all, "2", "b", listOf("gone" to "b", null to "b").take(1)))
        val x = server("n1", "admin").apply { setSharedIdentity("x", "admin") }
        val y = server("n2", "guest").apply { setSharedIdentity("x", "guest") }
        val pins = listOf("x" to "admin", "x" to "guest", "x" to "guest", "x" to "boss")
        assertEquals(1, ServerListModel.uses(listOf(x, y), "n1", "admin", pins))
        assertEquals(2, ServerListModel.uses(listOf(x, y), "n2", "guest", pins))
        assertEquals(2, ServerListModel.uses(listOf(y), "n2", "guest", pins))
    }

    @Test fun theServerInUseIsEditedAlsoWithoutANameOrAnAddress() {
        val nameless = ServerInfo().apply { remoteServerUrl = "host" }
        assertSame(nameless, ServerListModel.editTarget(emptyList(), nameless))
        val blank = ServerInfo()
        assertSame(blank, ServerListModel.editTarget(listOf(blank), blank))
        assertNull(ServerListModel.editTarget(listOf(a), ServerInfo()))
        assertNull(ServerListModel.editTarget(emptyList(), null))
    }

    @Test fun whatACardOffers() {
        val (first, second, third) = ServerListModel.rows(all, a)
        assertFalse(ServerListModel.switchEnabled(first, ListProblem.NONE))
        assertTrue(ServerListModel.switchEnabled(second, ListProblem.INCOMPLETE))
        assertFalse(ServerListModel.switchEnabled(third, ListProblem.DAMAGED))
        assertFalse(ServerListModel.offersMakeActive(first))
        assertFalse(ServerListModel.offersMakeActive(second))
        assertTrue(ServerListModel.offersMakeActive(third))
        assertTrue(ServerListModel.offersAdd(ListProblem.INCOMPLETE))
        assertFalse(ServerListModel.offersAdd(ListProblem.DAMAGED))
    }

    @Test fun serversAtOneHostShowPortAndFolder() {
        fun at(name: String, port: String, folder: String) = ServerInfo().apply {
            serverName = name
            remoteServerUrl = "home.example.org"
            remoteServerPort = port
            remoteServerDirectory = folder
        }
        val rows = ServerListModel.rows(listOf(at("h", "443", "house"), at("g", "443", "/garage/"), a), null)
        assertEquals(
            listOf("home.example.org:443/house", "home.example.org:443/garage", "a.example.org"),
            rows.map { it.address },
        )
    }

    @Test fun aServerAddedNextToTheBlankPlaceholderTakesOver() {
        val blank = ServerInfo()
        assertTrue(ServerListModel.addedTakesOver(listOf(blank), blank))
        assertTrue(ServerListModel.addedTakesOver(emptyList(), null))
        assertFalse(ServerListModel.addedTakesOver(all, a))
    }

    @Test fun routinesWhichCannotBeReadAreNotCounted() {
        assertEquals(emptyList<Any>(), ServerListModel.routinePins(RoutineList.Missing))
        assertNull(ServerListModel.routinePins(RoutineList.Unreadable(false)))
        assertNull(ServerListModel.routinePins(RoutineJson.read("{\"version\":1,\"routines\":[{\"id\":\"r\"}]}")))
    }

    @Test fun onlyPinsOfThisServerCount() {
        val pins = listOf("3" to "c", null to "c", "3" to null, "1" to "a", null to null)
        assertEquals(3, ServerListModel.uses(all, "3", "c", pins))
        assertEquals(0, ServerListModel.uses(all, "9", "gone", pins))
    }
}
