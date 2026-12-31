package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.HealthPermissions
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
        val declared = elements("paid", "uses-permission").map { it.androidName() }.filter { "health" in it }
        assertEquals(
            listOf(
                "READ_STEPS", "READ_DISTANCE", "READ_FLOORS_CLIMBED", "READ_ELEVATION_GAINED",
                "READ_TOTAL_CALORIES_BURNED", "READ_ACTIVE_CALORIES_BURNED", "READ_HYDRATION", "READ_SLEEP",
                "READ_WEIGHT", "READ_LEAN_BODY_MASS", "READ_BONE_MASS",
                "READ_BODY_WATER_MASS", "READ_HEIGHT", "READ_BASAL_METABOLIC_RATE",
                "READ_VO2_MAX", "READ_BODY_FAT", "READ_HEART_RATE",
                "READ_RESTING_HEART_RATE", "READ_HEART_RATE_VARIABILITY", "READ_RESPIRATORY_RATE",
                "READ_OXYGEN_SATURATION", "READ_BODY_TEMPERATURE",
                "READ_BLOOD_PRESSURE", "READ_BLOOD_GLUCOSE",
                "READ_HEALTH_DATA_IN_BACKGROUND",
            ).map { "android.permission.health.$it" },
            declared,
        )
        // each has a sensor which reads it, and each sensor its permission
        assertEquals(
            PhoneSensor.values().mapNotNull { it.health?.permission }.toSet() + HealthPermissions.BACKGROUND,
            declared.toSet(),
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
    fun aTapBeforeHealthConnectAnsweredIsKept() {
        val access = File("src/main/java/nl/hnogames/domoticz/ui/sensors/SensorAccess.kt").readText()
        assertTrue("early = EarlyAsk(sensor, needs, server, servers)" in access)
        assertTrue("if (ask(tap.sensor, tap.needs, tap.server, tap.servers)) allowed(tap.sensor)" in access)
    }

    @Test
    fun theRationaleIsOpenAsAskedAndTheAliasGuarded() {
        val activity = elements("paid", "activity").single { "HealthRationale" in it.androidName() }
        assertEquals("true", activity.getAttributeNS(android, "exported"))
        // in a task of its own, so that Back does not lead into the app, and not kept in the recent apps
        assertTrue(activity.hasAttributeNS(android, "taskAffinity"))
        assertEquals("", activity.getAttributeNS(android, "taskAffinity"))
        assertEquals("true", activity.getAttributeNS(android, "excludeFromRecents"))
        val alias = elements("paid", "activity-alias").single { "Health" in it.androidName() }
        assertEquals(activity.androidName(), alias.getAttributeNS(android, "targetActivity"))
        assertEquals("true", alias.getAttributeNS(android, "exported"))
        assertEquals("android.permission.START_VIEW_PERMISSION_USAGE", alias.getAttributeNS(android, "permission"))
    }
}
