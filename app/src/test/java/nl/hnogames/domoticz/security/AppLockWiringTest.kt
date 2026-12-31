package nl.hnogames.domoticz.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class AppLockWiringTest {
    private val sources = File("src/main/java/nl/hnogames/domoticz")

    private fun source(path: String) = File(sources, path).readText()

    @Test
    fun theLockScreenIsNotExported() {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml")).getElementsByTagName("activity")
        val lock = (0 until nodes.length).map { nodes.item(it) as Element }
            .single { it.getAttribute("android:name") == "nl.hnogames.domoticz.security.LockActivity" }
        assertEquals("false", lock.getAttribute("android:exported"))
        assertEquals("singleTop", lock.getAttribute("android:launchMode"))
    }

    @Test
    fun aWrongCodeIsToldInTheDialog() {
        val lock = source("security/LockActivity.kt")
        assertTrue("else askPassword(true)" in lock)
        assertTrue("dialog.show(if (wrong) getString(R.string.security_wrong_code) else null)" in lock)
    }

    @Test
    fun theLockUsesAClockWhichRunsInSleepAndStartsLocked() {
        val lock = source("security/AppLock.kt")
        assertTrue("AppLockState(SystemClock::elapsedRealtime) { settings?.isStartupSecurityEnabled ?: true }" in lock)
    }

    @Test
    fun backNeverClosesTheLockScreen() {
        val lock = source("security/LockActivity.kt")
        assertTrue("addCallback(this) { LockRules.back({ moveTaskToBack(true) }, ::goHome) }" in lock)
    }

    /**
     * Who starts something for a result, and the activity that hosts it. A new caller belongs here, on an activity
     * with the trip hook: otherwise the app locks while the user is in a picker.
     */
    private val forResult = mapOf(
        "MainActivity.java" to "MainActivity.java",
        "ServerListSettingsActivity.java" to "ServerListSettingsActivity.java",
        "FirebaseSettingsActivity.java" to "FirebaseSettingsActivity.java",
        "SettingsActivity.java" to "SettingsActivity.java",
        "fragments/Camera.java" to "CameraActivity.java",
        "onboarding/fragments/ImportSettingsFragment.java" to "onboarding/OnboardingActivity.java",
        "ui/onboarding/OnboardingFragment.kt" to "onboarding/OnboardingActivity.java",
        "ui/routines/AddStarterFlowFragment.kt" to "ui/routines/RoutinesActivity.kt",
        // opens the settings of the system, from whatever screen asks for a permission
        "permissions/PermissionManager.kt" to "onboarding/OnboardingActivity.java",
    )

    @Test
    fun everyCallerForAResultIsKnown() {
        val calls = Regex(
            "\\bstartActivityForResult\\(|ActivityResultContracts\\.(StartActivityForResult|StartIntentSenderForResult|" +
                "Open\\w*Document|CreateDocument|Get\\w*Content|TakePicture)",
        )
        val found = sources.walk().filter { it.isFile && calls.containsMatchIn(it.readText()) }
            .map { it.relativeTo(sources).invariantSeparatorsPath }
            .filter { it != "app/AppCompatAssistActivity.java" }
            .toSortedSet()
        // OnboardingActivity is found for its own override
        assertEquals((forResult.keys + "onboarding/OnboardingActivity.java").toSortedSet(), found)
    }

    @Test
    fun everyHostTellsTheLock() {
        val hook = "AppLock.startingForResult(this, intent, requestCode);"
        assertTrue(hook in source("app/AppCompatAssistActivity.java"))
        forResult.values.toSet().forEach { host ->
            val text = source(host)
            assertTrue(
                host,
                hook in text || "extends AppCompatAssistActivity" in text || ": AppCompatAssistActivity()" in text,
            )
            // a start which failed is no trip
            if (hook in text) assertTrue(host, text.indexOf("super.startActivityForResult") < text.indexOf(hook))
        }
    }
}
