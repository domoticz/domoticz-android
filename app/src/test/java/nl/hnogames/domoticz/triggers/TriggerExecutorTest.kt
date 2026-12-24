package nl.hnogames.domoticz.triggers

import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class TriggerExecutorTest {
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

    private fun found(r: TriggerServer) = (r as TriggerServer.Found)

    @Test
    fun idMatch_winsOverName() {
        val r = found(TriggerExecutor.resolveServer(list, "id-office", "Home", home))
        assertSame(office, r.server)
        assertEquals(false, r.followsActive)
    }

    @Test
    fun renamedServer_isFoundById() {
        assertSame(office, found(TriggerExecutor.resolveServer(list, "id-office", "Old name", home)).server)
    }

    @Test
    fun idChanged_fallsBackToName() {
        assertSame(home, found(TriggerExecutor.resolveServer(list, "stale-id", "Home", office)).server)
    }

    @Test
    fun deletedServer_isMissing_notTheActiveOne() {
        assertTrue(TriggerExecutor.resolveServer(list, "gone", "Gone", home) is TriggerServer.Missing)
        assertTrue(TriggerExecutor.resolveServer(emptyList(), "id-home", "Home", home) is TriggerServer.Missing)
        assertTrue(TriggerExecutor.resolveServer(null, "id-home", "Home", home) is TriggerServer.Missing)
    }

    @Test
    fun unscopedEntry_followsActiveServer() {
        val r = found(TriggerExecutor.resolveServer(list, null, null, office))
        assertSame(office, r.server)
        assertEquals(true, r.followsActive)
        assertTrue(TriggerExecutor.resolveServer(list, "", "", null) is TriggerServer.Missing)
    }

    @Test
    fun outcome_mapsServerAnswers() {
        assertEquals(TriggerOutcome.SENT, TriggerExecutor.outcomeOf("""{"status":"OK","title":"SwitchLight"}"""))
        assertEquals(TriggerOutcome.WRONG_CODE, TriggerExecutor.outcomeOf("""{"status":"ERR","message":"WRONG CODE"}"""))
        assertEquals(TriggerOutcome.WRONG_CODE, TriggerExecutor.outcomeOf("""{"status":"OK","message":"wrong code"}"""))
        assertEquals(TriggerOutcome.REJECTED, TriggerExecutor.outcomeOf("""{"status":"ERR","message":"nope"}"""))
        assertEquals(TriggerOutcome.REJECTED, TriggerExecutor.outcomeOf("""{"status":"ERROR"}"""))
        assertEquals(TriggerOutcome.FAILED, TriggerExecutor.outcomeOf(null))
        assertEquals(TriggerOutcome.FAILED, TriggerExecutor.outcomeOf("not json"))
        assertEquals(TriggerOutcome.FAILED, TriggerExecutor.outcomeOf("""{"status":"maybe"}"""))
    }

    @Test
    fun refuseStep_isRefused() {
        assertEquals(TriggerOutcome.REFUSED, TriggerExecutor.outcomeOf(TriggerExecutor.PlannedStep.Refuse))
    }

    @Test
    fun nothingStep_isNothingToSend() {
        assertEquals(TriggerOutcome.NOTHING_TO_SEND, TriggerExecutor.outcomeOf(TriggerExecutor.PlannedStep.NoOp))
    }

    @Test
    fun sendStep_leavesTheOutcomeToTheServer() {
        assertEquals(null, TriggerExecutor.outcomeOf(TriggerExecutor.PlannedStep.Send(1, 2, 3)))
    }

    @Test
    fun theTextOfATargetHoldsNoPasscode() {
        val text = TriggerTarget(7, "s3cr3t", "Level", false, "server-1", "Home", "tag").toString()
        for (hidden in listOf("s3cr3t", "server-1", "Home", "tag")) assertFalse(hidden, hidden in text)
    }
}
