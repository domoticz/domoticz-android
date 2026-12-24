package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.TriggerExecutor.PlannedStep
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class VoiceUndoTest {
    private val en = Locale.ENGLISH
    private val dev = VoiceKey(VoiceTargetKind.DEVICE, 1)
    private val thermo = DeviceControl.Setpoint(20.0, 0.5, null, null, null)

    private fun facts(f: DeviceFamily, setpoint: DeviceControl.Setpoint? = null, evohome: Boolean = false) = VoiceDeviceFacts(f, setpoint, evohome)
    private fun level(pct: String) = VoiceAction.Value(VoiceIntent.LEVEL, VoiceValue(BigDecimal(pct), VoiceUnit.PERCENT))
    private fun temp(v: String) = VoiceAction.Value(VoiceIntent.SETPOINT, VoiceValue(BigDecimal(v), VoiceUnit.DEGREES))

    private fun lamp(status: String = "On", level: Int = 40, switchTypeVal: Int = 7, name: String = "Test", extra: org.json.JSONObject.() -> Unit = {}) =
        DeviceFixtures.device(switchTypeVal = switchTypeVal, status = status, name = name) { put("LevelInt", level); extra() }

    private fun heater(sp: String = "20.0", extra: org.json.JSONObject.() -> Unit = {}) =
        DeviceFixtures.device(type = "Thermostat", subType = "SetPoint", switchTypeVal = 0, status = null, data = sp) { put("SetPoint", sp); extra() }

    private fun capture(d: DevicesInfo, a: VoiceAction, f: VoiceDeviceFacts, key: VoiceKey = dev, name: String = "Test") =
        VoiceUndoPlan.capture(d, key, name, a, f)

    private fun step(d: VoiceSendDecision) = (d as VoiceSendDecision.Send).step

    // capture

    @Test fun aToggleKeepsItsStatusBeforeAndTheCommandAfter() {
        val u = capture(DeviceFixtures.device(status = "Off"), VoiceAction.On, facts(DeviceFamily.TOGGLE))!!
        assertEquals(VoiceState.Switch(false), u.before)
        assertEquals(VoiceState.Switch(true), u.after)
        assertEquals(DeviceFamily.TOGGLE, u.family)
        assertEquals("Test", u.name)
        assertEquals(dev, u.key)
        assertEquals(VoiceState.Switch(false), capture(DeviceFixtures.device(status = "On"), VoiceAction.Off, facts(DeviceFamily.TOGGLE))!!.after)
    }

    @Test fun aCommandThatChangesNothingHasNoUndo() {
        assertNull(capture(DeviceFixtures.device(status = "On"), VoiceAction.On, facts(DeviceFamily.TOGGLE)))
        assertNull(capture(DeviceFixtures.device(status = "Off"), VoiceAction.Off, facts(DeviceFamily.TOGGLE)))
        assertNull(capture(lamp("Off"), VoiceAction.Off, facts(DeviceFamily.DIMMER)))
        assertNull(capture(lamp("Set Level: 40 %"), level("40"), facts(DeviceFamily.DIMMER)))
        assertNull(capture(heater("20.0"), temp("20"), facts(DeviceFamily.THERMOSTAT, thermo)))
        assertNull(capture(heater("20.0"), temp("20.0005"), facts(DeviceFamily.THERMOSTAT, thermo)))
    }

    @Test fun aGroupHasASwitchUndoButNotWhenMixed() {
        val key = VoiceKey(VoiceTargetKind.GROUP, 3)
        val u = capture(DeviceFixtures.device(type = "Group", status = "Off"), VoiceAction.On, facts(DeviceFamily.GROUP), key)!!
        assertEquals(VoiceState.Switch(false), u.before)
        assertEquals(VoiceState.Switch(true), u.after)
        assertNull(capture(DeviceFixtures.device(type = "Group", status = "Mixed"), VoiceAction.Off, facts(DeviceFamily.GROUP), key))
    }

    @Test fun aDimmerKeepsOnAndLevelBefore() {
        val on = capture(lamp("Set Level: 40 %", 40), VoiceAction.Off, facts(DeviceFamily.DIMMER))!!
        assertEquals(VoiceState.Level(true, 40), on.before)
        assertEquals(VoiceState.Level(false, VoiceState.Level.UNKNOWN), on.after)
        val off = capture(lamp("Off", 40), VoiceAction.On, facts(DeviceFamily.COLOR_LIGHT))!!
        assertEquals(VoiceState.Level(false, 40), off.before)
        assertEquals(VoiceState.Level(true, VoiceState.Level.UNKNOWN), off.after)
        val set = capture(lamp("Set Level: 40 %", 40), level("70"), facts(DeviceFamily.DIMMER))!!
        assertEquals(VoiceState.Level(true, 70), set.after)
        assertEquals(VoiceState.Level(false, 0), capture(lamp("Set Level: 40 %", 40), level("0"), facts(DeviceFamily.DIMMER))!!.after)
    }

    @Test fun theLevelIsOnTheScaleOfTheDevice() {
        val d = lamp("Set Level: 6", 6) { put("MaxDimLevel", 15) }
        val u = capture(d, level("100"), facts(DeviceFamily.DIMMER))!!
        assertEquals(VoiceState.Level(true, 6), u.before)
        assertEquals(VoiceState.Level(true, 15), u.after)
    }

    @Test fun aPercentBlindTakesOnlyALevel() {
        val d = lamp("Set Level: 30 %", 30, 13)
        val u = capture(d, level("80"), facts(DeviceFamily.BLINDS_PERCENT))!!
        assertEquals(VoiceState.Level(true, 30), u.before)
        assertEquals(VoiceState.Level(true, 80), u.after)
        assertNull(capture(d, VoiceAction.On, facts(DeviceFamily.BLINDS_PERCENT)))
        assertNull(capture(d, VoiceAction.Off, facts(DeviceFamily.BLINDS_PERCENT)))
    }

    @Test fun aThermostatKeepsItsSetpoint() {
        val u = capture(heater("19.5"), temp("21"), facts(DeviceFamily.THERMOSTAT, thermo))!!
        assertEquals(VoiceState.Setpoint(BigDecimal("19.5")), u.before)
        assertEquals(VoiceState.Setpoint(BigDecimal("21")), u.after)
    }

    @Test fun nothingIsPutBackForTheRest() {
        for (f in listOf(DeviceFamily.SCENE, DeviceFamily.PUSH, DeviceFamily.BLINDS, DeviceFamily.SELECTOR, DeviceFamily.SENSOR, DeviceFamily.UNKNOWN))
            assertNull(f.toString(), capture(DeviceFixtures.device(status = "Off"), VoiceAction.On, facts(f)))
        val zone = heater()
        assertNull(capture(zone, temp("21"), facts(DeviceFamily.THERMOSTAT, thermo, evohome = true)))
        assertNull(capture(zone, temp("21"), facts(DeviceFamily.THERMOSTAT, null)))
        assertNull(capture(DeviceFixtures.device(type = "Thermostat", status = null, data = "20"), temp("21"), facts(DeviceFamily.THERMOSTAT, thermo)))
        // an on or off is not for a thermostat
        assertNull(capture(zone, VoiceAction.On, facts(DeviceFamily.THERMOSTAT, thermo)))
        // a level that cannot be sent has nothing to put back
        assertNull(capture(lamp("Off"), level("140"), facts(DeviceFamily.DIMMER)))
    }

    @Test fun theSendDecisionCarriesTheUndo() {
        val bounds = VoiceSetpointBounds(5.0, 30.0)
        val d = lamp("Set Level: 40 %", 40)
        val sent = VoiceSend.decide(d, dev, "Test", level("70"), facts(DeviceFamily.DIMMER), bounds, en) as VoiceSendDecision.Send
        assertEquals(VoiceState.Level(true, 70), sent.undo!!.after)
        val off = VoiceSend.decide(d, dev, "Test", VoiceAction.Off, facts(DeviceFamily.DIMMER), bounds, en) as VoiceSendDecision.Send
        assertNotNull(off.undo)
        val t = VoiceSend.decide(heater(), dev, "Test", temp("22"), facts(DeviceFamily.THERMOSTAT, thermo), bounds, en) as VoiceSendDecision.Send
        assertEquals(VoiceState.Setpoint(BigDecimal("22")), t.undo!!.after)
        // a scene has none, a refusal has no send at all
        val scene = DeviceFixtures.device(type = "Scene", name = "Movie")
        val s = VoiceSend.decide(scene, VoiceKey(VoiceTargetKind.SCENE, 5), "Movie", VoiceAction.On, facts(DeviceFamily.SCENE), bounds, en)
        assertNull((s as VoiceSendDecision.Send).undo)
        assertEquals(VoiceSendDecision.Changed, VoiceSend.decide(d, dev, "Other", level("70"), facts(DeviceFamily.DIMMER), bounds, en))
    }

    // restore

    private fun undoOf(d: DevicesInfo, a: VoiceAction, f: VoiceDeviceFacts, key: VoiceKey = dev) = capture(d, a, f, key)!!
    private fun decide(now: DevicesInfo, u: VoiceUndo, f: VoiceDeviceFacts = facts(u.family, thermo)) = VoiceUndoPlan.decide(now, u, f, en)

    @Test fun anInvertedBlindIsPutBackWithItsPolarity() {
        // Blinds: the plan sends Off for the on state of the card, and On for the off state
        val before = DeviceFixtures.device(switchTypeVal = 3, status = "Closed")
        val u = undoOf(before, VoiceAction.On, facts(DeviceFamily.TOGGLE))
        assertEquals(VoiceState.Switch(false), u.before)
        val now = DeviceFixtures.device(switchTypeVal = 3, status = "Open")
        val s = step(decide(now, u))
        assertEquals(DomoticzValues.Json.Url.Set.SWITCHES, s.jsonUrl)
        assertEquals(DomoticzValues.Device.Switch.Action.ON, s.jsonAction)
    }

    @Test fun aSwitchIsPutBackOnOrOff() {
        val offToOn = undoOf(DeviceFixtures.device(status = "Off"), VoiceAction.On, facts(DeviceFamily.TOGGLE))
        assertEquals(DomoticzValues.Device.Switch.Action.OFF, step(decide(DeviceFixtures.device(status = "On"), offToOn)).jsonAction)
        val onToOff = undoOf(DeviceFixtures.device(status = "On"), VoiceAction.Off, facts(DeviceFamily.TOGGLE))
        assertEquals(DomoticzValues.Device.Switch.Action.ON, step(decide(DeviceFixtures.device(status = "Off"), onToOff)).jsonAction)
    }

    @Test fun aGroupIsPutBackWithTheSceneUrl() {
        val key = VoiceKey(VoiceTargetKind.GROUP, 3)
        val u = undoOf(DeviceFixtures.device(type = "Group", status = "Off"), VoiceAction.On, facts(DeviceFamily.GROUP), key)
        val s = step(decide(DeviceFixtures.device(type = "Group", status = "On"), u))
        assertEquals(DomoticzValues.Json.Url.Set.SCENES, s.jsonUrl)
        assertEquals(DomoticzValues.Scene.Action.OFF, s.jsonAction)
    }

    @Test fun aDimmerThatWasOffIsSwitchedOff() {
        val u = undoOf(lamp("Off", 40), VoiceAction.On, facts(DeviceFamily.DIMMER))
        val s = step(decide(lamp("Set Level: 40 %", 40), u))
        assertEquals(DomoticzValues.Device.Switch.Action.OFF, s.jsonAction)
    }

    @Test fun aDimmerThatWasOnGoesBackToItsLevel() {
        // off by voice: the level is what it was
        val u = undoOf(lamp("Set Level: 40 %", 40), VoiceAction.Off, facts(DeviceFamily.DIMMER))
        assertEquals(VoiceState.Level(true, 40), u.before)
        val s = step(decide(lamp("Off", 40), u))
        assertEquals(DomoticzValues.Device.Dimmer.Action.DIM_LEVEL, s.jsonAction)
        assertEquals(40, s.value)
    }

    @Test fun aPercentBlindIsPutBackByItsLevelAlone() {
        val u = undoOf(lamp("Set Level: 30 %", 30, 13), level("80"), facts(DeviceFamily.BLINDS_PERCENT))
        val s = step(decide(lamp("Set Level: 80 %", 80, 13), u))
        assertEquals(DomoticzValues.Device.Dimmer.Action.DIM_LEVEL, s.jsonAction)
        assertEquals(30, s.value)
        val closed = undoOf(lamp("Closed", 0, 13), level("80"), facts(DeviceFamily.BLINDS_PERCENT))
        assertEquals(DomoticzValues.Device.Dimmer.Action.DIM_LEVEL, step(decide(lamp("Set Level: 80 %", 80, 13), closed)).jsonAction)
    }

    @Test fun aBlindSetToZeroOrFullIsStillPutBackWhateverItReports() {
        val f = facts(DeviceFamily.BLINDS_PERCENT)
        val zero = undoOf(lamp("Set Level: 30 %", 30, 13), level("0"), f)
        assertEquals(VoiceState.Level(true, 0), zero.after)
        // at 0% the device reports Open
        assertEquals(30, step(decide(lamp("Open", 0, 13), zero)).value)
        val full = undoOf(lamp("Set Level: 30 %", 30, 13), level("100"), f)
        assertEquals(VoiceState.Level(true, 100), full.after)
        // at 100% the device reports Closed
        assertEquals(30, step(decide(lamp("Closed", 100, 13), full)).value)
        // and a blind that was Closed (on = false) is put back by its level too
        val fromClosed = undoOf(lamp("Closed", 100, 13), level("0"), f)
        assertEquals(100, step(decide(lamp("Open", 0, 13), fromClosed)).value)
        assertTrue(decide(lamp("Set Level: 55 %", 55, 13), zero) is VoiceSendDecision.Changed)
    }

    @Test fun aSetpointIsPutBackInTheRightDirection() {
        val up = undoOf(heater("19.5"), temp("21"), facts(DeviceFamily.THERMOSTAT, thermo))
        val down = step(decide(heater("21.0"), up))
        assertEquals(DomoticzValues.Json.Url.Set.TEMP, down.jsonUrl)
        assertEquals(DomoticzValues.Device.Thermostat.Action.MIN, down.jsonAction)
        assertEquals(19.5, down.doubleValue!!, 0.0)
        val low = undoOf(heater("21.0"), temp("19.5"), facts(DeviceFamily.THERMOSTAT, thermo))
        val raised = step(decide(heater("19.5"), low))
        assertEquals(DomoticzValues.Device.Thermostat.Action.PLUS, raised.jsonAction)
        assertEquals(21.0, raised.doubleValue!!, 0.0)
    }

    // decide

    @Test fun theStateTheCommandLeftAndTheStateBeforeAreBothPutBack() {
        val u = undoOf(DeviceFixtures.device(status = "Off"), VoiceAction.On, facts(DeviceFamily.TOGGLE))
        assertTrue(decide(DeviceFixtures.device(status = "On"), u) is VoiceSendDecision.Send)
        assertTrue(decide(DeviceFixtures.device(status = "Off"), u) is VoiceSendDecision.Send)
        assertNull((decide(DeviceFixtures.device(status = "On"), u) as VoiceSendDecision.Send).undo)
    }

    @Test fun aThirdStateIsChanged() {
        val u = undoOf(lamp("Off", 40), level("70"), facts(DeviceFamily.DIMMER))
        // the command left 70, it was off; somebody set 20 since
        assertEquals(VoiceSendDecision.Changed, decide(lamp("Set Level: 20 %", 20), u))
        assertTrue(decide(lamp("Set Level: 70 %", 70), u) is VoiceSendDecision.Send)
        assertTrue(decide(lamp("Off", 70), u) is VoiceSendDecision.Send)
        val t = undoOf(heater("19.5"), temp("21"), facts(DeviceFamily.THERMOSTAT, thermo))
        assertEquals(VoiceSendDecision.Changed, decide(heater("23.0"), t))
        assertTrue(decide(heater("21.0"), t) is VoiceSendDecision.Send)
        assertTrue(decide(heater("19.5"), t) is VoiceSendDecision.Send)
        assertEquals(VoiceSendDecision.Changed, decide(DeviceFixtures.device(type = "Thermostat", status = null, data = "20"), t))
    }

    @Test fun aRenamedDeviceIsChanged() {
        val u = undoOf(DeviceFixtures.device(status = "Off"), VoiceAction.On, facts(DeviceFamily.TOGGLE))
        assertEquals(VoiceSendDecision.Changed, decide(DeviceFixtures.device(status = "On", name = "Other"), u))
        assertTrue(decide(DeviceFixtures.device(status = "On", name = "test"), u) is VoiceSendDecision.Send)
    }

    @Test fun aDeviceThatIsNowProtectedOrALockIsRefused() {
        val u = undoOf(DeviceFixtures.device(status = "Off"), VoiceAction.On, facts(DeviceFamily.TOGGLE))
        val prot = DeviceFixtures.device(status = "On") { put("Protected", true) }
        assertEquals(VoiceSendDecision.Refused(VoiceRefusal.PROTECTED), decide(prot, u))
        assertEquals(VoiceSendDecision.Refused(VoiceRefusal.LOCK), decide(DeviceFixtures.device(status = "On", switchTypeVal = 19), u))
        // the refusal comes before a changed name
        assertEquals(VoiceSendDecision.Refused(VoiceRefusal.PROTECTED), decide(DeviceFixtures.device(status = "On", name = "x") { put("Protected", true) }, u))
    }

    @Test fun aChangedFamilyIsChanged() {
        val u = undoOf(DeviceFixtures.device(status = "Off"), VoiceAction.On, facts(DeviceFamily.TOGGLE))
        assertEquals(VoiceSendDecision.Changed, VoiceUndoPlan.decide(DeviceFixtures.device(status = "On"), u, facts(DeviceFamily.DIMMER), en))
    }

    // window

    @Test fun theWindowIsClamped() {
        assertEquals(10_000L, VoiceUndoPlan.WINDOW_MS)
        assertEquals(10_000L, VoiceUndoPlan.window(0))
        assertEquals(10_000L, VoiceUndoPlan.window(4_000))
        assertEquals(10_000L, VoiceUndoPlan.window(10_000))
        assertEquals(17_000L, VoiceUndoPlan.window(17_000))
        assertEquals(30_000L, VoiceUndoPlan.window(30_000))
        assertEquals(30_000L, VoiceUndoPlan.window(120_000))
        assertEquals(10_000L, VoiceUndoPlan.window(-5))
    }

    @Test fun theSaveOfferKeepsTheSheetOpenAfterUndo() {
        assertEquals(VoiceUndoPlan.WINDOW_MS, VoiceUndoPlan.closeIn(0L, true, true, 100L))
        assertEquals(VoiceUndoPlan.WINDOW_MS, VoiceUndoPlan.closeIn(null, true, true, 100L))
        assertEquals(0L, VoiceUndoPlan.closeIn(null, true, false, 100L))
        assertEquals(0L, VoiceUndoPlan.closeIn(-5L, true, false, 100L))
        assertEquals(100L, VoiceUndoPlan.closeIn(null, false, false, 100L))
    }

    @Test fun sameComparesLevelsByOnAndRawWhenOn() {
        assertTrue(VoiceUndoPlan.same(VoiceState.Level(false, 10), VoiceState.Level(false, 90)))
        assertTrue(!VoiceUndoPlan.same(VoiceState.Level(true, 10), VoiceState.Level(true, 90)))
        assertTrue(VoiceUndoPlan.same(VoiceState.Level(true, 10), VoiceState.Level(true, VoiceState.Level.UNKNOWN)))
        assertTrue(!VoiceUndoPlan.same(VoiceState.Level(true, 10), VoiceState.Level(false, 10)))
        assertTrue(!VoiceUndoPlan.same(VoiceState.Switch(true), VoiceState.Level(true, 1)))
        assertTrue(VoiceUndoPlan.same(VoiceState.Setpoint(BigDecimal("20")), VoiceState.Setpoint(BigDecimal("20.0005"))))
        assertTrue(!VoiceUndoPlan.same(VoiceState.Setpoint(BigDecimal("20")), VoiceState.Setpoint(BigDecimal("20.01"))))
    }
}
