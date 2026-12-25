package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test fun aDamagedListCountsOverAnIncompleteOne() {
        assertEquals(ListProblem.DAMAGED, ServerListModel.problem(damaged = true, unreadable = true))
        assertEquals(ListProblem.INCOMPLETE, ServerListModel.problem(damaged = false, unreadable = true))
        assertEquals(ListProblem.NONE, ServerListModel.problem(damaged = false, unreadable = false))
    }

    @Test fun theNextEnabledServerTakesOverFromTheActiveOne() {
        assertEquals("c", ServerListModel.successor(all, a, "1", "a"))
        assertEquals("a", ServerListModel.successor(all, c, "3", "c"))
        assertNull(ServerListModel.successor(all, a, "3", "c"))
    }

    @Test fun onlyPinsOfThisServerCount() {
        val pins = listOf("3" to "c", null to "c", "3" to null, "1" to "a", null to null)
        assertEquals(3, ServerListModel.uses(all, "3", "c", pins))
        assertEquals(0, ServerListModel.uses(all, "9", "gone", pins))
    }
}
