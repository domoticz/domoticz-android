package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.triggers.VoiceTargets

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

    /** Whether a thing of [family] can be switched [intent]; a scene can only be switched on. */
    @JvmStatic
    fun controllable(intent: VoiceIntent, family: DeviceFamily): Boolean = when (family) {
        DeviceFamily.TOGGLE, DeviceFamily.DIMMER, DeviceFamily.COLOR_LIGHT, DeviceFamily.SELECTOR,
        DeviceFamily.BLINDS, DeviceFamily.BLINDS_PERCENT, DeviceFamily.PUSH, DeviceFamily.GROUP -> true
        DeviceFamily.SCENE -> intent == VoiceIntent.ON
        else -> false
    }
}
