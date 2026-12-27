package nl.hnogames.domoticz.ui.message

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What only a device could show otherwise. */
class MessageWiringTest {
    private fun source(path: String) = File("src/main/java/nl/hnogames/domoticz/$path").readText()

    @Test
    fun aWrongCodeOfTheAppLockIsToldInItsDialog() {
        val lock = source("MainActivity.java")
            .substringAfter("void FallbackSecurity(boolean wrongCode)").substringBefore("public void initTalkBack")
        assertTrue(lock.contains("passwordDialog.show(wrongCode ? getString(R.string.security_wrong_code) : null)"))
        assertTrue(lock.contains("FallbackSecurity(true)"))
        assertFalse(lock.contains("showSnackbar") || lock.contains("AppMessages"))
    }

    @Test
    fun theLastBarIsForgottenWithItsScreen() {
        val messages = source("ui/message/AppMessages.kt")
        assertTrue(Regex("""if \(shown\?\.bar === dismissed\) shown = null""").containsMatchIn(messages))
        assertTrue(Regex("""if \(last\.owner !== activity\) return\s+shown = null""").containsMatchIn(messages))
        assertTrue(Regex("""if \(last\.owner !== sheet\) return\s+shown = null""").containsMatchIn(messages))
    }
}
