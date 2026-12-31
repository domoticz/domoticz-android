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

    /** A load which reads or saves a list under a shared name would show one server's list for another. */
    @Test
    fun theListsAreCachedPerServerAndTellTheirAge() {
        listOf(
            "Switches.java", "Scenes.java", "Dashboard.java", "Plan.java", "Plans.java", "SensorCardsFragment.kt",
        ).forEach {
            val page = source("fragments/$it")
            assertTrue(it, page.contains("ListCache.key("))
            assertTrue(it, page.contains("KeptList.cached(this, "))
            assertTrue(it, page.contains("KeptList.fresh("))
            assertTrue(it, !Regex("Serializable(Object|WithAge)?\\([^,]+, [^,]+, \"").containsMatchIn(page))
        }
        listOf("Cameras", "Events", "Logs", "UserVariables").forEach {
            assertTrue(it, source("fragments/$it.java").contains("KeptList.fresh("))
        }
        listOf("Recycler", "Card", "Plans", "Dashboard").forEach {
            assertTrue(it, source("app/Domoticz${it}Fragment.java").contains("KeptList.keep(this, "))
        }
    }

    @Test
    fun theListPagesDoNotRepeatWhatTheBarTells() {
        listOf("Recycler", "Card", "Plans", "Dashboard").forEach {
            val page = source("app/Domoticz${it}Fragment.java")
            assertTrue(it, page.contains("if (frameLayout != null && !barTells()) {"))
        }
    }

    @Test
    fun anEditedServerLosesItsCachedListsAndTheRoomScreenLoadsAgain() {
        assertTrue(source("ui/servers/ServerEditorViewModel.kt").contains("removeListCaches(app, after.serverUniqueId)"))
        val room = source("PlanActivity.java")
        assertTrue(room.contains("ConnectionMonitor.INSTANCE.watch(this,"))
        assertTrue(room.contains("ConnectionMonitor.INSTANCE.unwatch(this);"))
    }
}
