package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.TriggerExecutor.PlannedStep
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.DomoticzValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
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

    private fun failed(o: TriggerOutcome, r: String?, d: VoiceSendDecision?) = VoiceSend.event(o, r, d, texts) { "invalid" }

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

    // values

    private val bounds = VoiceSetpointBounds(10.0, 30.0)
    private val thermo = DeviceControl.Setpoint(20.0, 0.5, null, null, null)

    private fun level(pct: String) = VoiceAction.Value(VoiceIntent.LEVEL, VoiceValue(BigDecimal(pct), VoiceUnit.PERCENT))
    private fun temp(v: String) = VoiceAction.Value(VoiceIntent.SETPOINT, VoiceValue(BigDecimal(v), VoiceUnit.DEGREES))

    private fun value(
        d: nl.hnogames.domoticzapi.Containers.DevicesInfo, a: VoiceAction, family: DeviceFamily = DeviceFamily.DIMMER,
        setpoint: DeviceControl.Setpoint? = null, evohome: Boolean = false, name: String = "Test",
    ) = VoiceSend.decide(d, dev, name, a, VoiceDeviceFacts(family, setpoint, evohome), bounds, en)

    private fun heater(extra: org.json.JSONObject.() -> Unit = {}) =
        DeviceFixtures.device(type = "Thermostat", subType = "SetPoint", switchTypeVal = 0, status = null, data = "20") {
            put("SetPoint", "20.0"); extra()
        }

    @Test fun aLevelIsSentAsTheCardDoes() {
        val s = send(value(DeviceFixtures.device(switchTypeVal = 7), level("40")))
        assertEquals(DomoticzValues.Json.Url.Set.SWITCHES, s.jsonUrl)
        assertEquals(DomoticzValues.Device.Dimmer.Action.DIM_LEVEL, s.jsonAction)
        assertEquals(40, s.value)
        assertNull(s.doubleValue)
    }

    @Test fun aLevelIsOnTheScaleOfTheDevice() {
        val d = DeviceFixtures.device(switchTypeVal = 7) { put("MaxDimLevel", 15) }
        assertEquals(6, send(value(d, level("40"))).value)
        assertEquals(15, send(value(d, level("100"))).value)
        assertEquals(0, send(value(d, level("0"))).value)
    }

    @Test fun aColourLightAndAPercentBlindTakeALevelWithoutInversion() {
        val d = DeviceFixtures.device(switchTypeVal = 13)
        assertEquals(30, send(value(d, level("30"), DeviceFamily.COLOR_LIGHT)).value)
        assertEquals(30, send(value(d, level("30"), DeviceFamily.BLINDS_PERCENT)).value)
    }

    @Test fun aLevelOutOfRangeOrNotWholeIsInvalid() {
        val d = DeviceFixtures.device(switchTypeVal = 7)
        assertEquals(VoiceSendDecision.Invalid(VoiceValueProblem.LEVEL_RANGE, null), value(d, level("101")))
        assertEquals(VoiceSendDecision.Invalid(VoiceValueProblem.LEVEL_RANGE, null), value(d, level("-1")))
        assertEquals(VoiceSendDecision.Invalid(VoiceValueProblem.LEVEL_WHOLE, null), value(d, level("40.5")))
    }

    @Test fun aLevelForAThermostatIsChanged() {
        assertEquals(VoiceSendDecision.Changed, value(heater(), level("40"), DeviceFamily.THERMOSTAT, thermo))
    }

    @Test fun aSetpointIsSentAsTheDialogDoes() {
        val s = send(value(heater(), temp("20.5"), DeviceFamily.THERMOSTAT, thermo))
        assertEquals(DomoticzValues.Json.Url.Set.TEMP, s.jsonUrl)
        assertEquals(DomoticzValues.Device.Thermostat.Action.PLUS, s.jsonAction)
        assertEquals(20.5, s.doubleValue!!, 0.0)
        assertEquals(DomoticzValues.Device.Thermostat.Action.MIN, send(value(heater(), temp("18"), DeviceFamily.THERMOSTAT, thermo)).jsonAction)
    }

    @Test fun aSetWithoutAUnitIsSettledByTheFamily() {
        val set = VoiceAction.Value(VoiceIntent.SET, VoiceValue(BigDecimal("40"), VoiceUnit.NONE))
        assertEquals(40, send(value(DeviceFixtures.device(switchTypeVal = 7), set)).value)
        val half = VoiceAction.Value(VoiceIntent.SET, VoiceValue(BigDecimal("21.5"), VoiceUnit.NONE))
        assertEquals(21.5, send(value(heater(), half, DeviceFamily.THERMOSTAT, thermo)).doubleValue!!, 0.0)
    }

    @Test fun aSetpointOutOfRangeOrOffStepIsInvalid() {
        val range = value(heater(), temp("35"), DeviceFamily.THERMOSTAT, thermo) as VoiceSendDecision.Invalid
        assertEquals(VoiceValueProblem.SETPOINT_RANGE, range.problem)
        assertEquals(10.0, range.spec!!.min, 0.0)
        assertEquals(30.0, range.spec!!.maxValue, 0.0)
        val step = value(heater(), temp("20.3"), DeviceFamily.THERMOSTAT, thermo) as VoiceSendDecision.Invalid
        assertEquals(VoiceValueProblem.SETPOINT_STEP, step.problem)
    }

    @Test fun aNegativeSetpointIsSentAsNegative() {
        val d = heater { put("min", -30.0); put("max", 0.0); put("step", 1.0) }
        val s = send(value(d, temp("-18"), DeviceFamily.THERMOSTAT, thermo))
        assertEquals(DomoticzValues.Json.Url.Set.TEMP, s.jsonUrl)
        assertEquals(-18.0, s.doubleValue!!, 0.0)
        assertEquals(VoiceValueProblem.SETPOINT_RANGE, (value(d, temp("18"), DeviceFamily.THERMOSTAT, thermo) as VoiceSendDecision.Invalid).problem)
    }

    @Test fun theDeviceOwnBoundsAndStepWin() {
        val d = heater { put("min", 15.0); put("max", 25.0); put("step", 1.0) }
        assertEquals(VoiceValueProblem.SETPOINT_RANGE, (value(d, temp("12"), DeviceFamily.THERMOSTAT, thermo) as VoiceSendDecision.Invalid).problem)
        assertEquals(VoiceValueProblem.SETPOINT_STEP, (value(d, temp("20.5"), DeviceFamily.THERMOSTAT, thermo) as VoiceSendDecision.Invalid).problem)
        assertEquals(22.0, send(value(d, temp("22"), DeviceFamily.THERMOSTAT, thermo)).doubleValue!!, 0.0)
    }

    @Test fun aNegativeSetpointNeedsADeviceThatGoesBelowZero() {
        assertEquals(VoiceValueProblem.SETPOINT_RANGE, (value(heater(), temp("-18"), DeviceFamily.THERMOSTAT, thermo) as VoiceSendDecision.Invalid).problem)
        val freezer = heater { put("min", -30.0); put("max", 0.0); put("step", 1.0) }
        val s = send(value(freezer, temp("-18"), DeviceFamily.THERMOSTAT, thermo))
        assertEquals(-18.0, s.doubleValue!!, 0.0)
    }

    @Test fun anEvohomeZoneAndAMissingSetpointAreNotSettable() {
        val notSettable = VoiceSendDecision.Invalid(VoiceValueProblem.NOT_SETTABLE, null)
        assertEquals(notSettable, value(heater(), temp("20"), DeviceFamily.THERMOSTAT, thermo, evohome = true))
        val nan = DeviceFixtures.device(type = "Thermostat", status = null, data = "20")
        assertEquals(notSettable, value(nan, temp("20"), DeviceFamily.THERMOSTAT, thermo))
        assertEquals(notSettable, value(heater(), temp("20"), DeviceFamily.THERMOSTAT, null))
    }

    @Test fun refusalAndNameComeBeforeTheValueCheck() {
        assertEquals(VoiceSendDecision.Refused(VoiceRefusal.LOCK), value(DeviceFixtures.device(switchTypeVal = 19), level("500")))
        val prot = DeviceFixtures.device(switchTypeVal = 7) { put("Protected", true) }
        assertEquals(VoiceSendDecision.Refused(VoiceRefusal.PROTECTED), value(prot, level("500")))
        assertEquals(VoiceSendDecision.Changed, value(DeviceFixtures.device(switchTypeVal = 7, name = "Other"), level("500")))
    }

    @Test fun onAndOffThroughTheActionOverload() {
        val facts = VoiceDeviceFacts(DeviceFamily.TOGGLE, null, false)
        val on = VoiceSend.decide(DeviceFixtures.device(status = "Off"), dev, "Test", VoiceAction.On, facts, bounds, en)
        assertEquals(DomoticzValues.Device.Switch.Action.ON, send(on).jsonAction)
        val off = VoiceSend.decide(DeviceFixtures.device(), dev, "Test", VoiceAction.Off, facts, bounds, en)
        assertEquals(DomoticzValues.Device.Switch.Action.OFF, send(off).jsonAction)
    }

    @Test fun anInvalidValueIsToldWithItsOwnText() {
        val e = VoiceSend.event(TriggerOutcome.REFUSED, null, VoiceSendDecision.Invalid(VoiceValueProblem.LEVEL_RANGE, null), texts) { "bad ${it.problem}" }
        assertEquals(SpeechEvent.SendFailed("bad LEVEL_RANGE"), e)
    }
}
