package nl.hnogames.domoticz.security

import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlockWayTest {

    @Test
    fun everyCombination() {
        val none = false
        val all = true
        // biometrics, password, screen lock -> offered biometrics, password, screen lock, let in
        listOf(
            listOf(all, all, all) to listOf(all, all, none, none),
            listOf(all, all, none) to listOf(all, all, none, none),
            listOf(all, none, all) to listOf(all, none, none, none),
            listOf(all, none, none) to listOf(all, none, none, none),
            listOf(none, all, all) to listOf(none, all, none, none),
            listOf(none, all, none) to listOf(none, all, none, none),
            listOf(none, none, all) to listOf(none, none, all, none),
            listOf(none, none, none) to listOf(none, none, none, all),
        ).forEach { (has, offered) ->
            val way = UnlockWay.of(has[0], has[1], has[2])
            assertEquals(has.toString(), offered, listOf(way.biometrics, way.password, way.screenLock, way.letIn))
        }
    }

    @Test
    fun theScreenLockIsAskedOnlyWhenOffered() {
        assertEquals(BIOMETRIC_WEAK or DEVICE_CREDENTIAL, UnlockWay.of(false, false, true).authenticators)
        assertEquals(BIOMETRIC_WEAK, UnlockWay.of(true, false, true).authenticators)
    }

    @Test
    fun letInOnlyWithNothingAtAll() {
        assertTrue(UnlockWay.of(false, false, false).letIn)
        assertFalse(UnlockWay.of(false, false, true).letIn)
    }
}
