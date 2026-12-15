package nl.hnogames.domoticz.ui.energy

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class EnergyIconsResourcesTest {
    private fun declared(): Set<String> {
        // unit tests run with the app module directory as working directory
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("../domoticzapi/src/main/res/values/drawables.xml"))
        val nodes = doc.documentElement.getElementsByTagName("drawable")
        return (0 until nodes.length).map { (nodes.item(it) as org.w3c.dom.Element).getAttribute("name") }.toSet()
    }

    @Test
    fun everyMappedTargetExists() {
        val aliases = declared()
        val targets = EnergyIcons.MAPPED.values.flatten() + EnergyIcons.FALLBACK
        for (name in targets) {
            val file = File("../domoticzapi/src/main/res/drawable/$name.xml")
            assertTrue("$name is neither ${file.path} nor a drawables.xml entry", file.exists() || name in aliases)
        }
    }
}
