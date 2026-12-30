package nl.hnogames.domoticz.service

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class AutoManifestTest {
    private fun parse(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path)).documentElement

    private fun Element.all(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun Element.name(): String = getAttribute("android:name")

    private val manifest get() = parse("src/main/AndroidManifest.xml")

    /** With a notification use, the car opens the message list of the app instead of its screens. */
    @Test
    fun theCarUsesOnlyTheTemplates() {
        val uses = parse("src/main/res/xml/automotive_app_desc.xml").all("uses").map { it.getAttribute("name") }
        assertEquals(listOf("template"), uses)
    }

    @Test
    fun noOtherSourceSetHasItsOwnDescription() {
        val found = File("src").walk().filter { it.name == "automotive_app_desc.xml" }
            .map { it.invariantSeparatorsPath }.toList()
        assertEquals(listOf("src/main/res/xml/automotive_app_desc.xml"), found)
    }

    @Test
    fun theManifestPointsToTheDescription() {
        val car = manifest.all("meta-data").single { it.name() == "com.google.android.gms.car.application" }
        assertEquals("@xml/automotive_app_desc", car.getAttribute("android:resource"))
    }

    @Test
    fun theCarServiceIsExportedForTheInternetOfThings() {
        val service = manifest.all("service").single { it.name() == "nl.hnogames.domoticz.service.AutoService" }
        assertEquals("true", service.getAttribute("android:exported"))
        assertEquals(listOf("androidx.car.app.CarAppService"), service.all("action").map { it.name() })
        assertEquals(listOf("androidx.car.app.category.IOT"), service.all("category").map { it.name() })
    }
}
