package nl.hnogames.domoticz.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    private val bar = listOf("connection_bar", "connection_title", "connection_time", "connection_retry", "connection_progress")
    private val content = listOf("appBar", "collapsingToolbar", "toolbar", "appbar_switcher_slot") + bar + "main"

    @Test fun thePhoneLayoutKeepsTheDrawer() {
        assertEquals(listOf("drawer_layout") + content + "nav_view", ids("layout/activity_newmain_paid"))
    }

    @Test fun theWideLayoutHasThePaneNextToTheContent() {
        val wide = ids("layout-w600dp-h480dp/activity_newmain_paid")
        // the content first: it gets the window insets before the pane
        assertEquals(content, wide.take(content.size))
        for (id in listOf("nav_pane", "nav_status_strip", "nav_pane_body", "nav_toggle", "nav_rail", "nav_view")) {
            assertEquals(id, 1, wide.count { it == id })
        }
        assertTrue("drawer_layout" !in wide)
    }

    @Test fun theWideContentHasAnIdSoTheAppBarStateIsSaved() {
        val include = root("layout-w600dp-h480dp/activity_newmain_paid").getElementsByTagName("include").item(0) as Element
        assertEquals("@layout/main_content", include.getAttribute("layout"))
        assertEquals("@+id/coordinator_layout", include.getAttribute("android:id"))
    }

    @Test fun noOtherVariantWinsOverTheWideOne() {
        val variants = File("src/main/res").listFiles()!!
            .filter { it.name.startsWith("layout") && File(it, "activity_newmain_paid.xml").exists() }
            .map { it.name }
        assertEquals(listOf("layout", "layout-w600dp-h480dp"), variants.sorted())
    }
}
