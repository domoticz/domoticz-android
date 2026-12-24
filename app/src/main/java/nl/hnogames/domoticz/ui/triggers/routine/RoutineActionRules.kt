package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.speech.VoiceRefusal
import nl.hnogames.domoticz.speech.VoiceSendGuard
import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineRefusal
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.color.ColorLightMode
import nl.hnogames.domoticz.ui.triggers.VoiceTargets
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues

/** Which commands the editor offers for a target. The send is judged again by RoutineActionPlanner. */
object RoutineActionRules {
    sealed class Result {
        /** [levels] belongs to SELECTOR_LEVEL, [setpoint] to SETPOINT, [colour] to COLOR. */
        data class Offered(
            val commands: List<RoutineCommand>,
            val levels: List<DeviceControl.Selector.Option> = emptyList(),
            val setpoint: DeviceControl.Setpoint? = null,
            val colour: ColorLightMode? = null,
        ) : Result()

        data class Refused(val reason: RoutineRefusal) : Result()
    }

    private val onOff = listOf(RoutineCommand.ON, RoutineCommand.OFF)
    private val switch = onOff + RoutineCommand.TOGGLE

    /**
     * @param device the device, scene or group as just read, null when it is gone
     * @param members what SceneMemberGuard said about a scene or group, null for a device
     * @param guarded also offer what a lock or protected device takes; the routine then has to be confirmed. A scene or
     * group with such a member stays refused.
     */
    fun commands(device: DevicesInfo?, members: SceneBlock?, mapper: DeviceUiMapper, guarded: Boolean = false): Result {
        if (device == null) return Result.Refused(RoutineRefusal.MISSING)
        val refusal = if (guarded) null else VoiceSendGuard.refusal(device)
        if (refusal == VoiceRefusal.LOCK ||
            !guarded && !VoiceTargets.allowed(device.switchTypeVal, device.switchType, device.type, device.subType)
        ) return Result.Refused(RoutineRefusal.LOCK)
        if (refusal != null) return Result.Refused(RoutineRefusal.PROTECTED)

        val group = device.type == DomoticzValues.Scene.Type.GROUP
        if (group || device.type == DomoticzValues.Scene.Type.SCENE) return when (members) {
            SceneBlock.GUARDED -> Result.Refused(RoutineRefusal.MEMBER_GUARDED)
            SceneBlock.UNREADABLE -> Result.Refused(RoutineRefusal.MEMBERS_UNREADABLE)
            null -> Result.Offered(if (group) onOff else listOf(RoutineCommand.ON))
        }

        val model = mapper.fromDevice(device)
        val unsupported = Result.Refused(RoutineRefusal.UNSUPPORTED)
        return when (model.family) {
            DeviceFamily.TOGGLE -> Result.Offered(switch)
            DeviceFamily.DIMMER -> Result.Offered(switch + RoutineCommand.LEVEL)
            DeviceFamily.COLOR_LIGHT -> Result.Offered(
                switch + RoutineCommand.LEVEL + RoutineCommand.COLOR, colour = ColorLightMode.of(device.subType),
            )
            DeviceFamily.PUSH -> model.controls.filterIsInstance<DeviceControl.Push>().firstOrNull()
                ?.let { Result.Offered(listOf(if (it.on) RoutineCommand.ON else RoutineCommand.OFF)) } ?: unsupported
            DeviceFamily.SELECTOR -> model.controls.filterIsInstance<DeviceControl.Selector>().firstOrNull()
                ?.options?.filter { it.label.isNotBlank() }?.takeIf { it.isNotEmpty() }
                ?.let { Result.Offered(listOf(RoutineCommand.SELECTOR_LEVEL), levels = it) } ?: unsupported
            // an evohome zone has its own dialog, the planner refuses it
            DeviceFamily.THERMOSTAT -> model.controls.filterIsInstance<DeviceControl.Setpoint>().firstOrNull()
                ?.takeIf { !model.isEvohomeZone && !device.setPoint.isNaN() }
                ?.let { Result.Offered(listOf(RoutineCommand.SETPOINT), setpoint = it) } ?: unsupported
            else -> unsupported
        }
    }
}
