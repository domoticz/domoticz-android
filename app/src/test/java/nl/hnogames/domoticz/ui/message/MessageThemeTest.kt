package nl.hnogames.domoticz.ui.message

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Every theme of a screen styles the message bar. */
class MessageThemeTest {
    private class Style(val name: String, val parent: String, val items: Set<String>)

    private fun styles(file: File): List<Style> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            .getElementsByTagName("style")
        return (0 until nodes.length).map { nodes.item(it) as Element }.map { style ->
            val items = style.getElementsByTagName("item")
            Style(
                style.getAttribute("name"), style.getAttribute("parent"),
                (0 until items.length).map { (items.item(it) as Element).getAttribute("name") }.toSet(),
            )
        }
    }

    @Test
    fun everyThemeHasTheThreeStyles() {
        val wanted = setOf("snackbarStyle", "snackbarTextViewStyle", "snackbarButtonStyle")
        val folders = File("src/main/res").listFiles()!!.filter { it.name.startsWith("values") }
        val all = folders.flatMap { folder -> folder.listFiles()!!.flatMap { styles(it) } }
        val byName = all.groupBy { it.name }

        fun chain(style: Style): List<Style> =
            listOf(style) + (byName[style.parent]?.flatMap { chain(it) } ?: emptyList())

        val parents = all.map { it.parent }.toSet()
        // a base is no theme of a screen by itself
        val themes = all.filter { style ->
            style.name !in parents && chain(style).last().parent.let { it.startsWith("Theme.Material3") && it.endsWith(".NoActionBar") }
        }
        assertTrue(themes.map { it.name }.containsAll(listOf("AppThemeMain", "AppThemeDynamic", "AppTheme.NfcTag")))
        themes.forEach { theme ->
            assertEquals(theme.name, wanted, wanted.intersect(chain(theme).flatMap { it.items }.toSet()))
        }
    }
}
