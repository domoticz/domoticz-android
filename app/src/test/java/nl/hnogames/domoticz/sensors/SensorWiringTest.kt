package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What only a device could show otherwise. */
class SensorWiringTest {
    private fun source(path: String) = File("src/main/java/nl/hnogames/domoticz/$path").readText()

    @Test
    fun theSilenceIsNotedBeforeAnythingMovesWhenTheAppWasHeard() {
        val run = source("sensors/SensorWorker.kt")
            .substringAfter("private fun run() {").substringBefore("/** Runs [work] with a note")
        val noted = run.indexOf("store.runStarted(")
        assertTrue(noted >= 0)
        for (later in listOf("store.setResult(", "SensorRun(", "run.run(")) {
            assertTrue(later, run.indexOf(later) > noted)
        }
    }

    @Test
    fun theJournalIsStartedBeforeTheServersAreRead() {
        val worker = source("sensors/SensorWorker.kt")
        val noted = worker.indexOf("noted(context, noted@{")
        assertTrue(noted >= 0)
        assertTrue(worker.indexOf("ServerUtil(context).serverList") > noted)
        assertTrue(worker.indexOf("localNetworkMissing(context, target)") > noted)
    }

    @Test
    fun theSensorsPageOfTheNotificationWaitsForTheAppLock() {
        val main = source("MainActivity.java")
        val branch = main.substringAfter("intent.removeExtra(EXTRA_OPEN_SENSORS);").substringBefore("return;")
        assertTrue(Regex("""sensorsPending = true;\s+maybeOpenSensors\(\);""").containsMatchIn(branch))
        val open = main.substringAfter("private void maybeOpenSensors() {").substringBefore("SensorsActivity.class")
        assertTrue(open.contains(
            "RoutinesOpenGate.open(sensorsPending, isFinishing(), isDestroyed(), isAppLocked())"))
        // and is tried again on the return after the unlock
        val waiting = main.substringAfter("private void finishWaiting() {").substringBefore("public void onDestroy()")
        assertTrue("maybeOpenSensors();" in waiting)
    }

    @Test
    fun aSilenceIsAlsoKeptWhenTheProcessStarts() {
        val app = source("app/AppController.java")
        assertTrue(app.substringAfter("public void onCreate() {").contains("noteSensorSilence();"))
        assertTrue(app.contains("store.noteSilence(EntitlementRepository.isPaused())"))
    }

    @Test
    fun aRenewalTakesThePausedNoticeAway() {
        assertTrue(source("billing/PremiumChange.kt")
            .contains("withdraw = { RoutineNotifications.sensorsResumed(app) }"))
        val notices = source("routines/engine/RoutineNotifications.kt")
        assertTrue(notices.contains("SENSORS_PAUSED_ID = 7305"))
        assertTrue(Regex("""fun sensorsResumed\(context: Context\) = [^\n]*\.cancel\(SENSORS_PAUSED_ID\)""")
            .containsMatchIn(notices))
        assertTrue(Regex("""fun sensorsPaused\([\s\S]{0,120}?context, SENSORS_PAUSED_ID,""").containsMatchIn(notices))
    }

    @Test
    fun theRunJournalStaysOnThisPhone() {
        val rules = File("src/main/res/xml/data_extraction_rules.xml").readText()
        for (block in listOf("cloud-backup", "device-transfer")) {
            val excluded = rules.substringAfter("<$block>").substringBefore("</$block>")
            assertTrue(block, excluded.contains("path=\"${RunJournal.FILE}.xml\""))
        }
    }

    @Test
    fun aRenewalSendsAtOnce() {
        val change = source("billing/PremiumChange.kt")
        val before = change.indexOf("val wasPaused = prefs.getBoolean(APPLIED, false)")
        // read before the transition notes the new state
        assertTrue(before >= 0 && before < change.indexOf("applied = {"))
        assertTrue(Regex(
            """SensorLapsed\.resumed\(wasPaused, EntitlementRepository\.isPaused\(\), state\)\)\s*SensorScheduler\.runNow\(app\)""")
            .containsMatchIn(change))
    }
}
