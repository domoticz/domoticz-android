package nl.hnogames.domoticz.ui.connection

import com.android.volley.AuthFailureError
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.ServerError
import com.android.volley.TimeoutError
import nl.hnogames.domoticzapi.Utils.PlainHttpRefusedException
import nl.hnogames.domoticzapi.Utils.SignInNeededException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.cert.CertificateException

class OfflineStartTest {

    private val main = File("src/main/java/nl/hnogames/domoticz/MainActivity.java").readText()

    private fun reply(status: Int) = NetworkResponse(status, ByteArray(0), false, 1, emptyList())

    @Test
    fun onlyAServerWhichWasNotReachedOpensTheCache() {
        listOf(TimeoutError(), NoConnectionError(), ServerError(reply(502))).forEach {
            assertTrue(it.toString(), OfflineStart.unreached(it, false))
        }
        listOf(
            AuthFailureError(reply(401)), AuthFailureError(reply(403)), ServerError(reply(500)),
            NoConnectionError(CertificateException()), NoConnectionError(PlainHttpRefusedException()),
            SignInNeededException(), Exception("Failed: wrong"),
        ).forEach { assertFalse(it.toString(), OfflineStart.unreached(it, false)) }
        // a code is asked for: its screen, also when Domoticz is away
        assertFalse(OfflineStart.unreached(TimeoutError(), true))
    }

    @Test
    fun eachPageIsAskedForTheListWhichItSaves() {
        val fragments = File("src/main/java/nl/hnogames/domoticz/fragments")
        listOf("Dashboard", "Switches", "Scenes", "Plans").forEach {
            val key = OfflineStart.cacheKey("nl.hnogames.domoticz.fragments.$it")!!
            assertTrue(it, File(fragments, "$it.java").readText().contains("ListCache.key(mContext, \"$key\")"))
        }
        listOf("Temperature", "Weather", "Utilities").forEach {
            val key = OfflineStart.cacheKey("nl.hnogames.domoticz.fragments.$it")!!
            assertTrue(it, File(fragments, "$it.kt").readText().contains("cacheKey = \"$key\""))
        }
        assertEquals("Devices", OfflineStart.cacheKey("nl.hnogames.domoticz.fragments.Dashboard"))
        assertNull(OfflineStart.cacheKey("nl.hnogames.domoticz.fragments.Cameras"))
        assertNull(OfflineStart.cacheKey("nl.hnogames.domoticz.fragments.Energy"))
    }

    @Test
    fun theStartUpIsFinishedOnceByTheFirstAnswer() {
        // one run at a time, and the end of it ends the offline start
        assertTrue(main.contains("if (!startRunning)"))
        val finished = main.substringAfter("private void FinishedGettingConfig() {").substringBefore("showPausedNotice();")
        assertTrue(finished.contains("offlineStart = false;"))
        assertTrue(main.contains("if (offlineStart && !isAppLocked() && !ConnectionMonitor.tells())"))
        // every failure of the start-up goes the same way
        assertEquals(3, Regex("startFailed\\(error, ").findAll(main).count())
    }
}
