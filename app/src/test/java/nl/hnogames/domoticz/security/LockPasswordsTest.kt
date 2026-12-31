package nl.hnogames.domoticz.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockPasswordsTest {

    private fun of(local: String?, remote: String?, onlyLocal: Boolean = false, different: Boolean = false) =
        LockPasswords.of(local, remote, onlyLocal, different)

    @Test
    fun aLocalAddressWithoutPasswordStillAsksForTheRemoteOne() {
        val passwords = of("", "remote", different = true)
        assertTrue(passwords.isSet)
        assertTrue(passwords.accepts("remote"))
    }

    @Test
    fun eitherOfTwoPasswordsIsAccepted() {
        val passwords = of("local", "remote", different = true)
        assertTrue(passwords.accepts("local"))
        assertTrue(passwords.accepts("remote"))
        assertFalse(passwords.accepts("other"))
        assertFalse(passwords.accepts("Remote"))
    }

    @Test
    fun aLocalPasswordWhichIsNotInUseDoesNotCount() {
        assertFalse(of("local", "").isSet)
        assertFalse(of("local", "remote").accepts("local"))
    }

    @Test
    fun theRemotePasswordDoesNotCountWithOnlyLocal() {
        val passwords = of("local", "remote", onlyLocal = true)
        assertTrue(passwords.accepts("local"))
        assertFalse(passwords.accepts("remote"))
        assertFalse(of("", "remote", onlyLocal = true).isSet)
    }

    @Test
    fun anEmptyPasswordNeverMatches() {
        listOf(of("", "", different = true), of(null, null, different = true), LockPasswords.none(false)).forEach {
            assertFalse(it.isSet)
            assertFalse(it.accepts(""))
            assertFalse(it.accepts(null))
        }
        assertFalse(of("", "remote", different = true).accepts(""))
    }

    @Test
    fun unreadableIsKept() {
        assertTrue(LockPasswords.none(true).unreadable)
        assertEquals(false, of("a", "b").unreadable)
    }
}
