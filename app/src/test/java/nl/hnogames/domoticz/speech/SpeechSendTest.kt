package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.triggers.TriggerExecutor.PlannedStep
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.DomoticzValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeechSendTest {
    private val texts = SpeechSendTexts("locks are not operated", "server gone")

    private fun info(serverId: String?, serverName: String?) = SpeechInfo().apply {
        id = "kitchen light"
        name = "Kitchen"
        switchIdx = 12
        switchPassword = "pw"
        value = "Low"
        this.serverId = serverId
        this.serverName = serverName
    }

    @Test fun targetUsesEntryServerNotActive() {
        val t = SpeechSend.target(info("id-office", "Office"))
        assertEquals("id-office", t.serverId)
        assertEquals("Office", t.serverName)
        assertEquals("kitchen light", t.entryId)
        assertEquals(12, t.idx)
        assertEquals("pw", t.password)
        assertEquals("Low", t.value)
    }

    @Test fun unstampedEntryKeepsNullsSoItFollowsActive() {
        val t = SpeechSend.target(info(null, null))
        assertNull(t.serverId)
        assertNull(t.serverName)
    }

    @Test fun lockRefusedBeforePlanning() {
        val lock = DeviceFixtures.device(switchTypeVal = 19)
        assertEquals(PlannedStep.Refuse, SpeechSend.plan(lock, SpeechAction.ON, null, false))
        val panel = DeviceFixtures.device(type = "Security", subType = "Security Panel")
        assertEquals(PlannedStep.Refuse, SpeechSend.plan(panel, SpeechAction.OFF, null, false))
    }

    @Test fun offWithValueStillSendsDimZero() {
        val selector = DeviceFixtures.device(switchTypeVal = 18)
        val step = SpeechSend.plan(selector, SpeechAction.OFF, "Low", false) as PlannedStep.Send
        assertEquals(DomoticzValues.Json.Url.Set.SWITCHES, step.jsonUrl)
        assertEquals(DomoticzValues.Device.Dimmer.Action.DIM_LEVEL, step.jsonAction)
        assertEquals(0, step.value)
    }

    @Test fun blindsInverted() {
        val blinds = DeviceFixtures.device(switchTypeVal = 3)
        val on = SpeechSend.plan(blinds, SpeechAction.ON, null, false) as PlannedStep.Send
        assertEquals(DomoticzValues.Device.Switch.Action.OFF, on.jsonAction)
        val off = SpeechSend.plan(blinds, SpeechAction.OFF, null, false) as PlannedStep.Send
        assertEquals(DomoticzValues.Device.Switch.Action.ON, off.jsonAction)
    }

    @Test fun rejectedKeepsServerReason() {
        assertEquals(SpeechEvent.SendFailed("nope"), SpeechSend.event(TriggerOutcome.REJECTED, "nope", texts))
        assertEquals(SpeechEvent.SendFailed("WRONG CODE"), SpeechSend.event(TriggerOutcome.WRONG_CODE, "WRONG CODE", texts))
    }

    @Test fun otherOutcomesMapToTheSheet() {
        assertEquals(SpeechEvent.SendOk, SpeechSend.event(TriggerOutcome.SENT, null, texts))
        assertEquals(SpeechEvent.SendFailed("locks are not operated"), SpeechSend.event(TriggerOutcome.REFUSED, null, texts))
        assertEquals(SpeechEvent.SendFailed("server gone"), SpeechSend.event(TriggerOutcome.SERVER_MISSING, null, texts))
        assertEquals(SpeechEvent.SendFailed(""), SpeechSend.event(TriggerOutcome.FAILED, null, texts))
    }
}
