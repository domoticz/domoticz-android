package nl.hnogames.domoticz.ui.connection

import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.ServerError
import com.android.volley.TimeoutError
import nl.hnogames.domoticz.utils.ListCache
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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

    @Test
    fun eachServerHasItsOwnCache() {
        assertNotEquals(ListCache.of("Switches", "home", "1"), ListCache.of("Switches", "cabin", "1"))
        assertNotEquals(ListCache.of("Switches", "home", "1"), ListCache.of("Switches", "home", "2"))
        assertNotEquals("Switches", ListCache.of("Switches", null, null))
    }
}
