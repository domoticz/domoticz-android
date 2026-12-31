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
        assertTrue(main.contains("if (!mainState.getStartUp().getRunning())"))
        val finished = main.substringAfter("private void FinishedGettingConfig() {").substringBefore("showPausedNotice();")
        assertTrue(finished.contains("boolean offline = mainState.getStartUp().finished();"))
        assertTrue(main.contains("if (mainState.getStartUp().changed(ConnectionMonitor.INSTANCE.getState(), isAppLocked()))"))
        // every failure of the start-up goes the same way
        assertEquals(3, Regex("startFailed\\(error, ").findAll(main).count())
    }

    private val ok = ConnectionState(lastAnswer = 10)
    private val away = ok.unreached()

    /** A start which failed and opened on the list. */
    private fun offline() = StartUp().apply {
        began()
        failed(away)
        openedOffline()
    }

    @Test
    fun theFirstAnswerRunsTheStartUpAgainOnce() {
        val start = offline()
        assertFalse(start.changed(away, false))
        assertTrue(start.changed(ok.answered(20), false))
        start.began()
        assertFalse(start.changed(ok.answered(30), false))
        assertTrue(start.finished())
        assertFalse(start.offline)
        assertFalse(start.changed(ok.answered(40), false))
    }

    @Test
    fun aRunWhichTimesOutIsNotRunOverAndOver() {
        val start = offline()
        assertTrue(start.changed(ok.answered(20), false))
        start.began()
        // the login is answered, the config is not
        assertFalse(start.changed(ok.answered(30), false))
        start.failed(ok.answered(30).noAnswer())
        assertFalse(start.changed(ok.answered(30).noAnswer(), false))
        assertTrue(start.changed(ok.answered(50), false))
        // and after the bar told it, an answer counts again
        start.began()
        start.failed(away)
        assertTrue(start.changed(ok, false))
    }

    @Test
    fun anotherStartLeavesNothingOfTheOfflineOne() {
        val start = offline()
        start.reset()
        start.began()
        start.failed(away)
        assertFalse(start.offline)
        assertFalse(start.changed(ok.answered(20), false))
        start.began()
        assertFalse(start.finished())
        assertTrue(main.substringAfter("public void initScreen() {").substringBefore("if (mSharedPrefs")
            .contains("mainState.getStartUp().reset();"))
        assertTrue(main.substringAfter("private void onLocalNetworkUsable() {").substringBefore("GetDomoticzAuthAndConfig();")
            .contains("mainState.getStartUp().reset();"))
    }

    @Test
    fun anAnswerBehindTheLockFinishesAtTheUnlock() {
        val start = offline()
        assertFalse(start.changed(ok.answered(20), true))
        assertTrue(start.unlocked(ok.answered(20)))
        assertFalse(start.unlocked(away))
        assertFalse(StartUp().unlocked(ok))
        val waiting = main.substringAfter("private void finishWaiting() {").substringBefore("public void onDestroy()")
        assertTrue(Regex("if \\(!isAppLocked\\(\\)\\) \\{[^}]*reconnect\\(\\);\\s+finishAfterUnlock\\(\\);").containsMatchIn(waiting))
        val resume = main.substringAfter("public void onResume() {").substringBefore("private void finishWaiting()")
        assertTrue("finishWaiting();" in resume)
    }

    @Test
    fun aRotationKeepsTheStateAndRedoesARunWhichWasCutOff() {
        val start = offline()
        assertFalse(start.restored())
        assertTrue(start.offline)
        start.began()
        assertTrue(start.restored())
        assertFalse(start.running)
        val restore = main.substringAfter("private void restoreScreen(").substringBefore("public void initScreen()")
        assertTrue(Regex("if \\(mainState\\.getStartUp\\(\\)\\.restored\\(\\)\\)\\s+finishOfflineStart\\(\\);").containsMatchIn(restore))
        // the lock covers the page and changes nothing about it
        assertTrue(Regex("!localNetworkStartPending\\s+&& mSharedPrefs\\.isWelcomeWizardSuccess\\(\\)").containsMatchIn(main))
    }

    @Test
    fun aSwitchOfUserDropsWhatTheUserBeforeSaw() {
        val switch = main.substringAfter("private void askPasswordAndSwitchUser(").substringBefore("public void retryConnection()")
            .substringAfter("setUserCredentials(").substringBefore("initScreen();")
        assertTrue(switch.contains("SerializableManager.removeListCaches(MainActivity.this, server.getServerUniqueId());"))
        assertTrue(switch.contains("VoiceCatalogLoader.forget();"))
        val saved = File("src/main/java/nl/hnogames/domoticz/ui/servers/ServerEditorViewModel.kt").readText()
            .substringAfter("private fun forgetOld(")
        assertTrue(saved.contains("SerializableManager.removeListCaches(app, after.serverUniqueId)"))
        assertTrue(saved.contains("VoiceCatalogLoader.forget()"))
    }

    @Test
    fun aRefusedShortcutStartAndAnUnreadableCacheStillShowAPage() {
        assertEquals(3, Regex("startFailed\\(error, \\(\\) -> addFragment\\(true\\)\\);").findAll(main).count())
        val cache = File("src/main/java/nl/hnogames/domoticz/utils/SerializableManager.java").readText()
        assertTrue(cache.contains("callback.onObjectLoaded(null)"))
        assertTrue(cache.substringAfter("void readSerializedWithAge(").substringBefore("interface AgedCallback")
            .substringAfter("catch (Exception e)").contains("callback.onObjectLoaded(null, 0)"))
        assertTrue(cache.substringAfter("void readSerializedObject(").substringBefore("void unreadable(")
            .split("unreadable(context, fileName, callback);").size == 5)
    }
}
