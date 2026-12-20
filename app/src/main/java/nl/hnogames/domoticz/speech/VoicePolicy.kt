package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.triggers.VoiceTargets
import nl.hnogames.domoticzapi.DomoticzValues

/** Why voice never operates a device. */
enum class VoiceRefusal { LOCK, PROTECTED }

/** Pure rules of what voice may operate. */
object VoicePolicy {
    /** A lock or security panel is [VoiceRefusal.LOCK] (see [VoiceTargets.allowed]); a protected device is refused by default. */
    @JvmStatic
    fun refusal(switchTypeVal: Int, switchType: String?, type: String?, subType: String?, isProtected: Boolean): VoiceRefusal? = when {
        !VoiceTargets.allowed(switchTypeVal, switchType, type, subType) -> VoiceRefusal.LOCK
        isProtected -> VoiceRefusal.PROTECTED
        else -> null
    }

    /**
     * Whether a thing of [family] can be switched [intent]; a scene can only be switched on. A [VoiceIntent.LEVEL] is for a
     * dimmer, a light and a percent blind, a [VoiceIntent.SETPOINT] for a thermostat, a [VoiceIntent.SET] for either.
     */
    @JvmStatic
    fun controllable(intent: VoiceIntent, family: DeviceFamily): Boolean = when (intent) {
        VoiceIntent.ON, VoiceIntent.OFF -> when (family) {
            DeviceFamily.TOGGLE, DeviceFamily.DIMMER, DeviceFamily.COLOR_LIGHT, DeviceFamily.SELECTOR,
            DeviceFamily.BLINDS, DeviceFamily.BLINDS_PERCENT, DeviceFamily.PUSH, DeviceFamily.GROUP -> true
            DeviceFamily.SCENE -> intent == VoiceIntent.ON
            else -> false
        }
        VoiceIntent.LEVEL -> family == DeviceFamily.DIMMER || family == DeviceFamily.COLOR_LIGHT || family == DeviceFamily.BLINDS_PERCENT
        VoiceIntent.SETPOINT -> family == DeviceFamily.THERMOSTAT
        VoiceIntent.SET -> controllable(VoiceIntent.LEVEL, family) || controllable(VoiceIntent.SETPOINT, family)
    }

    /** Whether [intent] is a command with a value that a thing of [family] takes. */
    @JvmStatic
    fun takesValue(intent: VoiceIntent, family: DeviceFamily): Boolean =
        intent != VoiceIntent.ON && intent != VoiceIntent.OFF && controllable(intent, family)

    /** The intent of a value command once the family is known: [VoiceIntent.SET] becomes LEVEL or SETPOINT; null when [family] takes none. */
    @JvmStatic
    fun valueIntent(intent: VoiceIntent, family: DeviceFamily): VoiceIntent? = when {
        !takesValue(intent, family) -> null
        intent != VoiceIntent.SET -> intent
        controllable(VoiceIntent.LEVEL, family) -> VoiceIntent.LEVEL
        else -> VoiceIntent.SETPOINT
    }

    /** An evohome zone is a thermostat that is not set like the others (see DeviceUiMapper.heating); voice leaves it alone. */
    @JvmStatic
    fun evohomeZone(type: String?, hardwareName: String?): Boolean =
        type == DomoticzValues.Device.Utility.Type.HEATING && hardwareName == "evohome"
}
