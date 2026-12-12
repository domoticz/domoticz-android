package nl.hnogames.domoticz.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechLevelTest {
    @Test fun lowEndIsZero() = assertEquals(0f, SpeechLevel.normalize(-2f), 0.0001f)
    @Test fun highEndIsOne() = assertEquals(1f, SpeechLevel.normalize(10f), 0.0001f)
    @Test fun middleIsHalf() = assertEquals(0.5f, SpeechLevel.normalize(4f), 0.0001f)
    @Test fun belowTheRangeClampsToZero() = assertEquals(0f, SpeechLevel.normalize(-40f), 0f)
    @Test fun aboveTheRangeClampsToOne() = assertEquals(1f, SpeechLevel.normalize(35f), 0f)
    @Test fun notANumberIsZero() = assertEquals(0f, SpeechLevel.normalize(Float.NaN), 0f)
}
