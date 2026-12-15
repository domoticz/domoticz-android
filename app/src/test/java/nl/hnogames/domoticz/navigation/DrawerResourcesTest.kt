package nl.hnogames.domoticz.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class DrawerResourcesTest {
    private fun itemCount(name: String): Int {
        // unit tests run with the module directory as working directory
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/drawer_actions.xml"))
        val arrays = doc.documentElement.childNodes
        for (i in 0 until arrays.length) {
            val node = arrays.item(i)
            if (node is Element && node.getAttribute("name") == name) {
                return node.getElementsByTagName("item").length
            }
        }
        throw AssertionError("array $name not found")
    }

    @Test
    fun drawerArraysHaveEqualLength() {
        val titles = itemCount("drawer_actions")
        assertTrue(titles > 0)
        assertEquals(titles, itemCount("drawer_fragments"))
        assertEquals(titles, itemCount("drawer_icons"))
    }
}
