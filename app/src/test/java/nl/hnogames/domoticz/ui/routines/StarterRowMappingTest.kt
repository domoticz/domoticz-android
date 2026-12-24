package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class StarterRowMappingTest {
    // ---- server state ----

    private fun server(name: String, id: String) = ServerInfo().apply {
        serverName = name; serverUniqueId = id; remoteServerUrl = "h"; remoteServerPort = "1"
    }

    private val home = server("Home", "id-home")
    private val office = server("Office", "id-office")
    private val servers = listOf(home, office)
    private fun state(sid: String?, sname: String?, active: ServerInfo?) =
        StarterRow.serverStateOf(servers, sid, sname, active)

    @Test fun serverStateActive() {
        assertEquals(StarterServerState.Active, state("id-home", "Home", home))
    }

    @Test fun serverStateOther() {
        assertEquals(StarterServerState.Other("Office"), state("id-office", "Office", home))
    }

    @Test fun serverStateMissing() {
        assertEquals(StarterServerState.Missing, state("gone", "Gone", home))
    }

    @Test fun serverStateUnscopedFollowsActive() {
        assertEquals(StarterServerState.UnscopedFollowsActive, state(null, null, home))
    }

    @Test fun unscopedWithoutActiveIsMissing() {
        assertEquals(StarterServerState.Missing, state(null, null, null))
    }
}
