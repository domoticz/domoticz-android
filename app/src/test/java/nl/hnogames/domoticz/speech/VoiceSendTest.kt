package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.TriggerExecutor.PlannedStep
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.DomoticzValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceSendTest {
    private val en = Locale.ENGLISH
    private val dev = VoiceKey(VoiceTargetKind.DEVICE, 1)
    private val texts = VoiceSendTexts("lock", "protected", "changed", "missing")

    private fun decide(
        d: nl.hnogames.domoticzapi.Containers.DevicesInfo, intent: VoiceIntent = VoiceIntent.ON,
        family: DeviceFamily = DeviceFamily.TOGGLE, name: String = "Test", key: VoiceKey = dev,
    ) = VoiceSend.decide(d, key, name, intent, family, en)

    private fun send(d: VoiceSendDecision) = (d as VoiceSendDecision.Send).step

    @Test fun targetCarriesNoPasscodeOrValue() {
        val t = VoiceSend.target(VoiceKey(VoiceTargetKind.GROUP, 7), "srv", "Home")
        assertEquals(7, t.idx)
        assertNull(t.password)
        assertNull(t.value)
        assertNull(t.entryId)
        assertTrue(t.isSceneOrGroup)
        assertEquals("srv", t.serverId)
        assertEquals("Home", t.serverName)
        assertTrue(VoiceSend.target(VoiceKey(VoiceTargetKind.SCENE, 7), "s", null).isSceneOrGroup)
        assertEquals(false, VoiceSend.target(dev, "s", null).isSceneOrGroup)
    }

    @Test fun aLockIsRefused() {
        assertEquals(VoiceSendDecision.Refused(VoiceRefusal.LOCK), decide(DeviceFixtures.device(switchTypeVal = 19)))
    }

    @Test fun aProtectedDeviceIsRefusedByATemplateButNotByTheLockGuard() {
        val d = DeviceFixtures.device { put("Protected", true) }
        assertEquals(VoiceSendDecision.Refused(VoiceRefusal.PROTECTED), decide(d))
        assertEquals(false, VoiceSendGuard.refuses(d))
    }

    @Test fun aRenamedDeviceIsChanged() {
        assertEquals(VoiceSendDecision.Changed, decide(DeviceFixtures.device(name = "Other")))
    }

    @Test fun aNameThatFoldsTheSameIsNotChanged() {
        assertTrue(decide(DeviceFixtures.device(name = "Café Lamp"), name = "cafe  lamp") is VoiceSendDecision.Send)
    }

    @Test fun aFamilyThatCannotBeSwitchedIsChanged() {
        assertEquals(VoiceSendDecision.Changed, decide(DeviceFixtures.device(), family = DeviceFamily.SENSOR))
        assertEquals(VoiceSendDecision.Changed, decide(DeviceFixtures.device(), VoiceIntent.OFF, DeviceFamily.SCENE))
    }

    @Test fun onAndOffSendTheSwitchAction() {
        val on = send(decide(DeviceFixtures.device(status = "Off")))
        assertEquals(DomoticzValues.Json.Url.Set.SWITCHES, on.jsonUrl)
        assertEquals(DomoticzValues.Device.Switch.Action.ON, on.jsonAction)
        assertEquals(DomoticzValues.Device.Switch.Action.OFF, send(decide(DeviceFixtures.device(), VoiceIntent.OFF)).jsonAction)
    }

    @Test fun aSceneSendsOn() {
        val d = DeviceFixtures.device(type = "Scene", name = "Movie")
        val s = send(decide(d, name = "Movie", family = DeviceFamily.SCENE, key = VoiceKey(VoiceTargetKind.SCENE, 5)))
        assertEquals(DomoticzValues.Json.Url.Set.SCENES, s.jsonUrl)
        assertEquals(DomoticzValues.Scene.Action.ON, s.jsonAction)
    }

    @Test fun blindsAreInverted() {
        val d = DeviceFixtures.device(switchTypeVal = 3)
        assertEquals(DomoticzValues.Device.Switch.Action.OFF, send(decide(d, VoiceIntent.ON, DeviceFamily.BLINDS)).jsonAction)
        assertEquals(DomoticzValues.Device.Switch.Action.ON, send(decide(d, VoiceIntent.OFF, DeviceFamily.BLINDS)).jsonAction)
    }

    @Test fun aPushButtonKeepsItsOwnAction() {
        val d = DeviceFixtures.device(switchTypeVal = 9)
        assertEquals(DomoticzValues.Device.Switch.Action.ON, send(decide(d, VoiceIntent.OFF, DeviceFamily.PUSH)).jsonAction)
    }

    @Test fun stepOfIsTheStepOrARefusal() {
        val step = PlannedStep.Send(1, 2, 3)
        assertEquals(step, VoiceSend.stepOf(VoiceSendDecision.Send(step)))
        assertEquals(PlannedStep.Refuse, VoiceSend.stepOf(VoiceSendDecision.Changed))
        assertEquals(PlannedStep.Refuse, VoiceSend.stepOf(VoiceSendDecision.Refused(VoiceRefusal.LOCK)))
    }

    private fun failed(o: TriggerOutcome, r: String?, d: VoiceSendDecision?) = VoiceSend.event(o, r, d, texts)

    @Test fun eventTextsFollowTheDecision() {
        assertEquals(SpeechEvent.SendFailed("lock"), failed(TriggerOutcome.REFUSED, null, VoiceSendDecision.Refused(VoiceRefusal.LOCK)))
        assertEquals(SpeechEvent.SendFailed("protected"), failed(TriggerOutcome.REFUSED, null, VoiceSendDecision.Refused(VoiceRefusal.PROTECTED)))
        assertEquals(SpeechEvent.SendFailed("changed"), failed(TriggerOutcome.REFUSED, null, VoiceSendDecision.Changed))
        assertEquals(SpeechEvent.SendFailed("lock"), failed(TriggerOutcome.REFUSED, null, null))
    }

    @Test fun otherOutcomesAreAsInSpeechSend() {
        assertEquals(SpeechEvent.SendOk, failed(TriggerOutcome.SENT, null, null))
        assertEquals(SpeechEvent.SendFailed("missing"), failed(TriggerOutcome.SERVER_MISSING, null, null))
        assertEquals(SpeechEvent.SendFailed("why"), failed(TriggerOutcome.REJECTED, "why", null))
        assertEquals(SpeechEvent.SendFailed(""), failed(TriggerOutcome.FAILED, null, null))
    }

    @Test fun duplicateNamesGetTheirIdx() {
        val labels = VoiceSend.choiceLabels(
            listOf(
                VoiceChoice(VoiceKey(VoiceTargetKind.DEVICE, 1), "Lamp"),
                VoiceChoice(VoiceKey(VoiceTargetKind.DEVICE, 2), "Lamp"),
                VoiceChoice(VoiceKey(VoiceTargetKind.SCENE, 3), "Movie"),
            )
        )
        assertEquals(listOf("Lamp (#1)", "Lamp (#2)", "Movie"), labels)
    }
}
