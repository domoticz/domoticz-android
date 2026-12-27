package nl.hnogames.domoticz.ui.servers

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerDraftTest {
    private val gson = GsonBuilder().excludeFieldsWithoutExposeAnnotation().create()

    private fun json(server: ServerInfo): JsonElement = gson.toJsonTree(server)

    /** Every field differs from the default, with spaces and local fields that differ while unused. */
    private fun stored() = ServerInfo().apply {
        serverUniqueId = "id-1"
        serverName = " Home "
        remoteServerUsername = "me "
        remoteServerPassword = " secret "
        remoteServerUrl = "remote.example.org"
        remoteServerPort = "8443"
        remoteServerDirectory = "dz"
        remoteServerSecure = false
        setRemoteServerAuthentication(true)
        setIsLocalServerAddressDifferent(false)
        useOnlyLocal = true
        localServerUsername = "other"
        localServerPassword = "local-secret"
        localServerUrl = "10.0.0.2"
        localServerPort = "8080"
        localServerDirectory = "x"
        localServerSecure = true
        setLocalServerAuthentication(true)
        setLocalServerSsid(linkedSetOf("Attic", "Barn"))
        isEnabled = false
    }

    private fun apply(original: ServerInfo, edit: (ServerDraft) -> ServerDraft) =
        edit(ServerDraft.from(original)).applyTo(ServerUtil.copyOf(original))

    @Test fun noEditsGiveAnEqualServer() {
        for (different in listOf(false, true)) {
            val original = stored().apply { setIsLocalServerAddressDifferent(different) }
            assertEquals(json(original), json(apply(original) { it }))
        }
        val plain = ServerInfo()
        assertEquals(json(plain), json(apply(plain) { it }))
        assertNull(apply(plain) { it }.localServerSsid)
    }

    @Test fun aNewNameChangesNothingElse() {
        val original = stored()
        val expected = ServerUtil.copyOf(original).apply { serverName = "Cabin" }
        assertEquals(json(expected), json(apply(original) { it.copy(name = " Cabin ") }))
    }

    @Test fun aChangedAddressIsUsedAtHomeToo() {
        val saved = apply(stored()) { it.copy(remote = it.remote.copy(url = "new.example.org")) }
        assertEquals("new.example.org", saved.localServerUrl)
        assertEquals(" secret ", saved.localServerPassword)
        assertEquals("id-1", saved.serverUniqueId)
        assertFalse(saved.isEnabled)
    }

    @Test fun aChangedPasswordAloneIsUsedAtHomeToo() {
        val saved = apply(stored()) { it.copy(remote = it.remote.copy(password = Password.Set(" new "))) }
        assertEquals(" new ", saved.remoteServerPassword)
        assertEquals(" new ", saved.localServerPassword)
    }

    @Test fun clearRemovesOnlyThatPassword() {
        val original = stored().apply { setIsLocalServerAddressDifferent(true) }
        val saved = apply(original) { it.copy(local = it.local.copy(password = Password.Clear)) }
        assertEquals("", saved.localServerPassword)
        assertEquals(" secret ", saved.remoteServerPassword)
    }

    @Test fun turningTheHomeAddressOffTakesTheRemoteOne() {
        val original = stored().apply { setIsLocalServerAddressDifferent(true) }
        val saved = apply(original) { it.copy(localDiffers = false) }
        assertEquals("remote.example.org", saved.localServerUrl)
    }

    @Test fun networksCanBeRemoved() {
        assertEquals(emptySet<String>(), apply(stored()) { it.copy(ssids = emptyList()) }.localServerSsid)
    }

    @Test fun passwordsDoNotShowInText() {
        val draft = ServerDraft.from(stored()).let {
            it.copy(remote = it.remote.copy(password = Password.Set("hunter2")))
        }
        assertFalse(draft.toString().contains("hunter2"))
        assertFalse(draft.toString().contains("secret"))
    }

    @Test fun thePortFollowsHttpsOnlyFromADefault() {
        assertEquals("443", Endpoint(port = "8080").withSecure(true).port)
        assertEquals("8080", Endpoint(port = "443", secure = true).withSecure(false).port)
        assertEquals("9000", Endpoint(port = "9000").withSecure(true).port)
    }

    @Test fun aPastedUrlFillsTheFields() {
        val endpoint = Endpoint(port = "8080", directory = "old").withAddress(
            ServerAddress("host", secure = true, directory = "", username = "u", password = "p"),
        )
        assertEquals(Endpoint("host", "443", true, "", "u", Password.Set("p")), endpoint)
        val bare = Endpoint(port = "9000", directory = "old", username = "u").withAddress(ServerAddress("other"))
        assertEquals(Endpoint("other", "9000", false, "old", "u"), bare)
        assertEquals("80", Endpoint(port = "8080").withAddress(ServerAddress("h", secure = false, directory = "")).port)
    }

    @Test fun homeNetworksAreOfferedForASingleAddressOverHttp() {
        val single = ServerDraft(remote = Endpoint(url = "192.168.1.25", port = "8080", secure = false))
        assertTrue(single.needsHomeWifi())
        assertTrue(single.needsHomeWifi("nas.local"))
        // a name can lead to a local address, such as one of the router
        assertTrue(single.needsHomeWifi("nas.fritz.box"))
        assertFalse(single.needsHomeWifi(""))
        // a public address in numbers never gets a value over http
        assertFalse(single.needsHomeWifi("8.8.8.8"))
        assertFalse(single.needsHomeWifi("[2001:4860:4860::8888]"))
        assertTrue(single.needsHomeWifi("[fd00::2]"))
        assertFalse(single.copy(remote = single.remote.copy(secure = true)).needsHomeWifi())
        assertFalse(single.copy(localDiffers = true).needsHomeWifi())
    }

    @Test fun withAlwaysTheLocalAddressThatOneIsJudged() {
        val stored = ServerDraft(
            remote = Endpoint(url = "home.example", port = "443", secure = true),
            local = Endpoint(url = "192.168.1.25", port = "8080", secure = false),
            useOnlyLocal = true,
        )
        assertTrue(stored.needsHomeWifi(stored = stored))
        // the hint names the local address only while that is the one used
        assertTrue(stored.keepsStoredLocal(stored))
        assertFalse(stored.copy(remote = stored.remote.copy(port = "8443")).keepsStoredLocal(stored))
        assertFalse(stored.copy(useOnlyLocal = false).keepsStoredLocal(stored))
        assertFalse(stored.copy(useOnlyLocal = false).needsHomeWifi(stored = stored))
        val secureLocal = stored.copy(
            remote = stored.remote.copy(secure = false),
            local = stored.local.copy(secure = true),
        )
        assertFalse(secureLocal.needsHomeWifi(stored = secureLocal))
        // saving an edited address puts it in the place of the local one
        assertFalse(stored.copy(remote = stored.remote.copy(port = "8443")).needsHomeWifi(stored = stored))
    }

    @Test fun aHomeNetworkIsSavedWithoutAnAddressAtHome() {
        val original = ServerInfo().apply {
            serverName = "Home"
            remoteServerUrl = "192.168.1.25"
            remoteServerPort = "8080"
            setLocalSameAddressAsRemote()
        }
        val saved = apply(original) { it.copy(ssids = listOf("Attic")) }
        assertEquals(setOf("Attic"), saved.localServerSsid)
        assertFalse(saved.getIsLocalServerAddressDifferent())
        saved.setLocalServerSsid(original.localServerSsid)
        assertEquals(json(original), json(saved))
    }
}
