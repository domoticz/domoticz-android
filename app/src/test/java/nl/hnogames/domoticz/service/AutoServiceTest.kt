package nl.hnogames.domoticz.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AutoServiceTest {
    @Test
    fun onlyADebugBuildTakesEveryHost() {
        assertEquals(0, AutoService.allowedHosts(true))
        assertEquals(androidx.car.app.R.array.hosts_allowlist_sample, AutoService.allowedHosts(false))
    }

    @Test
    fun aReleaseBuildGetsTheValidatorOfTheList() {
        fun validator(debug: Boolean) = AutoService.hostValidator(debug, "every") { "list $it" }
        assertEquals("every", validator(true))
        assertEquals("list ${androidx.car.app.R.array.hosts_allowlist_sample}", validator(false))
    }

    @Test
    fun everyHostIsOnlyTakenThroughTheDebugCheck() {
        val sources = File("src/main/java").walk().filter { it.extension == "java" || it.extension == "kt" }
            .joinToString("\n") { it.readText() }
        assertEquals(1, Regex("ALLOW_ALL_HOSTS_VALIDATOR").findAll(sources).count())
        val wired = Regex("""hostValidator\(\s*BuildConfig\.DEBUG,\s*HostValidator\.ALLOW_ALL_HOSTS_VALIDATOR\s*,""")
        assertTrue(wired.containsMatchIn(sources))
    }
}
