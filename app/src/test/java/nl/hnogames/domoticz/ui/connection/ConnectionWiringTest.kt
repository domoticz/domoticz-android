package nl.hnogames.domoticz.ui.connection

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What only a device could show otherwise. */
class ConnectionWiringTest {
    private fun source(path: String) = File("src/main/java/nl/hnogames/domoticz/$path").readText()

    @Test
    fun theMonitorHearsTheRequestsAndTheScreenWatchesWhileStarted() {
        assertTrue(source("app/AppController.java").contains("ConnectionMonitor.install();"))
        val main = source("MainActivity.java")
        assertTrue(main.contains("ConnectionMonitor.INSTANCE.watch(this,"))
        assertTrue(main.contains("ConnectionMonitor.INSTANCE.unwatch(this);"))
        assertTrue(main.contains("ConnectionBarModel.Companion.of(ConnectionMonitor.INSTANCE.getState(), isAppLocked(),"))
    }

    @Test
    fun theListPagesDoNotRepeatWhatTheBarTells() {
        listOf("Recycler", "Card", "Plans", "Dashboard").forEach {
            val page = source("app/Domoticz${it}Fragment.java")
            assertTrue(it, page.contains("if (frameLayout != null && !barTells()) {"))
        }
    }
}
