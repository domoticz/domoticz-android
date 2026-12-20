package nl.hnogames.domoticz.speech

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.detail.SetpointSpec

/** The texts that say why a value heard cannot be set. [spec] (the setpoint range) fills in the range text; without it the generic one is used. */
object SpeechValueTexts {
    @JvmStatic
    fun of(ctx: Context, problem: VoiceValueProblem, spec: SetpointSpec? = null): String = when (problem) {
        VoiceValueProblem.LEVEL_RANGE -> ctx.getString(R.string.speech_value_level_range)
        VoiceValueProblem.LEVEL_WHOLE -> ctx.getString(R.string.speech_value_whole)
        VoiceValueProblem.SETPOINT_RANGE, VoiceValueProblem.SETPOINT_STEP ->
            if (spec == null) ctx.getString(R.string.speech_value_not_settable)
            else ctx.getString(R.string.speech_value_setpoint_range, spec.format(spec.min), spec.format(spec.maxValue), spec.format(spec.step))
        VoiceValueProblem.NOT_SETTABLE -> ctx.getString(R.string.speech_value_not_settable)
    }
}
