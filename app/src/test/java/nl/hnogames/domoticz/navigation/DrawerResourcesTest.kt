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
    fun drawerIconsAreExistingDrawables() {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/drawer_actions.xml"))
        val arrays = doc.documentElement.getElementsByTagName("array")
        var icons: Element? = null
        for (i in 0 until arrays.length) {
            val node = arrays.item(i) as Element
            if (node.getAttribute("name") == "drawer_icons") icons = node
        }
        val items = icons!!.getElementsByTagName("item")
        assertTrue(items.length > 0)
        for (i in 0 until items.length) {
            val value = items.item(i).textContent.trim()
            assertTrue("$value is not a @drawable/ reference", value.startsWith("@drawable/"))
            val file = File("src/main/res/drawable/${value.removePrefix("@drawable/")}.xml")
            assertTrue("$value has no file ${file.path}", file.exists())
        }
    }

    @Test
    fun drawerArraysHaveEqualLength() {
        val titles = itemCount("drawer_actions")
        assertTrue(titles > 0)
        assertEquals(titles, itemCount("drawer_fragments"))
        assertEquals(titles, itemCount("drawer_icons"))
    }

    private fun items(name: String): List<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/drawer_actions.xml"))
        val arrays = doc.documentElement.childNodes
        for (i in 0 until arrays.length) {
            val node = arrays.item(i)
            if (node is Element && node.getAttribute("name") == name) {
                val list = node.getElementsByTagName("item")
                return (0 until list.length).map { list.item(it).textContent.trim() }
            }
        }
        throw AssertionError("array $name not found")
    }

    @Test
    fun energyHasTheSameIndexInTheDrawerArrays() {
        val i = items("drawer_actions").indexOf("@string/title_energy")
        assertTrue(i >= 0)
        assertEquals("nl.hnogames.domoticz.fragments.Energy", items("drawer_fragments")[i])
        assertEquals("@drawable/nav_energy_24px", items("drawer_icons")[i])
        // the settings list of startup screens follows the drawer order
        assertEquals(i, items("startup_actions").indexOf("@string/title_energy"))
    }

    @Test
    fun startupFragmentsListEnergyOnce() {
        // startup_fragments is the legacy class list, in its own order
        assertEquals(1, items("startup_fragments").count { it == "nl.hnogames.domoticz.fragments.Energy" })
        assertEquals(items("startup_actions").size, items("startup_fragments").size)
    }
}
