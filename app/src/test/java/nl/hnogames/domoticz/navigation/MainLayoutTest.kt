package nl.hnogames.domoticz.navigation

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class MainLayoutTest {
    private fun root(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$path.xml")).documentElement

    /** The ids of a layout with its includes filled in. */
    private fun ids(path: String): List<String> {
        val all = root(path).getElementsByTagName("*")
        val elements = listOf(root(path)) + (0 until all.length).map { all.item(it) as Element }
        return elements.flatMap { e ->
            if (e.tagName == "include") ids(e.getAttribute("layout").removePrefix("@"))
            else listOfNotNull(e.getAttribute("android:id").removePrefix("@+id/").takeIf { it.isNotEmpty() })
        }
    }

    @Test fun everyWindowLayoutHasTheContentOnce() {
        val wanted = listOf("drawer_layout", "appBar", "collapsingToolbar", "toolbar", "appbar_switcher_slot", "main", "nav_view")
        for (path in listOf("layout/activity_newmain_paid", "layout-sw720dp/activity_newmain_paid")) {
            assertEquals(path, wanted, ids(path))
        }
    }
}
