package nl.hnogames.domoticz.routines

import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class SwitchExecutorTest {
    private fun server(name: String, id: String): ServerInfo {
        val s = ServerInfo()
        s.serverName = name
        s.serverUniqueId = id
        s.remoteServerUrl = "host"
        s.remoteServerPort = "8080"
        s.localServerUrl = ""
        s.localServerPort = ""
        return s
    }

    private val home = server("Home", "id-home")
    private val office = server("Office", "id-office")
    private val list = listOf(home, office)

    private fun found(r: TargetServer) = (r as TargetServer.Found)

    @Test
    fun idMatch_winsOverName() {
        val r = found(SwitchExecutor.resolveServer(list, "id-office", "Home", home))
        assertSame(office, r.server)
        assertEquals(false, r.followsActive)
    }

    @Test
    fun renamedServer_isFoundById() {
        assertSame(office, found(SwitchExecutor.resolveServer(list, "id-office", "Old name", home)).server)
    }

    @Test
    fun idChanged_fallsBackToName() {
        assertSame(home, found(SwitchExecutor.resolveServer(list, "stale-id", "Home", office)).server)
    }

    @Test
    fun deletedServer_isMissing_notTheActiveOne() {
        assertTrue(SwitchExecutor.resolveServer(list, "gone", "Gone", home) is TargetServer.Missing)
        assertTrue(SwitchExecutor.resolveServer(emptyList(), "id-home", "Home", home) is TargetServer.Missing)
        assertTrue(SwitchExecutor.resolveServer(null, "id-home", "Home", home) is TargetServer.Missing)
    }

    @Test
    fun unscopedEntry_followsActiveServer() {
        val r = found(SwitchExecutor.resolveServer(list, null, null, office))
        assertSame(office, r.server)
        assertEquals(true, r.followsActive)
        assertTrue(SwitchExecutor.resolveServer(list, "", "", null) is TargetServer.Missing)
    }

    @Test
    fun outcome_mapsServerAnswers() {
        assertEquals(RunOutcome.SENT, SwitchExecutor.outcomeOf("""{"status":"OK","title":"SwitchLight"}"""))
        assertEquals(RunOutcome.WRONG_CODE, SwitchExecutor.outcomeOf("""{"status":"ERR","message":"WRONG CODE"}"""))
        assertEquals(RunOutcome.WRONG_CODE, SwitchExecutor.outcomeOf("""{"status":"OK","message":"wrong code"}"""))
        assertEquals(RunOutcome.REJECTED, SwitchExecutor.outcomeOf("""{"status":"ERR","message":"nope"}"""))
        assertEquals(RunOutcome.REJECTED, SwitchExecutor.outcomeOf("""{"status":"ERROR"}"""))
        assertEquals(RunOutcome.FAILED, SwitchExecutor.outcomeOf(null))
        assertEquals(RunOutcome.FAILED, SwitchExecutor.outcomeOf("not json"))
        assertEquals(RunOutcome.FAILED, SwitchExecutor.outcomeOf("""{"status":"maybe"}"""))
    }

    @Test
    fun refuseStep_isRefused() {
        assertEquals(RunOutcome.REFUSED, SwitchExecutor.outcomeOf(SwitchExecutor.PlannedStep.Refuse))
    }

    @Test
    fun nothingStep_isNothingToSend() {
        assertEquals(RunOutcome.NOTHING_TO_SEND, SwitchExecutor.outcomeOf(SwitchExecutor.PlannedStep.NoOp))
    }

    @Test
    fun sendStep_leavesTheOutcomeToTheServer() {
        assertEquals(null, SwitchExecutor.outcomeOf(SwitchExecutor.PlannedStep.Send(1, 2, 3)))
    }

    @Test
    fun theTextOfATargetHoldsNoPasscode() {
        val text = SwitchTarget(7, "s3cr3t", "Level", false, "server-1", "Home").toString()
        for (hidden in listOf("s3cr3t", "server-1", "Home")) assertFalse(hidden, hidden in text)
    }
}
