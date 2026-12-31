package nl.hnogames.domoticz.ui.connection

import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.ServerError
import com.android.volley.TimeoutError
import nl.hnogames.domoticz.utils.ListCache
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class KeptListTest {
    @Test
    fun theListStaysOnlyWhenTheServerSaidNothing() {
        assertTrue(KeptList.stays(TimeoutError(), true, true))
        assertTrue(KeptList.stays(NoConnectionError(), true, true))
        assertTrue(KeptList.stays(Exception(), false, true))
        // a refusal or an error is an answer
        assertFalse(KeptList.stays(ServerError(NetworkResponse(500, ByteArray(0), false, 0L, emptyList())), true, true))
        assertFalse(KeptList.stays(Exception(), true, true))
        // nothing to show
        assertFalse(KeptList.stays(TimeoutError(), false, false))
    }

    /** Volley's report of a 401 without WWW-Authenticate: the page has to tell that the sign-in failed. */
    @Test
    fun aRefusalWithoutChallengeIsAnAnswer() {
        val refused = NoConnectionError(IOException("No authentication challenges found"))
        assertFalse(KeptList.stays(refused, true, true))
    }

    @Test
    fun aListOfAServerWhichIsGoneOrChangedIsNotRead() {
        val servers = setOf(ListCache.of("", "home", "1"))
        assertFalse(ListCache.isObsolete(ListCache.ofUser("Switches", "admin", "home", "1"), servers))
        assertFalse(ListCache.isObsolete(ListCache.ofUser("Plan4", "admin", "home", "1"), servers))
        assertTrue(ListCache.isObsolete(ListCache.ofUser("Plan4", "admin", "cabin", "2"), servers))
        assertTrue(ListCache.isObsolete("Plan4", servers))
        assertFalse(ListCache.isObsolete("ConfigInfo", servers))
        assertFalse(ListCache.isObsolete("spark:a@b:1:v", servers))
        // no server could be read
        assertFalse(ListCache.isObsolete(ListCache.ofUser("Switches", "admin", "home", "1"), emptySet()))
    }

    @Test
    fun aServerListWhichWasNotFullyReadRemovesNoList() {
        val read = listOf(ServerInfo().apply { serverName = "home"; serverUniqueId = "1" }, null)
        assertEquals(setOf(ListCache.of("", "home", "1")), ListCache.serverKeys(read, false))
        assertEquals(emptySet<String>(), ListCache.serverKeys(read, true))
        val wiring = java.io.File("src/main/java/nl/hnogames/domoticz/utils/SerializableManager.java").readText()
        assertTrue("servers.isServerListDamaged() || servers.hasUnreadableServers()" in wiring)
    }

    @Test
    fun theListsOfAnEditedServerGo() {
        assertTrue(ListCache.isOfServer(ListCache.ofUser("Devices", "admin", "new name", "1"), "1"))
        assertFalse(ListCache.isOfServer(ListCache.ofUser("Devices", "admin", "home", "12"), "1"))
        assertFalse(ListCache.isOfServer("ConfigInfo", "1"))
    }

    @Test
    fun aClockWhichMovedBackLeavesTheAgeUnknown() {
        assertEquals(0L, ListCache.savedAt(10_000_000L, 5_000_000L))
        assertEquals(4_000_000L, ListCache.savedAt(4_000_000L, 5_000_000L))
        assertEquals(5_000_001L, ListCache.savedAt(5_000_001L, 5_000_000L))
    }

    @Test
    fun eachServerHasItsOwnCache() {
        assertNotEquals(ListCache.of("Switches", "home", "1"), ListCache.of("Switches", "cabin", "1"))
        assertNotEquals(ListCache.of("Switches", "home", "1"), ListCache.of("Switches", "home", "2"))
        assertNotEquals("Switches", ListCache.of("Switches", null, null))
    }

    /** A viewer with a few shared devices must never get the list which an admin was shown. */
    @Test
    fun eachUserHasItsOwnCache() {
        val admin = ListCache.ofUser("Switches", "admin", "home", "1")
        assertNotEquals(admin, ListCache.ofUser("Switches", "viewer", "home", "1"))
        assertNotEquals(admin, ListCache.ofUser("Switches", null, "home", "1"))
        assertFalse(admin, admin.contains("admin"))
        // goes with the server: at a switch of user, at an edit and when the server is removed
        assertTrue(ListCache.isOfServer(admin, "1"))
        assertTrue(ListCache.isOfServer(ListCache.ofUser("ConfigInfo", "admin", "home", "1"), "1"))
        // a list from before users had their own is of an unknown user
        val servers = setOf(ListCache.of("", "home", "1"))
        assertTrue(ListCache.isObsolete(ListCache.of("Switches", "home", "1"), servers))
        assertFalse(ListCache.isObsolete(admin, servers))
    }

    @Test
    fun theVoiceCatalogIsPerUserAndGoesWithTheLists() {
        val admin = ListCache.ofUser("VoiceCatalog", "admin", "home", "1")
        assertNotEquals(admin, ListCache.ofUser("VoiceCatalog", "viewer", "home", "1"))
        assertTrue(ListCache.isOfServer(admin, "1"))
        assertFalse(ListCache.isObsolete(admin, setOf(ListCache.of("", "home", "1"))))
        // the one of before held the names for every user
        assertTrue(ListCache.isObsolete("VoiceCatalog:1", emptySet()))
        val loader = java.io.File("src/main/java/nl/hnogames/domoticz/speech/VoiceCatalogLoader.kt").readText()
        assertTrue("ListCache.key(app, VoiceCatalogDisk.CACHE)" in loader)
        assertTrue("if (activeId(app) != id || ownerKey(app) != owner) return" in loader)
    }
}
