package nl.hnogames.domoticz.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What the screen reader and the app's own speech are given when the server took a command. */
class CommandSpeechWiringTest {
    private fun source(path: String) = File("src/main/java/nl/hnogames/domoticz/$path").readText()

    @Test
    fun everyCommandTellsTheScreenReaderItsOwnShortText() {
        // switches, state, and blinds; favourites and texts say the spoken words to both
        val wanted = mapOf("Dashboard" to 4, "Plan" to 4, "Switches" to 4, "Scenes" to 1)
        for ((name, count) in wanted) {
            val calls = source("fragments/$name.java").lines().filter { "Haptics.taken(" in it }
            val commands = calls.filter { "R.string.favorite_" !in it && !it.contains("frameLayout, text)") }
            assertEquals(name, count, commands.size)
            commands.forEach { assertTrue("$name: $it", it.contains("announce")) }
        }
    }

    @Test
    fun theScreenReaderIsQuietWhereTheAppSpeaks() {
        val haptics = source("ui/Haptics.kt")
        assertTrue(haptics.contains(
            "announce(view, announced, host is MainActivity && SharedPrefUtil(host).isTalkBackEnabled)"))
        assertTrue(haptics.contains(
            "CommandAnnouncement.wanted(reader?.isTouchExplorationEnabled == true, AppMessages.isLocked(), appSpeaks)"))
    }

    @Test
    fun noReasonTextOfFirebaseReachesTheLog() {
        assertTrue(source("MainActivity.java").contains("Log.w(TAG, \"getFirebaseToken failed\");"))
        assertTrue(source("FirebaseSettingsActivity.java")
            .contains("Log.e(TAG, \"Failed to parse google-services.json: \" + e.getClass().getSimpleName());"))
    }
}
