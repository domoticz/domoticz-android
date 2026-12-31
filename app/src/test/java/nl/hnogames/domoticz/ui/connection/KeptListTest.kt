package nl.hnogames.domoticz.ui.connection

import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.ServerError
import com.android.volley.TimeoutError
import nl.hnogames.domoticz.utils.ListCache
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
        assertFalse(ListCache.isObsolete(ListCache.of("Switches", "home", "1"), servers))
        assertFalse(ListCache.isObsolete(ListCache.of("Plan4", "home", "1"), servers))
        assertTrue(ListCache.isObsolete(ListCache.of("Plan4", "cabin", "2"), servers))
        assertTrue(ListCache.isObsolete("Plan4", servers))
        assertFalse(ListCache.isObsolete("ConfigInfo", servers))
        assertFalse(ListCache.isObsolete("spark:a@b:1:v", servers))
        // no server could be read
        assertFalse(ListCache.isObsolete(ListCache.of("Switches", "home", "1"), emptySet()))
    }

    @Test
    fun theListsOfAnEditedServerGo() {
        assertTrue(ListCache.isOfServer(ListCache.of("Devices", "new name", "1"), "1"))
        assertFalse(ListCache.isOfServer(ListCache.of("Devices", "home", "12"), "1"))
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
}
