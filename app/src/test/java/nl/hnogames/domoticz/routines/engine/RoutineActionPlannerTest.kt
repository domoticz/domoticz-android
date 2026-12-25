package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.speech.SwitchCommandPlan
import nl.hnogames.domoticz.speech.VoiceSetpointBounds
import nl.hnogames.domoticz.routines.StarterCommandPlan
import nl.hnogames.domoticz.routines.SwitchDevice
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.SwitchExecutor.PlannedStep
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.RunOutcome
import nl.hnogames.domoticz.routines.run.MemberResult
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.device.color.ColorJsonSupport
import nl.hnogames.domoticz.ui.device.color.ColorSendPlan
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class RoutineActionPlannerTest {
    private val sw = DomoticzValues.Json.Url.Set.SWITCHES
    private val sc = DomoticzValues.Json.Url.Set.SCENES
    private val temp = DomoticzValues.Json.Url.Set.TEMP
    private val ON = DomoticzValues.Device.Switch.Action.ON
    private val OFF = DomoticzValues.Device.Switch.Action.OFF
    private val DIM = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL

    private val mapper = DeviceUiMapper(MapperConfig(tempSign = "C"), DeviceFixtures.FakeLabels)
    private val bounds = VoiceSetpointBounds(10.0, 30.0)

    private fun action(command: RoutineCommand, value: Double? = null, scene: Boolean = false, name: String = "Test", idx: Int = 1,
                       levelName: String? = null) =
        RoutineAction(idx, name, scene, command, value, levelName = levelName)

    private fun plan(
        a: RoutineAction, d: DevicesInfo?, kind: StarterKind = StarterKind.NFC, event: StarterEvent = StarterEvent.FIRE,
    ) = RoutineActionPlanner.plan(a, kind, event, d, mapper, bounds, Locale.ENGLISH, DeviceFixtures.FakeLabels)

    private fun send(url: Int, act: Int, value: Int = 0, double: Double? = null) =
        RoutinePlan.Step(PlannedStep.Send(url, act, value, double))

    private fun refused(r: RoutineRefusal) = RoutinePlan.Refused(r)

    private fun device(type: Int = 0, status: String? = "Off", extra: org.json.JSONObject.() -> Unit = {}) =
        DeviceFixtures.device(switchTypeVal = type, status = status, extra = extra)

    private fun scene(type: String = "Scene", status: String? = "Off", protected: Boolean = false) =
        DeviceFixtures.device(type = type, subType = null, switchType = null, status = status) { put("Protected", protected) }

    private fun thermostat(extra: org.json.JSONObject.() -> Unit = {}) =
        DeviceFixtures.sensor(type = "Thermostat", subType = "SetPoint") {
            put("Name", "Test")
            put("SetPoint", "20.0")
            extra()
        }

    @Test fun onAndOff() {
        assertEquals(send(sw, ON), plan(action(RoutineCommand.ON), device()))
        assertEquals(send(sw, OFF), plan(action(RoutineCommand.OFF), device()))
    }

    @Test fun invertedBlinds() {
        for (t in listOf(3, 13, 21)) {
            assertEquals(send(sw, OFF), plan(action(RoutineCommand.ON), device(t, "Closed")))
            assertEquals(send(sw, ON), plan(action(RoutineCommand.OFF), device(t, "Open")))
            assertEquals(send(sw, OFF), plan(action(RoutineCommand.TOGGLE), device(t, "Closed")))
            assertEquals(send(sw, ON), plan(action(RoutineCommand.TOGGLE), device(t, "Open")))
        }
    }

    @Test fun toggleFlipsAKnownState() {
        assertEquals(send(sw, ON), plan(action(RoutineCommand.TOGGLE), device(status = "Off")))
        assertEquals(send(sw, OFF), plan(action(RoutineCommand.TOGGLE), device(status = "On")))
    }

    @Test fun toggleOfAnUnknownStateIsRefused() {
        for (s in listOf(null, "", "Stopped", "Mixed")) {
            assertEquals(refused(RoutineRefusal.UNKNOWN_STATE), plan(action(RoutineCommand.TOGGLE), device(3, s)))
        }
    }

    @Test fun aPushButtonIsNotToggled() {
        assertEquals(refused(RoutineRefusal.UNSUPPORTED), plan(action(RoutineCommand.TOGGLE), device(9)))
        assertEquals(send(sw, ON), plan(action(RoutineCommand.ON), device(9)))
    }

    @Test fun levelUsesTheDeviceScale() {
        val dimmer = device(7) { put("MaxDimLevel", 15) }
        assertEquals(send(sw, DIM, 8), plan(action(RoutineCommand.LEVEL, 50.0), dimmer))
        assertEquals(send(sw, DIM, 0), plan(action(RoutineCommand.LEVEL, 0.0), dimmer))
        assertEquals(send(sw, DIM, 15), plan(action(RoutineCommand.LEVEL, 100.0), dimmer))
    }

    @Test fun levelLimits() {
        val dimmer = device(7)
        assertEquals(refused(RoutineRefusal.LEVEL_RANGE), plan(action(RoutineCommand.LEVEL, -1.0), dimmer))
        assertEquals(refused(RoutineRefusal.LEVEL_RANGE), plan(action(RoutineCommand.LEVEL, 101.0), dimmer))
        assertEquals(refused(RoutineRefusal.LEVEL_WHOLE), plan(action(RoutineCommand.LEVEL, 1.5), dimmer))
        assertEquals(refused(RoutineRefusal.BAD_VALUE), plan(action(RoutineCommand.LEVEL), dimmer))
        assertEquals(refused(RoutineRefusal.BAD_VALUE), plan(action(RoutineCommand.LEVEL, Double.NaN), dimmer))
        assertEquals(refused(RoutineRefusal.CHANGED), plan(action(RoutineCommand.LEVEL, 50.0), device()))
    }

    @Test fun setpointWithinTheDevicesRange() {
        val t = thermostat { put("min", 15.0); put("max", 25.0); put("step", 0.5) }
        val up = DomoticzValues.Device.Thermostat.Action.PLUS
        val down = DomoticzValues.Device.Thermostat.Action.MIN
        assertEquals(send(temp, up, 0, 25.0), plan(action(RoutineCommand.SETPOINT, 25.0), t))
        assertEquals(send(temp, down, 0, 15.0), plan(action(RoutineCommand.SETPOINT, 15.0), t))
        assertEquals(refused(RoutineRefusal.SETPOINT_RANGE), plan(action(RoutineCommand.SETPOINT, 25.5), t))
        assertEquals(refused(RoutineRefusal.SETPOINT_RANGE), plan(action(RoutineCommand.SETPOINT, 14.5), t))
        assertEquals(refused(RoutineRefusal.SETPOINT_STEP), plan(action(RoutineCommand.SETPOINT, 20.2), t))
        assertEquals(refused(RoutineRefusal.BAD_VALUE), plan(action(RoutineCommand.SETPOINT), t))
        // without a range of its own the preferences bound it
        assertEquals(refused(RoutineRefusal.SETPOINT_RANGE), plan(action(RoutineCommand.SETPOINT, 31.0), thermostat()))
        assertEquals(refused(RoutineRefusal.CHANGED), plan(action(RoutineCommand.SETPOINT, 20.0), device()))
    }

    @Test fun selectorLevelMustStillExist() {
        // FakeLabels: Off, Low, Mid, High
        val selector = device(18) { put("LevelNames", "Off|Low|Mid|High") }
        fun level(value: Double?, name: String?) = action(RoutineCommand.SELECTOR_LEVEL, value, levelName = name)
        assertEquals(send(sw, DIM, 30), plan(level(30.0, "High"), selector))
        assertEquals(send(sw, DIM, 0), plan(level(0.0, "Off"), selector))
        assertEquals(refused(RoutineRefusal.NO_SUCH_LEVEL), plan(level(30.0, "Away"), selector))
        val offHidden = device(18) { put("LevelNames", "Off|Low|Mid|High"); put("LevelOffHidden", true) }
        assertEquals(refused(RoutineRefusal.NO_SUCH_LEVEL), plan(level(0.0, "Off"), offHidden))
        // a number without the name of the level is not enough
        assertEquals(refused(RoutineRefusal.BAD_VALUE), plan(level(30.0, null), selector))
        assertEquals(refused(RoutineRefusal.BAD_VALUE), plan(level(null, "High"), selector))
        assertEquals(refused(RoutineRefusal.CHANGED), plan(level(10.0, "Low"), device()))
    }

    @Test fun scenesOnlyOnAndGroupsOnOrOff() {
        val on = action(RoutineCommand.ON, scene = true)
        val off = action(RoutineCommand.OFF, scene = true)
        assertEquals(send(sc, DomoticzValues.Scene.Action.ON), plan(on, scene()))
        assertEquals(refused(RoutineRefusal.UNSUPPORTED), plan(off, scene()))
        assertEquals(send(sc, DomoticzValues.Scene.Action.ON), plan(on, scene("Group")))
        assertEquals(send(sc, DomoticzValues.Scene.Action.OFF), plan(off, scene("Group")))
        for (c in listOf(RoutineCommand.TOGGLE, RoutineCommand.LEVEL, RoutineCommand.SETPOINT, RoutineCommand.SELECTOR_LEVEL)) {
            assertEquals(refused(RoutineRefusal.UNSUPPORTED), plan(action(c, 10.0, scene = true), scene("Group")))
        }
    }

    @Test fun locksSecurityAndProtectedAreAlwaysRefused() {
        val panel = DeviceFixtures.device(subType = "Security Panel", switchType = "Security")
        val cases = listOf(
            device(19) to RoutineRefusal.LOCK,
            device(20) to RoutineRefusal.LOCK,
            panel to RoutineRefusal.LOCK,
            device { put("Protected", true) } to RoutineRefusal.PROTECTED,
        )
        for ((d, reason) in cases) for (c in RoutineCommand.values()) {
            assertEquals(refused(reason), plan(action(c, 10.0), d))
        }
        for (type in listOf("Scene", "Group")) for (c in listOf(RoutineCommand.ON, RoutineCommand.FOLLOW_TRIGGER)) {
            assertEquals(refused(RoutineRefusal.PROTECTED), plan(action(c, scene = true), scene(type, protected = true)))
        }
    }

    @Test fun missingRenamedAndOfAnotherKind() {
        for (c in listOf(RoutineCommand.ON, RoutineCommand.FOLLOW_TRIGGER)) {
            assertEquals(refused(RoutineRefusal.MISSING), plan(action(c), null))
            assertEquals(refused(RoutineRefusal.MISSING), plan(action(c, idx = 2), device()))
            assertEquals(refused(RoutineRefusal.CHANGED), plan(action(c, name = "Other"), device()))
            assertEquals(refused(RoutineRefusal.CHANGED), plan(action(c, scene = true), device()))
            assertEquals(refused(RoutineRefusal.CHANGED), plan(action(c), scene()))
        }
    }

    private fun lampOf(sub: String, extra: org.json.JSONObject.() -> Unit = {}) =
        DeviceFixtures.device(type = "Color Switch", subType = sub, switchTypeVal = 7) {
            put("Color", "{}")
            put("MaxDimLevel", 100)
            extra()
        }

    private fun colour(color: String?, value: Double? = 80.0) =
        RoutineAction(1, "Test", false, RoutineCommand.COLOR, value, color = color)

    private fun colourStep(plan: ColorSendPlan, level: Int? = null) = RoutinePlan.Step(PlannedStep.Colour(plan, level))

    @Test fun colourIsSentAsTheColourSheetSendsIt() {
        ColorJsonSupport.clear()
        assertEquals(colourStep(ColorSendPlan.Json(255, 0, 0, 80)), plan(colour("rgb:FF0000"), lampOf("RGBWW")))
        assertEquals(colourStep(ColorSendPlan.Hue(0, 80, true)), plan(colour("rgb:FFFFFF"), lampOf("RGBWW")))
        // a white temperature is followed by the level, on the scale of the lamp
        assertEquals(
            colourStep(ColorSendPlan.Kelvin(30), 12),
            plan(colour("kelvin:30"), lampOf("WW") { put("MaxDimLevel", 15) }),
        )
        // the hue for a lamp whose JSON was refused before
        ColorJsonSupport.markFailed("s1", 1)
        val onS1 = RoutineActionPlanner.plan(
            colour("rgb:00FF00"), StarterKind.NFC, StarterEvent.FIRE, lampOf("RGBWW"), mapper, bounds, Locale.ENGLISH,
            DeviceFixtures.FakeLabels, serverId = "s1",
        )
        assertEquals(colourStep(ColorSendPlan.Hue(120, 80, false)), onS1)
        ColorJsonSupport.clear()
    }

    @Test fun colourIsRefusedWhenTheLampCannotTakeIt() {
        val bad = refused(RoutineRefusal.BAD_VALUE)
        for (color in listOf(null, "", "{}", "rgb:12345", "rgb:GG0000", "kelvin:101", "kelvin:-1", "kelvin:NaN")) {
            assertEquals(color, bad, plan(colour(color), lampOf("RGBWW")))
        }
        for (value in listOf(null, 0.0, 101.0, 50.5, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertEquals("$value", bad, plan(colour("rgb:FF0000", value), lampOf("RGBWW")))
        }
        val changed = refused(RoutineRefusal.CHANGED)
        assertEquals(changed, plan(colour("rgb:FF0000"), lampOf("WW")))
        assertEquals(changed, plan(colour("kelvin:30"), lampOf("RGB")))
        assertEquals(changed, plan(colour("rgb:FF0000"), device(7)))
        assertEquals(refused(RoutineRefusal.PROTECTED), plan(colour("rgb:FF0000"), lampOf("RGB") { put("Protected", true) }))
        assertEquals(changed, plan(colour("rgb:FF0000").copy(name = "Other"), lampOf("RGB")))
        assertEquals(
            refused(RoutineRefusal.UNSUPPORTED),
            plan(colour("rgb:FF0000").copy(isSceneOrGroup = true), scene()),
        )
    }

    @Test fun followTriggerIsWhatTheTriggerWouldSend() {
        data class Case(val device: DevicesInfo, val isScene: Boolean)

        val states = listOf("Off", "On", "Mixed", "Stopped", null)
        val cases = (0..22).filter { it != 19 && it != 20 }.flatMap { type -> states.map { Case(device(type, it), false) } } +
            listOf("Scene", "Group").flatMap { type -> states.map { Case(scene(type, it), true) } }
        for (kind in StarterKind.values()) for (event in StarterEvent.values()) for (case in cases) {
            val d = case.device
            val facts = SwitchDevice(d.switchTypeVal, d.statusBoolean, d.status, null, if (case.isScene) d.type else null)
            val expected = StarterCommandPlan.plan(kind, event, facts, case.isScene, null)
                ?.let { send(it.jsonUrl, it.jsonAction, it.jsonValue) } ?: RoutinePlan.Step(PlannedStep.NoOp)
            assertEquals(
                "$kind $event ${d.switchTypeVal} ${d.type} ${d.status}",
                expected,
                plan(action(RoutineCommand.FOLLOW_TRIGGER, scene = case.isScene), d, kind, event),
            )
        }
    }

    @Test fun followTriggerLeavingSendsNothingToAScene() {
        val follow = action(RoutineCommand.FOLLOW_TRIGGER, scene = true)
        for (event in listOf(StarterEvent.EXIT, StarterEvent.DISCONNECT)) {
            assertEquals(RoutinePlan.Step(PlannedStep.NoOp), plan(follow, scene("Scene", "On"), StarterKind.GEOFENCE, event))
            assertEquals(send(sc, DomoticzValues.Scene.Action.OFF, 0), plan(follow, scene("Group", "On"), StarterKind.GEOFENCE, event))
        }
    }

    @Test fun followTriggerWithAStoredValueIsRefused() {
        assertEquals(refused(RoutineRefusal.BAD_VALUE), plan(action(RoutineCommand.FOLLOW_TRIGGER, 10.0), device(18)))
    }

    private fun selector(names: String, status: String = "Off", hidden: Boolean = false) =
        device(18, status) { put("LevelNames", names); put("LevelOffHidden", hidden) }

    @Test fun followTriggerWithALevelIsWhatTheTriggerWouldSend() {
        val names = listOf("Off", "Home", "Away")
        for (status in listOf("Off", "Home", "Away", "Mixed")) for (kind in StarterKind.values()) for (event in StarterEvent.values()) {
            val d = selector("Off|Home|Away", status)
            val facts = SwitchDevice(18, d.statusBoolean, d.status, names, null)
            val expected = StarterCommandPlan.plan(kind, event, facts, false, "Away")
                ?.let { send(it.jsonUrl, it.jsonAction, it.jsonValue) } ?: RoutinePlan.Step(PlannedStep.NoOp)
            assertEquals(
                "$kind $event $status",
                expected, plan(action(RoutineCommand.FOLLOW_TRIGGER, levelName = "Away"), d, kind, event),
            )
        }
    }

    @Test fun enterSetsTheLevelAndExitOnlyUndoesItsOwn() {
        val away = action(RoutineCommand.FOLLOW_TRIGGER, levelName = "Away")
        fun run(event: StarterEvent, status: String) =
            plan(away, selector("Off|Home|Away", status), StarterKind.GEOFENCE, event)
        assertEquals(send(sw, DIM, 20), run(StarterEvent.ENTER, "Off"))
        assertEquals(send(sw, DIM, 0), run(StarterEvent.EXIT, "Away"))
        assertEquals(RoutinePlan.Step(PlannedStep.NoOp), run(StarterEvent.EXIT, "Home"))
    }

    @Test fun aLevelNameThatIsGoneIsRefused() {
        val away = action(RoutineCommand.FOLLOW_TRIGGER, levelName = "Away")
        for (event in StarterEvent.values()) for (d in listOf(selector("Off|Home|Holiday"), device(18), device())) {
            assertEquals(refused(RoutineRefusal.NO_SUCH_LEVEL), plan(away, d, StarterKind.GEOFENCE, event))
        }
        assertEquals(
            refused(RoutineRefusal.NO_SUCH_LEVEL),
            plan(action(RoutineCommand.SELECTOR_LEVEL, 20.0, levelName = "Away"), selector("Off|Home|Holiday")),
        )
    }

    @Test fun selectorLevelFollowsTheStoredName() {
        val away = action(RoutineCommand.SELECTOR_LEVEL, 20.0, levelName = "Away")
        assertEquals(send(sw, DIM, 10), plan(away, selector("Off|Away|Home")))
        val off = action(RoutineCommand.SELECTOR_LEVEL, 0.0, levelName = "Off")
        assertEquals(refused(RoutineRefusal.NO_SUCH_LEVEL), plan(off, selector("Off|Home", hidden = true)))
    }

    @Test fun aValueWhereNoneBelongsIsRefused() {
        for (c in listOf(RoutineCommand.ON, RoutineCommand.OFF, RoutineCommand.TOGGLE)) {
            assertEquals(refused(RoutineRefusal.BAD_VALUE), plan(action(c, 10.0), device()))
        }
        for (c in listOf(RoutineCommand.ON, RoutineCommand.OFF, RoutineCommand.TOGGLE, RoutineCommand.LEVEL)) {
            assertEquals(refused(RoutineRefusal.BAD_VALUE), plan(action(c, levelName = "Away"), device(7)))
        }
        assertEquals(
            refused(RoutineRefusal.BAD_VALUE),
            plan(action(RoutineCommand.FOLLOW_TRIGGER, scene = true, levelName = "Away"), scene("Group")),
        )
    }

    @Test fun everyOutcomeHasAMemberResult() {
        val expected = mapOf(
            RunOutcome.SENT to MemberResult.Sent,
            RunOutcome.WRONG_CODE to MemberResult.Refused("why"),
            RunOutcome.REJECTED to MemberResult.Refused("why"),
            RunOutcome.FAILED to MemberResult.NoAnswer,
            RunOutcome.SERVER_MISSING to MemberResult.MissingServer,
            RunOutcome.NOTHING_TO_SEND to MemberResult.AlreadyInState,
            RunOutcome.REFUSED to MemberResult.Refused("why"),
            RunOutcome.SIGN_IN_NEEDED to MemberResult.Refused(RoutineRefusal.SIGN_IN.name),
        )
        assertEquals(RunOutcome.values().toSet(), expected.keys)
        for ((outcome, result) in expected) assertEquals(result, RoutineActionPlanner.memberResult(outcome, "why"))
    }

    @Test fun aSpokenPhraseFollowsAsThePhrasesOwnActionDoes() {
        fun spoken(a: RoutineAction, d: DevicesInfo, word: SpeechAction) = RoutineActionPlanner.plan(
            a, StarterKind.SPEECH, StarterEvent.FIRE, d, mapper, bounds, Locale.ENGLISH, DeviceFixtures.FakeLabels, spoken = word,
        )
        // what a phrase's own action sent
        fun own(a: RoutineAction, d: DevicesInfo, word: SpeechAction) = SwitchCommandPlan.plan(
            d.switchTypeVal, d.statusBoolean, a.isSceneOrGroup, if (a.isSceneOrGroup) d.type else null, d.levelNames,
            word.jsonAction, a.levelName,
        ).let { PlannedStep.Send(it.jsonUrl, it.jsonAction, it.jsonValue) }
        val follow = action(RoutineCommand.FOLLOW_TRIGGER)
        val cases = listOf(
            follow to device(status = "Off"), follow to device(status = "On"),
            follow to device(3, "Open"), follow to device(3, "Closed"),
            action(RoutineCommand.FOLLOW_TRIGGER, scene = true) to scene("Group", "On"),
            action(RoutineCommand.FOLLOW_TRIGGER, scene = true) to scene(),
        )
        for ((a, d) in cases) for (word in SpeechAction.values()) {
            assertEquals("$word", RoutinePlan.Step(own(a, d, word)), spoken(a, d, word))
        }
        assertEquals(send(sw, OFF), spoken(follow, device(status = "Off"), SpeechAction.OFF))
        for (word in SpeechAction.values()) assertEquals(send(sw, ON), spoken(action(RoutineCommand.ON), device(), word))
    }

    private val lockType = DomoticzValues.Device.Type.Value.DOORLOCK

    private fun lock(protected: Boolean = false) = DeviceFixtures.device(switchTypeVal = lockType, status = "Locked") {
        put("Protected", protected)
    }

    private fun alarm() = DeviceFixtures.device(
        subType = DomoticzValues.Device.SubType.Name.SECURITYPANEL,
        switchType = DomoticzValues.Device.Type.Name.SECURITY, status = "Normal",
    )

    private fun protectedSwitch() = device { put("Protected", true) }

    private val follow = action(RoutineCommand.FOLLOW_TRIGGER)
    private val exact = follow.copy(exact = true)

    /** What [nl.hnogames.domoticz.routines.SwitchExecutor.run] sends for this device. */
    private fun asStarter(d: DevicesInfo, kind: StarterKind, event: StarterEvent, value: String? = null): RoutinePlan {
        val facts = SwitchDevice(d.switchTypeVal, d.statusBoolean, d.status, d.levelNames, null)
        val c = StarterCommandPlan.plan(kind, event, facts, false, value) ?: return RoutinePlan.Step(PlannedStep.NoOp)
        return send(c.jsonUrl, c.jsonAction, c.jsonValue)
    }

    @Test fun anActionNotMarked_stillRefusesLocksAlarmsAndProtectedDevices() {
        for (kind in StarterKind.values()) {
            assertEquals(refused(RoutineRefusal.LOCK), plan(follow, lock(), kind))
            assertEquals(refused(RoutineRefusal.LOCK), plan(action(RoutineCommand.ON), lock(), kind))
            assertEquals(refused(RoutineRefusal.LOCK), plan(follow, alarm(), kind))
            assertEquals(refused(RoutineRefusal.PROTECTED), plan(follow, protectedSwitch(), kind))
        }
    }

    @Test fun exact_sendsWhatTheStarterSent() {
        val devices = listOf(lock(), lock(protected = true), alarm(), protectedSwitch(), device(), device(status = "On"))
        for (d in devices) for (kind in StarterKind.values().filter { it != StarterKind.SPEECH }) for (event in StarterEvent.values()) {
            assertEquals(asStarter(d, kind, event), plan(exact, d, kind, event))
        }
    }

    @Test fun exact_skipsTheRenameAndMissingLevelRefusals() {
        val renamed = exact.copy(name = "Old name")
        assertEquals(asStarter(device(), StarterKind.NFC, StarterEvent.FIRE), plan(renamed, device()))
        assertEquals(refused(RoutineRefusal.CHANGED), plan(follow.copy(name = "Old name"), device()))
        val selector = DeviceFixtures.device(switchTypeVal = DomoticzValues.Device.Type.Value.SELECTOR, status = "Off")
        assertEquals(
            asStarter(selector, StarterKind.NFC, StarterEvent.FIRE, "Gone"),
            plan(exact.copy(levelName = "Gone"), selector),
        )
        assertEquals(refused(RoutineRefusal.NO_SUCH_LEVEL), plan(follow.copy(levelName = "Gone"), selector))
        // a changed command is no longer the starter's own
        assertEquals(refused(RoutineRefusal.LOCK), plan(action(RoutineCommand.ON).copy(exact = true), lock()))
    }

    @Test fun voiceNeverRunsALockOrAlarm_butMayRunAProtectedDevice() {
        for (a in listOf(exact, follow.copy(allowGuarded = true), action(RoutineCommand.ON).copy(allowGuarded = true))) {
            for (d in listOf(lock(), lock(protected = true), alarm())) {
                assertEquals(refused(RoutineRefusal.LOCK), plan(a, d, StarterKind.SPEECH))
            }
            val sent = plan(a, protectedSwitch(), StarterKind.SPEECH) as RoutinePlan.Step
            assertEquals(sw, (sent.step as PlannedStep.Send).jsonUrl)
        }
    }

    @Test fun anUnconfirmedImport_getsNothingThroughTheGuard() {
        val exact = action(RoutineCommand.FOLLOW_TRIGGER).copy(exact = true)
        for (a in listOf(exact, action(RoutineCommand.ON).copy(allowGuarded = true))) {
            val unconfirmed = a.copy(unconfirmed = true)
            assertEquals(refused(RoutineRefusal.LOCK), plan(unconfirmed, lock()))
            assertEquals(refused(RoutineRefusal.PROTECTED), plan(unconfirmed, protectedSwitch()))
            assertEquals(true, RoutineActionPlanner.checksMembers(unconfirmed, StarterKind.NFC))
        }
    }

    @Test fun allowGuarded_runsALockOrProtectedDevice_withTheOtherRefusalsKept() {
        val on = action(RoutineCommand.ON).copy(allowGuarded = true)
        assertEquals(send(sw, ON), plan(on, lock()))
        assertEquals(send(sw, ON), plan(on, protectedSwitch()))
        assertEquals(refused(RoutineRefusal.CHANGED), plan(on.copy(name = "Old name"), lock()))
        val dimmer = DeviceFixtures.device(switchTypeVal = DomoticzValues.Device.Type.Value.DIMMER) {
            put("Protected", true)
            put("MaxDimLevel", 100)
        }
        val level = action(RoutineCommand.LEVEL, 40.0)
        assertEquals(send(sw, DIM, 40), plan(level.copy(allowGuarded = true), dimmer))
        assertEquals(refused(RoutineRefusal.PROTECTED), plan(level, dimmer))
    }

    @Test fun membersAreReadForAllButAnExactActionNotStartedByVoice() {
        for (kind in StarterKind.values()) {
            assertEquals(kind == StarterKind.SPEECH, RoutineActionPlanner.checksMembers(exact, kind))
            assertEquals(true, RoutineActionPlanner.checksMembers(follow.copy(allowGuarded = true), kind))
        }
    }
}
