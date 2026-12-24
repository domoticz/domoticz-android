package nl.hnogames.domoticz.ui.servers

import com.android.volley.TimeoutError
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ConnectionTestRunTest {
    private class Client : ConnectionTestClient {
        val calls = mutableListOf<String>()
        var throwOn: String? = null
        lateinit var blocked: (Boolean) -> Unit
        lateinit var login: () -> Unit
        lateinit var version: (String?, Exception?) -> Unit
        lateinit var devices: (Int, Exception?) -> Unit

        private fun called(name: String) {
            calls += name
            if (throwOn == name) throw IllegalStateException()
        }

        override fun blocked(done: (Boolean) -> Unit) { blocked = done; called("blocked") }
        override fun login(done: () -> Unit) { login = done; called("login") }
        override fun version(done: (String?, Exception?) -> Unit) { version = done; called("version") }
        override fun devices(done: (Int, Exception?) -> Unit) { devices = done; called("devices") }
    }

    private val client = Client()
    private var cleanups = 0
    private val results = mutableListOf<ConnectionTestResult>()
    private var restores = 0
    private val run = ConnectionTestRun(client, { cleanups++ }, { restores++ }) { results += it }

    private fun toDevices(version: String? = "2025.1") {
        run.start()
        client.blocked(false)
        client.login()
        client.version(version, null)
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
        client.login()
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
        assertEquals(1, restores)
        client.login()
        assertEquals(2, cleanups)
        // shared state may belong to a newer test by now
        assertEquals(1, restores)
        assertEquals(listOf("blocked", "login"), client.calls)
        assertEquals(emptyList<ConnectionTestResult>(), results)
    }

    @Test fun anExceptionEndsTheTest() {
        client.throwOn = "version"
        run.start()
        client.blocked(false)
        client.login()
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
}
