package nl.hnogames.domoticz.security

import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.SettingsActivity
import nl.hnogames.domoticz.permissions.PermissionRequestActivity
import nl.hnogames.domoticz.service.NFCServiceActivity
import nl.hnogames.domoticz.widgets.GraphWidgetTapActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LockScopeTest {

    private class Opened : NotTheApp

    @Test
    fun screensWithNothingOfTheUsersAreExempt() {
        listOf(
            NFCServiceActivity::class.java,
            GraphWidgetTapActivity::class.java,
            PermissionRequestActivity::class.java,
            Opened::class.java,
        ).forEach { assertEquals(it.name, LockScope.EXEMPT, LockScope.of(it)) }
    }

    /** Every screen of both flavours: one which is not to be covered has to be named here. */
    @Test
    fun onlyTheNamedScreensOfTheManifestsAreNotCovered() {
        val names = listOf("main", "free", "paid").flatMap { set ->
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(File("src/$set/AndroidManifest.xml")).getElementsByTagName("activity")
            (0 until nodes.length).map { (nodes.item(it) as Element).getAttribute("android:name") }
        }.map { if (it.startsWith(".")) "nl.hnogames.domoticz$it" else it }.toSortedSet()
        val notCovered = names.associateWith { name ->
            // of the paid flavour alone: not on the path of every test run
            if (name.endsWith(".HealthRationaleActivity")) {
                val source = File("src/paid/java/${name.replace('.', '/')}.kt").readText()
                if (", NotTheApp {" in source) LockScope.EXEMPT else LockScope.COVERED
            } else {
                LockScope.of(Class.forName(name, false, javaClass.classLoader))
            }
        }.filterValues { it != LockScope.COVERED }.mapKeys { it.key.substringAfterLast('.') }
        assertEquals(
            mapOf(
                "GraphWidgetTapActivity" to LockScope.EXEMPT,
                "HealthRationaleActivity" to LockScope.EXEMPT,
                "LockActivity" to LockScope.COVER,
                "NFCServiceActivity" to LockScope.EXEMPT,
                "PermissionRequestActivity" to LockScope.EXEMPT,
            ),
            notCovered,
        )
        assertTrue(names.size > 25)
    }

    @Test
    fun theCoverIsNeverCovered() = assertEquals(LockScope.COVER, LockScope.of(LockActivity::class.java))

    @Test
    fun everythingElseIsCovered() {
        listOf(MainActivity::class.java, SettingsActivity::class.java, Any::class.java)
            .forEach { assertEquals(it.name, LockScope.COVERED, LockScope.of(it)) }
    }
}
