package nl.hnogames.domoticz.service

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class WearListenerWiringTest {
    private fun Element.children(tag: String): List<Element> =
        getElementsByTagName(tag).let { found -> (0 until found.length).map { found.item(it) as Element } }

    /** A filter without a path lets every watch message start a fetch of all devices. */
    @Test
    fun theListenerIsStartedByThePathsTheWatchSendsOnly() {
        val watch = File("../wear/src/main/java/nl/hnogames/domoticz")
        val sent = watch.walkTopDown().filter { it.extension == "java" || it.extension == "kt" }
            .flatMap { Regex("sendMessage\\((\\w+),").findAll(it.readText()).map { m -> m.groupValues[1] } }
            .toList()
        assertEquals(setOf("RECEIVE_DATA", "SEND_SWITCH"), sent.toSet())

        listOf("main", "free", "paid").forEach { source ->
            val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(File("src/$source/AndroidManifest.xml"))
            val service = manifest.documentElement.children("service")
                .single { it.getAttribute("android:name").endsWith(".WearMessageListenerService") }
            val data = service.children("data")
            assertEquals(source, listOf("/receive_data", "/send_switch"), data.map { it.getAttribute("android:path") })
        }
    }
}
