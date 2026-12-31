package nl.hnogames.domoticz.security

import nl.hnogames.domoticz.security.RecentsPrivacy.Step
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentsPrivacyTest {
    @Test
    fun fromAndroid13OnlyThePictureInRecentsIsLeftOut() {
        for (sdk in listOf(33, 37)) {
            assertEquals(Step.HIDE_PICTURE, RecentsPrivacy.step(sdk, lockOn = true, secure = false, ours = false))
            // also on a screen made again, which Android may still remember as hidden
            assertEquals(Step.SHOW_PICTURE, RecentsPrivacy.step(sdk, lockOn = false, secure = false, ours = false))
        }
    }

    @Test
    fun beforeAndroid13TheWindowIsMadeSecure() {
        for (sdk in listOf(26, 32)) {
            assertEquals(Step.ADD_SECURE, RecentsPrivacy.step(sdk, lockOn = true, secure = false, ours = false))
            assertEquals(Step.NONE, RecentsPrivacy.step(sdk, lockOn = true, secure = true, ours = true))
            assertEquals(Step.CLEAR_SECURE, RecentsPrivacy.step(sdk, lockOn = false, secure = true, ours = true))
            assertEquals(Step.NONE, RecentsPrivacy.step(sdk, lockOn = false, secure = false, ours = false))
        }
    }

    @Test
    fun aWindowSecureForItsOwnReasonStaysSo() {
        assertEquals(Step.NONE, RecentsPrivacy.step(32, lockOn = true, secure = true, ours = false))
        assertEquals(Step.NONE, RecentsPrivacy.step(32, lockOn = false, secure = true, ours = false))
    }
}
