package nl.hnogames.domoticz.security

import nl.hnogames.domoticzapi.Containers.ServerInfo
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

    @Test
    fun thePasswordsOfTheSavedServerAreTheOnesWhichItUses() {
        val server = ServerInfo()
        server.setRemoteServerPassword("away")
        server.setLocalServerPassword("home")
        assertTrue(LockPasswords.of(server, false).accepts("away"))
        assertFalse(LockPasswords.of(server, false).accepts("home"))
        server.setIsLocalServerAddressDifferent(true)
        assertTrue(LockPasswords.of(server, false).accepts("home"))
        assertTrue(LockPasswords.of(server, false).accepts("away"))
        server.setIsLocalServerAddressDifferent(false)
        server.setUseOnlyLocal(true)
        assertTrue(LockPasswords.of(server, false).accepts("home"))
        assertFalse(LockPasswords.of(server, false).accepts("away"))
        assertTrue(LockPasswords.of(server, true).unreadable)
        assertFalse(LockPasswords.of(null as ServerInfo?, false).isSet)
    }

    @Test
    fun anUnreadableLoginIsToldAndNeverOpensTheLockByItself() {
        val server = ServerInfo()
        server.setSealedLogin("v1:1:00:00")
        val passwords = LockPasswords.read({ false }, { false }, { server })
        assertTrue(passwords.unreadable)
        assertFalse(passwords.isSet)
        assertFalse(UnlockWay.of(biometrics = false, password = passwords.isSet, screenLock = true).letIn)
        assertTrue(UnlockWay.of(biometrics = false, password = passwords.isSet, screenLock = false).letIn)
    }

    @Test
    fun whatCannotBeReadIsToldAndTheRestStillCounts() {
        val server = ServerInfo()
        server.setRemoteServerPassword("away")
        fun read(damaged: Boolean, hasUnreadable: Boolean) = LockPasswords.read({ damaged }, { hasUnreadable }, { server })
        assertFalse(read(false, false).unreadable)
        listOf(read(true, false), read(false, true)).forEach {
            assertTrue(it.unreadable)
            assertTrue(it.accepts("away"))
        }
        val failed = LockPasswords.read({ false }, { false }, { throw IllegalStateException() })
        assertTrue(failed.unreadable)
        assertFalse(failed.isSet)
    }
}
