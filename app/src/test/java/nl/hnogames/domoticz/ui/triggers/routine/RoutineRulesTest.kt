package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineRefusal
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import nl.hnogames.domoticz.ui.device.color.ColorLightMode

class RoutineRulesTest {
    private val mapper = DeviceFixtures.mapper()
    private val lamp = DeviceFixtures.device()
    private val lock = DeviceFixtures.device(switchTypeVal = 19)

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
