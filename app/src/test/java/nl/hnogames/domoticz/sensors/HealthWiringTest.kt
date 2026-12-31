package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Health Connect is in the paid app only. */
class HealthWiringTest {
    private val android = "http://schemas.android.com/apk/res/android"

    private fun manifest(set: String) = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(File("src/$set/AndroidManifest.xml"))

    private fun elements(set: String, tag: String): List<Element> {
        val found = manifest(set).getElementsByTagName(tag)
        return (0 until found.length).map { found.item(it) as Element }
    }

    private fun Element.androidName() = getAttributeNS(android, "name")

    @Test
    fun theFreeAppDeclaresNothingForHealth() {
        for (set in listOf("main", "free")) {
            val text = File("src/$set/AndroidManifest.xml").readText()
            for (word in listOf("permission.health", "androidx.health", "healthdata", "HEALTH_PERMISSIONS", "HealthRationale")) {
                assertFalse("$set: $word", word in text)
            }
        }
        val source = File("src/free/java").walk().filter { it.isFile }.joinToString("") { it.readText() }
        assertTrue("fun link(context: Context): HealthLink? = null" in source)
        assertFalse("androidx.health" in source)
        // nor may shared code reach for the library, which the free app does not have
        assertFalse(File("src/main/java").walk().filter { it.isFile }.any { "import androidx.health" in it.readText() })
    }

    @Test
    fun theLibraryIsOfThePaidAppOnly() {
        val lines = File("build.gradle").readLines().filter { "androidx.health" in it }
        assertEquals(listOf("paidImplementation 'androidx.health.connect:connect-client:1.1.0'"), lines.map { it.trim() })
    }

    @Test
    fun thePaidAppAsksOnlyForWhatItReads() {
        assertEquals(
            listOf("android.permission.health.READ_STEPS", "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"),
            elements("paid", "uses-permission").map { it.androidName() }.filter { "health" in it },
        )
    }

    @Test
    fun theRationaleDoesNotCountAsTheAppBeingInUse() {
        val screen = File("src/paid/java/nl/hnogames/domoticz/ui/sensors/HealthRationaleActivity.kt").readText()
        assertTrue(": AppCompatAssistActivity(), NotTheApp {" in screen)
        // nothing of the intent is read
        assertFalse(Regex("\\bgetIntent\\b|\\bintent\\.|Extra\\(").containsMatchIn(screen))
        val tracker = File("src/main/java/nl/hnogames/domoticz/app/AppController.java").readText()
        assertEquals(2, tracker.split("if (activity instanceof NotTheApp) return;").size - 1)
    }

    @Test
    fun theRationaleIsOpenAsAskedAndTheAliasGuarded() {
        val activity = elements("paid", "activity").single { "HealthRationale" in it.androidName() }
        assertEquals("true", activity.getAttributeNS(android, "exported"))
        val alias = elements("paid", "activity-alias").single { "Health" in it.androidName() }
        assertEquals(activity.androidName(), alias.getAttributeNS(android, "targetActivity"))
        assertEquals("true", alias.getAttributeNS(android, "exported"))
        assertEquals("android.permission.START_VIEW_PERMISSION_USAGE", alias.getAttributeNS(android, "permission"))
    }
}
