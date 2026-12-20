package nl.hnogames.domoticz.speech

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.detail.SetpointSpec

/** The texts that say why a value heard cannot be set. [spec] (the setpoint range) fills in the range text; without it the generic one is used. */
object SpeechValueTexts {
    /** The string of a setpoint problem without a range to name is the generic "not allowed", not "can't be set by voice". */
    @JvmStatic
    fun resOf(problem: VoiceValueProblem, hasSpec: Boolean): Int = when (problem) {
        VoiceValueProblem.LEVEL_RANGE -> R.string.speech_value_level_range
        VoiceValueProblem.LEVEL_WHOLE -> R.string.speech_value_whole
        VoiceValueProblem.SETPOINT_RANGE, VoiceValueProblem.SETPOINT_STEP ->
            if (hasSpec) R.string.speech_value_setpoint_range else R.string.speech_value_not_allowed
        VoiceValueProblem.NOT_SETTABLE -> R.string.speech_value_not_settable
    }

    @JvmStatic
    fun of(ctx: Context, problem: VoiceValueProblem, spec: SetpointSpec? = null): String {
        val res = resOf(problem, spec != null)
        return if (res == R.string.speech_value_setpoint_range && spec != null)
            ctx.getString(res, spec.format(spec.min), spec.format(spec.maxValue), spec.format(spec.step))
        else ctx.getString(res)
    }
}
