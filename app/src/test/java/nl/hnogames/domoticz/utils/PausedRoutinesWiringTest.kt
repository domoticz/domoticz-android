package nl.hnogames.domoticz.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** None of these can be run without a running app, so their source is read. */
class PausedRoutinesWiringTest {
    private fun source(path: String) =
        File("src/main/java/nl/hnogames/domoticz/$path").readText().replace("\r", "")

    @Test fun nothingIsQueuedAndQueuedWorkIsRefusedWhilePaused() {
        assertTrue(
            source("routines/engine/RoutineDispatcher.kt")
                .contains("if (EntitlementRepository.isPaused()) return Dispatched(app, emptyList()"),
        )
        assertTrue(source("routines/engine/RoutineRuns.kt").contains("!EntitlementRepository.isPaused() && when (kind)"))
    }

    /** An import, a boot or a resume while paused must not register or schedule anything. */
    @Test fun whateverStartsOrRegistersAsksWhetherTheKindRuns() {
        listOf(
            "utils/GeoUtils.java", "routines/engine/RoutineRegistrations.kt", "service/BootUpReceiver.java",
            "service/UpdateReceiver.java", "service/TaskService.java", "service/LocationProviderChangedReceiver.java",
            "service/WifiReceiver.java", "service/WifiReceiverManager.java", "app/AppController.java",
            "routines/engine/RoutineSideEffects.kt",
        ).forEach {
            val text = source(it)
            assertTrue(it, text.contains("KindMasterPrefs.isActive("))
            assertFalse(it, Regex("is(Geofence|Wifi|Beacon)Enabled|KindMasterPrefs\\.isOn").containsMatchIn(text))
        }
        assertTrue(source("ui/routines/StarterSideEffects.kt").contains("filter { KindMasterPrefs.isActive(context, it) }"))
    }
}
