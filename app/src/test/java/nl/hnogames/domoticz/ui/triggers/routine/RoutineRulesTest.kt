package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.ClaimState
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineRefusal
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticz.ui.triggers.TriggerDraft
import nl.hnogames.domoticz.ui.triggers.TriggerKey
import nl.hnogames.domoticz.ui.triggers.routine.RoutineSourceRules.Refusal
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import nl.hnogames.domoticz.ui.device.color.ColorLightMode

class RoutineRulesTest {
    private val mapper = DeviceFixtures.mapper()
    private val trigger = TriggerDraft(TriggerKey("tag-a"))
    private val linked = trigger.copy(deviceIdx = 1)
    private val lamp = DeviceFixtures.device()
    private val lock = DeviceFixtures.device(switchTypeVal = 19)

    private fun source(
        d: TriggerDraft = trigger, kind: TriggerKind = TriggerKind.NFC, same: Int = 1, claim: ClaimState = ClaimState.FREE,
        owned: Boolean = false, device: DevicesInfo? = null, members: SceneBlock? = null,
    ) = RoutineSourceRules.refusal(kind, d, same, claim, owned, device, members)

    @Test
    fun sources() {
        val cases = listOf(
            source() to null,
            source(kind = TriggerKind.SPEECH) to Refusal.SPEECH,
            source(trigger.copy(runId = null)) to Refusal.NO_ID,
            source(trigger.copy(password = "x")) to Refusal.PASSWORD,
            source(same = 2) to Refusal.SHARED,
            source(claim = ClaimState.CLAIMED) to Refusal.USED,
            source(claim = ClaimState.UNKNOWN) to Refusal.CLAIMS_UNREADABLE,
            source(claim = ClaimState.CLAIMED, owned = true) to null,
            source(linked, device = lamp) to null,
            source(linked, device = lock) to Refusal.LOCK,
            source(linked) to Refusal.CANNOT_CHECK,
            source(linked, device = DeviceFixtures.device(idx = 2)) to Refusal.CANNOT_CHECK,
        )
        cases.forEachIndexed { i, (actual, expected) -> assertEquals("case $i", expected, actual) }
    }

    @Test
    fun anUnscopedTriggerWithSeveralServersIsRefusedOnlyWithALinkedDevice() {
        fun unscoped(d: TriggerDraft, device: DevicesInfo?) = RoutineSourceRules.refusal(
            TriggerKind.NFC, d, 1, ClaimState.FREE, false, device, null, followsActive = true,
        )
        assertEquals(null, unscoped(trigger, null))
        assertEquals(Refusal.FOLLOWS_ACTIVE, unscoped(linked, lamp))
    }

    @Test
    fun sourceTargetsConversionRefuses() {
        val guarded = DeviceFixtures.device { put("Protected", true) }
        val scene = DeviceFixtures.device(type = "Scene", subType = null, switchTypeVal = 0)
        val toScene = linked.copy(isSceneOrGroup = true)
        val cases = listOf(
            source(linked, device = guarded) to Refusal.PROTECTED,
            source(toScene, device = scene) to null,
            source(toScene, device = scene, members = SceneBlock.GUARDED) to Refusal.MEMBER_GUARDED,
            source(toScene, device = scene, members = SceneBlock.UNREADABLE) to Refusal.MEMBERS_UNREADABLE,
            // the link says scene and the idx is not one, or the other way round
            source(toScene, device = lamp) to Refusal.CANNOT_CHECK,
            source(linked, device = scene) to Refusal.CANNOT_CHECK,
            source(linked, device = guarded, owned = true) to null,
        )
        cases.forEachIndexed { i, (actual, expected) -> assertEquals("case $i", expected, actual) }
    }

    private fun offered(device: DevicesInfo?, members: SceneBlock? = null) =
        RoutineActionRules.commands(device, members, mapper)

    private fun commands(device: DevicesInfo, members: SceneBlock? = null) =
        (offered(device, members) as RoutineActionRules.Result.Offered).commands

    private fun refused(device: DevicesInfo?, members: SceneBlock? = null) =
        (offered(device, members) as RoutineActionRules.Result.Refused).reason

    @Test
    fun commandsPerTarget() {
        val on = RoutineCommand.ON
        val off = RoutineCommand.OFF
        val switch = listOf(on, off, RoutineCommand.TOGGLE)
        assertEquals(switch, commands(lamp))
        assertEquals(switch + RoutineCommand.LEVEL, commands(DeviceFixtures.device(switchTypeVal = 7)))
        val white = offered(DeviceFixtures.device(type = "Color Switch", subType = "WW", switchTypeVal = 7))
            as RoutineActionRules.Result.Offered
        assertEquals(switch + RoutineCommand.LEVEL + RoutineCommand.COLOR, white.commands)
        assertEquals(ColorLightMode.WW, white.colour)
        assertEquals(listOf(on), commands(DeviceFixtures.device(switchTypeVal = 9)))
        assertEquals(listOf(off), commands(DeviceFixtures.device(switchTypeVal = 10)))
        assertEquals(listOf(on), commands(DeviceFixtures.device(type = "Scene", subType = null, switchType = null)))
        assertEquals(listOf(on, off), commands(DeviceFixtures.device(type = "Group", subType = null, switchType = null)))
        val selector = offered(DeviceFixtures.device(switchTypeVal = 18) { put("LevelNames", "Off|Low|High") })
            as RoutineActionRules.Result.Offered
        assertEquals(listOf(RoutineCommand.SELECTOR_LEVEL), selector.commands)
        assertEquals(listOf("Off", "Low", "High"), selector.levels.map { it.label })
        val setpoint = DeviceFixtures.sensor(type = "Thermostat", subType = "SetPoint", data = "20") { put("SetPoint", "20") }
        assertEquals(listOf(RoutineCommand.SETPOINT), commands(setpoint))
    }

    @Test
    fun refusedTargets() {
        val scene = DeviceFixtures.device(type = "Scene", subType = null, switchType = null)
        assertEquals(RoutineRefusal.MISSING, refused(null))
        assertEquals(RoutineRefusal.LOCK, refused(lock))
        assertEquals(RoutineRefusal.PROTECTED, refused(DeviceFixtures.device { put("Protected", true) }))
        assertEquals(RoutineRefusal.MEMBER_GUARDED, refused(scene, SceneBlock.GUARDED))
        assertEquals(RoutineRefusal.MEMBERS_UNREADABLE, refused(scene, SceneBlock.UNREADABLE))
        assertEquals(RoutineRefusal.UNSUPPORTED, refused(DeviceFixtures.sensor()))
    }
}
