package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class TriggerRowMappingTest {
    // ---- server state ----

    private fun server(name: String, id: String) = ServerInfo().apply {
        serverName = name; serverUniqueId = id; remoteServerUrl = "h"; remoteServerPort = "1"
    }

    private val home = server("Home", "id-home")
    private val office = server("Office", "id-office")
    private val servers = listOf(home, office)
    private fun state(sid: String?, sname: String?, active: ServerInfo?) =
        TriggerRow.serverStateOf(servers, sid, sname, active)

    @Test fun serverStateActive() {
        assertEquals(TriggerServerState.Active, state("id-home", "Home", home))
    }

    @Test fun serverStateOther() {
        assertEquals(TriggerServerState.Other("Office"), state("id-office", "Office", home))
    }

    @Test fun serverStateMissing() {
        assertEquals(TriggerServerState.Missing, state("gone", "Gone", home))
    }

    @Test fun serverStateUnscopedFollowsActive() {
        assertEquals(TriggerServerState.UnscopedFollowsActive, state(null, null, home))
    }

    @Test fun unscopedWithoutActiveIsMissing() {
        assertEquals(TriggerServerState.Missing, state(null, null, null))
    }
}
