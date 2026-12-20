package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.R
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechValueTextsTest {
    @Test fun aSetpointProblemWithoutARangeIsNotAllowedAndNotUnsettable() {
        assertEquals(R.string.speech_value_not_allowed, SpeechValueTexts.resOf(VoiceValueProblem.SETPOINT_RANGE, false))
        assertEquals(R.string.speech_value_not_allowed, SpeechValueTexts.resOf(VoiceValueProblem.SETPOINT_STEP, false))
    }

    @Test fun aSetpointProblemWithARangeNamesIt() {
        assertEquals(R.string.speech_value_setpoint_range, SpeechValueTexts.resOf(VoiceValueProblem.SETPOINT_RANGE, true))
        assertEquals(R.string.speech_value_setpoint_range, SpeechValueTexts.resOf(VoiceValueProblem.SETPOINT_STEP, true))
    }

    @Test fun otherProblemsKeepTheirText() {
        assertEquals(R.string.speech_value_not_settable, SpeechValueTexts.resOf(VoiceValueProblem.NOT_SETTABLE, false))
        assertEquals(R.string.speech_value_level_range, SpeechValueTexts.resOf(VoiceValueProblem.LEVEL_RANGE, false))
        assertEquals(R.string.speech_value_whole, SpeechValueTexts.resOf(VoiceValueProblem.LEVEL_WHOLE, false))
    }
}
