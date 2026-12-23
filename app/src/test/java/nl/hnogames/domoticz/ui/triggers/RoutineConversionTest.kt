package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.TriggerCommandPlan
import nl.hnogames.domoticz.triggers.TriggerDevice
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.ClaimState
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineActionPlanner
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutinePlan
import nl.hnogames.domoticz.speech.VoiceSetpointBounds
import nl.hnogames.domoticz.triggers.TriggerExecutor.PlannedStep
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class RoutineConversionTest {
    private val labels = DeviceFixtures.FakeLabels
    private val mapper = DeviceUiMapper(MapperConfig(tempSign = "C"), labels)
    private val bounds = VoiceSetpointBounds(10.0, 30.0)

    private fun draft(value: String? = null, scene: Boolean = false, password: String = "", idx: Int = 1) = TriggerDraft(
        TriggerKey("a"), name = "Door", deviceIdx = idx, isSceneOrGroup = scene, value = value, password = password,
        serverId = "s1", serverName = "Home",
    )

    private fun row(draft: TriggerDraft = draft(), state: TriggerServerState = TriggerServerState.Active) = TriggerRow(draft, state)

    private fun device(type: Int = 0, status: String = "Off", levels: String? = null, protected: Boolean = false) =
        DeviceFixtures.device(switchTypeVal = type, status = status) {
            levels?.let { put("LevelNames", it) }
            put("Protected", protected)
        }

    private fun scene(type: String, status: String = "Off") =
        DeviceFixtures.device(type = type, subType = null, switchType = null, status = status)

    private fun convert(kind: TriggerKind, draft: TriggerDraft, device: DevicesInfo, members: SceneBlock? = null) =
        RoutineConversion.convert(kind, draft, "s1", "Home", device, members, "Door", labels)

    private fun routine(kind: TriggerKind, draft: TriggerDraft, device: DevicesInfo): Routine =
        (convert(kind, draft, device) as RoutineConversion.Result.Done).routine

    private fun refused(reason: RoutineConversion.Refusal) = RoutineConversion.Result.Refused(reason)

    private val kinds = TriggerKind.values().filter { it != TriggerKind.SPEECH }

    @Test fun convertedRoutine_sendsWhatTheTriggerSends_forEveryKindAndEvent() {
        val levels = "Off|Low|High"
        val devices = ArrayList<Pair<DevicesInfo, String?>>()
        for (status in listOf("On", "Off")) {
            // switch, blinds, push on, push off, dimmer, inverted lock is a lock and is refused
            for (type in listOf(0, 3, 9, 10, 7, 13)) devices += device(type, status) to null
            devices += scene("Scene", status) to null
            devices += scene("Group", status) to null
            devices += scene("Group", status) to "Low"
        }
        for (status in listOf("Off", "Low", "High")) {
            devices += device(18, status, levels) to "Low"
            devices += device(18, status, levels) to ""
        }
        for (kind in kinds) for ((device, value) in devices) {
            val isScene = device.type == "Scene" || device.type == "Group"
            val routine = routine(kind, draft(value, isScene), device)
            assertEquals(RoutineConversion.events(kind), routine.triggers.map { it.event })
            val action = routine.actions.single()
            assertEquals(RoutineCommand.FOLLOW_TRIGGER, action.command)
            for (event in RoutineConversion.events(kind)) {
                val original = TriggerCommandPlan.plan(
                    kind, event,
                    TriggerDevice(device.switchTypeVal, device.statusBoolean, device.status, labels.levelNames(device), if (isScene) device.type else null),
                    isScene, value,
                )
                val expected = if (original == null) PlannedStep.NoOp
                else PlannedStep.Send(original.jsonUrl, original.jsonAction, original.jsonValue)
                val planned = RoutineActionPlanner.plan(action, kind, event, device, mapper, bounds, Locale.ENGLISH, labels)
                // a scene or push button ignores the value, so dropping it changes no command
                assertEquals("$kind $event ${device.switchTypeVal} ${device.type} $value", RoutinePlan.Step(expected), planned)
            }
        }
    }

    @Test fun pushButtonValue_isDroppedOnlyWhereTheTriggerIgnoresIt() {
        assertNull(routine(TriggerKind.NFC, draft("Low"), device(9)).actions.single().levelName)
        // leaving with a value sends nothing unless the status shows it, so dropping it would add a command
        assertEquals(refused(RoutineConversion.Refusal.OLD_VALUE), convert(TriggerKind.WIFI, draft("Low"), device(9)))
    }

    @Test fun aStatusThatEqualsTheValue_doesNotHideThatTheValueMatters() {
        assertEquals(refused(RoutineConversion.Refusal.OLD_VALUE), convert(TriggerKind.WIFI, draft("Low"), device(9, status = "Low")))
    }

    @Test fun routineTakesSourceServerAndDeviceName() {
        val routine = routine(TriggerKind.WIFI, draft(), device())
        assertEquals(listOf("a", "a"), routine.triggers.map { it.source })
        assertEquals("s1", routine.serverId)
        assertEquals("Test", routine.actions.single().name)
        assertEquals(true, routine.enabled)
    }

    @Test fun values() {
        assertNull(routine(TriggerKind.NFC, draft(""), device(18, levels = "Off|Low")).actions.single().levelName)
        assertEquals("Low", routine(TriggerKind.NFC, draft("Low"), device(18, levels = "Off|Low")).actions.single().levelName)
        assertNull(routine(TriggerKind.NFC, draft("Low", scene = true), scene("Scene")).actions.single().levelName)
        assertEquals(
            refused(RoutineConversion.Refusal.LEVEL_GONE),
            convert(TriggerKind.NFC, draft("Gone"), device(18, levels = "Off|Low")),
        )
        // a plain switch gets a level command today, so the value cannot be dropped
        assertEquals(refused(RoutineConversion.Refusal.OLD_VALUE), convert(TriggerKind.NFC, draft("Low"), device(0)))
    }

    @Test fun deviceRefusals() {
        assertEquals(refused(RoutineConversion.Refusal.LOCK), convert(TriggerKind.NFC, draft(), device(19)))
        assertEquals(refused(RoutineConversion.Refusal.LOCK), convert(TriggerKind.NFC, draft(), device(20)))
        assertEquals(
            refused(RoutineConversion.Refusal.LOCK),
            convert(TriggerKind.NFC, draft(), DeviceFixtures.device(type = "Security", subType = "Security Panel")),
        )
        assertEquals(refused(RoutineConversion.Refusal.PROTECTED), convert(TriggerKind.NFC, draft(), device(protected = true)))
        for ((block, reason) in listOf(
            SceneBlock.GUARDED to RoutineConversion.Refusal.MEMBER_GUARDED,
            SceneBlock.UNREADABLE to RoutineConversion.Refusal.MEMBERS_UNREADABLE,
        )) {
            assertEquals(refused(reason), convert(TriggerKind.NFC, draft(scene = true), scene("Group"), block))
        }
        assertEquals(refused(RoutineConversion.Refusal.CHANGED), convert(TriggerKind.NFC, draft(scene = true), device()))
        assertEquals(refused(RoutineConversion.Refusal.CHANGED), convert(TriggerKind.NFC, draft(), scene("Scene")))
    }

    @Test fun precheck() {
        fun check(
            kind: TriggerKind = TriggerKind.NFC, row: TriggerRow = row(), same: Int = 1,
            claim: ClaimState = ClaimState.FREE, servers: Int = 1,
        ) = RoutineConversion.precheck(kind, row, same, claim, servers)
        assertNull(check())
        assertEquals(
            RoutineConversion.Refusal.LIST_UNREADABLE,
            RoutineConversion.precheck(TriggerKind.NFC, row(), 1, ClaimState.FREE, 1, listUnreadable = true),
        )
        assertNull(check(row = row(state = TriggerServerState.UnscopedFollowsActive)))
        assertEquals(RoutineConversion.Refusal.SPEECH, check(TriggerKind.SPEECH))
        assertEquals(RoutineConversion.Refusal.USED, check(claim = ClaimState.CLAIMED))
        assertEquals(RoutineConversion.Refusal.UNKNOWN_CLAIM, check(claim = ClaimState.UNKNOWN))
        assertEquals(RoutineConversion.Refusal.NO_ID, check(row = row(draft().copy(runId = null))))
        assertEquals(RoutineConversion.Refusal.NO_DEVICE, check(row = row(draft(idx = 0))))
        assertEquals(RoutineConversion.Refusal.PASSWORD, check(row = row(draft(password = "x"))))
        assertEquals(RoutineConversion.Refusal.SHARED, check(same = 2))
        assertEquals(RoutineConversion.Refusal.SERVER_MISSING, check(row = row(state = TriggerServerState.Missing)))
        assertEquals(
            RoutineConversion.Refusal.FOLLOWS_ACTIVE,
            check(row = row(state = TriggerServerState.UnscopedFollowsActive), servers = 2),
        )
    }
}
