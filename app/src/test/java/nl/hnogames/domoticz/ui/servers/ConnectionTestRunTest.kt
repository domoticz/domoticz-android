package nl.hnogames.domoticz.ui.servers

import com.android.volley.TimeoutError
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.SignInNeededException
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ConnectionTestRunTest {
    private class Client : ConnectionTestClient {
        val calls = mutableListOf<String>()
        var throwOn: String? = null
        lateinit var blocked: (Boolean) -> Unit
        lateinit var login: (TestLogin) -> Unit
        lateinit var version: (String?, Exception?) -> Unit
        lateinit var devices: (Int, Exception?) -> Unit

        private fun called(name: String) {
            calls += name
            if (throwOn == name) throw IllegalStateException()
        }

        override fun blocked(done: (Boolean) -> Unit) { blocked = done; called("blocked") }
        override fun login(done: (TestLogin) -> Unit) { login = done; called("login") }
        override fun version(done: (String?, Exception?) -> Unit) { version = done; called("version") }
        override fun devices(done: (Int, Exception?) -> Unit) { devices = done; called("devices") }
    }

    private val client = Client()
    private var cleanups = 0
    private val results = mutableListOf<ConnectionTestResult>()
    private val run = ConnectionTestRun(client, { cleanups++ }) { results += it }

    private fun toDevices(version: String? = "2025.1") {
        run.start()
        client.blocked(false)
        client.login(TestLogin.DONE)
        client.version(version, null)
    }

    @Test fun aWrongCodeEndsTheTestBeforeAnyRead() {
        run.start()
        client.blocked(false)
        client.login(TestLogin.CODE_WRONG)
        assertEquals(listOf("blocked", "login"), client.calls)
        assertEquals(listOf<ConnectionTestResult>(ConnectionTestResult.CodeNeeded(true)), results)
    }

    @Test fun aServerWhichAlsoTakesACodeOffersItAfterASuccess() {
        run.start()
        client.blocked(false)
        client.login(TestLogin.CODE_OFFERED)
        client.version("2025.1", null)
        client.devices(3, null)
        assertEquals(listOf<ConnectionTestResult>(ConnectionTestResult.Ok("2025.1", 3, codeOffered = true)), results)
    }

    @Test fun aReadRefusedForWantOfACodeAsksForIt() {
        toDevices()
        client.devices(0, SignInNeededException())
        assertEquals(listOf<ConnectionTestResult>(ConnectionTestResult.CodeNeeded(false)), results)
        assertEquals(1, cleanups)
    }

    @Test fun aCodeSessionIsOnlyForTheSameAddressAndLogin() {
        fun server(change: ServerInfo.() -> Unit = {}) = ServerInfo().apply {
            remoteServerUrl = "host"
            remoteServerUsername = "me"
            remoteServerPassword = "pw"
            setLocalSameAddressAsRemote()
            change()
        }
        assertTrue(sameSignIn(server(), server()))
        assertFalse(sameSignIn(server(), server { remoteServerUrl = "other" }))
        assertFalse(sameSignIn(server(), server { remoteServerPassword = "new" }))
        val home = server { remoteServerUrl = "192.168.0.2" }
        assertFalse(sameSignIn(home, server { localServerUrl = "192.168.0.2" }))
        assertTrue(sameSignIn(home, server {
            localServerUrl = "192.168.0.2"
            setIsLocalServerAddressDifferent(true)
        }))
    }

    private fun missingResult() = JSONException("No value for result")

    @Test fun readsInOrderAndCleansUpOnce() {
        toDevices()
        assertEquals(0, cleanups)
        client.devices(3, null)
        client.devices(3, null)
        assertEquals(listOf("blocked", "login", "version", "devices"), client.calls)
        assertEquals(listOf<ConnectionTestResult>(ConnectionTestResult.Ok("2025.1", 3)), results)
        assertEquals(1, cleanups)
    }

    @Test fun noDevicesIsFineOnlyForDomoticz() {
        toDevices()
        client.devices(0, missingResult())
        assertEquals(ConnectionTestResult.Ok("2025.1", 0), results.single())
    }

    @Test fun aPageWithoutVersionAndResultIsNotDomoticz() {
        toDevices(version = null)
        client.devices(0, missingResult())
        assertEquals(ConnectionTestResult.NotDomoticz, results.single())
    }

    @Test fun failedDevicesAreNoSuccess() {
        toDevices()
        client.devices(0, TimeoutError())
        assertEquals(ConnectionTestResult.CannotReach, results.single())
        assertEquals(1, cleanups)
    }

    @Test fun aFailedVersionStops() {
        run.start()
        client.blocked(false)
        client.login(TestLogin.DONE)
        client.version(null, TimeoutError())
        assertEquals(listOf("blocked", "login", "version"), client.calls)
        assertEquals(ConnectionTestResult.CannotReach, results.single())
        assertEquals(1, cleanups)
    }

    @Test fun aMissingPermissionSendsNothing() {
        run.start()
        client.blocked(true)
        assertEquals(listOf("blocked"), client.calls)
        assertEquals(ConnectionTestResult.LocalNetworkPermission, results.single())
    }

    @Test fun lateAnswersAfterCancelOnlyCleanUp() {
        run.start()
        client.blocked(false)
        run.cancel()
        assertEquals(1, cleanups)
        client.login(TestLogin.DONE)
        assertEquals(2, cleanups)
        assertEquals(listOf("blocked", "login"), client.calls)
        assertEquals(emptyList<ConnectionTestResult>(), results)
    }

    @Test fun anExceptionEndsTheTest() {
        client.throwOn = "version"
        run.start()
        client.blocked(false)
        client.login(TestLogin.DONE)
        assertEquals(ConnectionTestResult.Failed, results.single())
        assertEquals(1, cleanups)
    }

    private fun stored() = ServerInfo().apply {
        serverUniqueId = "real"
        serverName = "Home"
        remoteServerUrl = "away.example.org"
        remoteServerPort = "443"
        remoteServerUsername = "away"
        remoteServerPassword = "away-pw"
        setIsLocalServerAddressDifferent(true)
        localServerUrl = "10.0.0.2"
        localServerPort = "8080"
        localServerUsername = "home"
        localServerPassword = "home-pw"
        useOnlyLocal = true
    }

    @Test fun eachAddressIsTestedWithItsOwnLoginOnly() {
        val original = stored()
        val draft = ServerDraft.from(original)
        for ((tested, url, user) in listOf(
            Triple(TestedAddress.REMOTE, "away.example.org", "away"), Triple(TestedAddress.LOCAL, "10.0.0.2", "home"),
        )) {
            val server = testServer(draft, original, tested, "test")
            for (value in listOf(server.remoteServerUrl, server.localServerUrl)) assertEquals(url, value)
            for (value in listOf(server.remoteServerUsername, server.localServerUsername)) assertEquals(user, value)
            for (value in listOf(server.remoteServerPassword, server.localServerPassword)) assertEquals("$user-pw", value)
            assertEquals(false, server.useOnlyLocal)
            assertEquals(false, server.getIsLocalServerAddressDifferent())
            assertNotEquals(original.serverUniqueId, server.serverUniqueId)
            assertNotEquals(original.serverName, server.serverName)
        }
        assertEquals("real", original.serverUniqueId)
        assertEquals("away-pw", original.remoteServerPassword)
    }

    // so a refused test never counts as a login which cannot be read, and no code is asked for by that rule
    @Test fun aTestOfAnUnreadableLoginTakesNoKeptTextAlong() {
        val original = ServerInfo().apply {
            serverName = "Home"
            remoteServerUrl = "away.example.org"
            remoteServerUsername = "away"
            setSealedLogin("v1:1:00:00")
        }
        val server = testServer(ServerDraft.from(original), original, TestedAddress.REMOTE, "test")
        assertFalse(server.hasUnreadableLogin())
        assertTrue(original.hasUnreadableLogin())
    }
}
