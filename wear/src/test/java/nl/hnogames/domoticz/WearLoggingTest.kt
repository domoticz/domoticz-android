package nl.hnogames.domoticz

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What only a watch could show otherwise. */
class WearLoggingTest {
    private fun source(path: String) = File("src/main/java/nl/hnogames/domoticz/$path").readText()

    /** A message and a parsed device hold names and values. */
    @Test
    fun theLogsHoldNoMessagesOrDevices() {
        val logs = listOf("WearActivity.java", "app/DomoticzActivity.java")
            .flatMap { source(it).lines() }.filter { "Log." in it || "printStackTrace" in it }
        listOf("printStackTrace", "getMessage()", "+ text", "+ messageEvent)", "switches.toString", "getDisplayName").forEach {
            assertFalse(it, logs.any { line -> it in line })
        }
    }

    @Test
    fun theFailedSendIsToldOnTheMainThread() {
        assertTrue(Regex("runOnUiThread\\(\\(\\) ->\\s+Toast\\.makeText").containsMatchIn(source("app/DomoticzActivity.java")))
    }
}
