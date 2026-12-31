package nl.hnogames.domoticz.security

import androidx.biometric.BiometricPrompt
import nl.hnogames.domoticz.security.LockRules.OnReturn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockRulesTest {

    private val nothing = UnlockWay.of(biometrics = false, password = false, screenLock = false)
    private val password = UnlockWay.of(biometrics = false, password = true, screenLock = false)
    private val screenLock = UnlockWay.of(biometrics = false, password = false, screenLock = true)

    private fun onReturn(way: UnlockWay, unreadable: Boolean = false, asking: Boolean = false, prompted: Boolean = false) =
        LockRules.onReturn(true, way, unreadable, asking, prompted)

    @Test
    fun letInOnlyWhenTheServersCouldBeRead() {
        assertEquals(OnReturn.LET_IN, onReturn(nothing))
        assertEquals(OnReturn.TELL, onReturn(nothing, unreadable = true))
        assertEquals(OnReturn.PROMPT, onReturn(screenLock, unreadable = true))
    }

    @Test
    fun whatAReturnDoes() {
        assertEquals(OnReturn.CLOSE, LockRules.onReturn(false, nothing, false, false, false))
        assertEquals(OnReturn.PROMPT, onReturn(screenLock))
        assertEquals(OnReturn.WAIT, onReturn(screenLock, prompted = true))
        assertEquals(OnReturn.WAIT, onReturn(password))
        assertEquals(OnReturn.ASK_PASSWORD, onReturn(password, asking = true))
    }

    @Test
    fun persistentErrorsGiveUpTheBiometrics() {
        listOf(
            BiometricPrompt.ERROR_LOCKOUT,
            BiometricPrompt.ERROR_HW_NOT_PRESENT,
            BiometricPrompt.ERROR_VENDOR,
            BiometricPrompt.ERROR_UNABLE_TO_PROCESS,
            BiometricPrompt.ERROR_NO_SPACE,
        ).forEach { assertTrue("$it", LockRules.biometricsFailed(it, 0)) }
        assertFalse(LockRules.biometricsFailed(BiometricPrompt.ERROR_TIMEOUT, 1))
        assertTrue(LockRules.biometricsFailed(BiometricPrompt.ERROR_TIMEOUT, 2))
        assertFalse(LockRules.biometricsFailed(BiometricPrompt.ERROR_USER_CANCELED, 0))
        assertFalse(LockRules.biometricsFailed(BiometricPrompt.ERROR_CANCELED, 0))
    }

    @Test
    fun backGoesHomeOnlyWhenTheTaskDoesNotMove() {
        var home = 0
        LockRules.back({ true }) { home++ }
        assertEquals(0, home)
        LockRules.back({ false }) { home++ }
        assertEquals(1, home)
    }
}
