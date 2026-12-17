package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetServersTest {
    private fun server(name: String, id: String? = null, url: String = "host"): ServerInfo {
        val s = ServerInfo()
        s.serverName = name
        id?.let { s.serverUniqueId = it }
        s.remoteServerUrl = url
        s.remoteServerPort = "8080"
        s.localServerUrl = ""
        s.localServerPort = ""
        return s
    }

    private val home = server("Home", "id-home")
    private val office = server("Office", "id-office")
    private val list = listOf(home, office)

    @Test
    fun pinnedRowResolvesByIdThenName() {
        val byId = WidgetServers.resolve(list, "id-office", "Renamed", home)
        assertSame(office, byId.server)
        assertFalse(byId.legacy)

        val byName = WidgetServers.resolve(list, "gone-id", "Office", home)
        assertSame(office, byName.server)
        assertFalse(byName.legacy)
    }

    @Test
    fun pinnedRowIgnoresTheActiveServer() {
        assertSame(office, WidgetServers.resolve(list, "id-office", "Office", home).server)
    }

    @Test
    fun pinnedRowWhoseServerIsGoneHasNoServer() {
        val r = WidgetServers.resolve(list, "id-x", "Nowhere", home)
        assertNull(r.server)
        assertFalse(r.legacy)
    }

    @Test
    fun legacyRowUsesTheActiveServerAndIsPinnedAfterwards() {
        val r = WidgetServers.resolve(list, null, null, office)
        assertSame(office, r.server)
        assertTrue(r.legacy)
        // what the first successful refresh stores
        assertEquals("id-office", r.pinId)
        assertEquals("Office", r.pinName)

        // once pinned it no longer follows the active server
        val pinned = WidgetServers.resolve(list, r.pinId, r.pinName, home)
        assertSame(office, pinned.server)
        assertFalse(pinned.legacy)
    }

    @Test
    fun emptyStringsCountAsLegacy() {
        assertTrue(WidgetServers.resolve(list, "", "", home).legacy)
    }

    @Test
    fun legacyRowWithoutUsableActiveServerHasNoServer() {
        assertNull(WidgetServers.resolve(list, null, null, null).server)
        assertNull(WidgetServers.resolve(list, null, null, server("Other", "id-other")).server)
        assertNull(WidgetServers.resolve(null, null, null, home).server)
        assertNull(WidgetServers.resolve(emptyList(), "id", "name", home).server)
    }

    @Test
    fun sessionScopeDoesNotDependOnTheUniqueId() {
        val noId = server("Garage", null, url = "a.example")
        val scope = WidgetServers.sessionScope(noId.serverName)
        // reading the generated id, or editing the URLs the generated id comes from, does not move the scope
        noId.serverUniqueId
        noId.remoteServerUrl = "b.example"
        assertEquals(scope, WidgetServers.sessionScope(noId.serverName))
        assertEquals(scope, WidgetServers.sessionScope(server("Garage", "persisted-id").serverName))
    }

    @Test
    fun sessionScopeIsPerServerAndKeySafe() {
        val a = WidgetServers.sessionScope("Home")
        val b = WidgetServers.sessionScope("Office")
        assertNotEquals(a, b)
        assertEquals(a, WidgetServers.sessionScope("Home"))
        assertTrue(a.matches(Regex("[a-z0-9]+")))
        assertEquals("default", WidgetServers.sessionScope(null))
        assertEquals("default", WidgetServers.sessionScope(""))
    }
}
