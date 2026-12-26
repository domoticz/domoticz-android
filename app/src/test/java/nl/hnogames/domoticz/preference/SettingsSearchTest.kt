package nl.hnogames.domoticz.preference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class SettingsSearchTest {
    private class Row(val name: String, val summary: String? = null, val rows: List<Row>? = null)

    private val screen = Row(
        "screen", rows = listOf(
            Row("Dashboard", rows = listOf(Row("Clock"), Row("Range bars", "Shown on cards"))),
            Row("Advanced", rows = listOf(Row("Export settings"), Row("Logs"), Row("Events"))),
        )
    )

    private fun shown(query: String?): List<String> {
        val result = mutableListOf<String>()
        SettingsSearch.filter(
            screen, { it.rows }, { SettingsSearch.matches(query, it.name, it.summary) },
        ) { row, visible -> if (visible) result += row.name }
        return result
    }

    @Test
    fun aGroupFollowsItsRows() = assertEquals(listOf("Logs", "Advanced", "screen"), shown("logs"))

    @Test
    fun titleOrSummaryCounts() {
        assertEquals(listOf("Range bars", "Dashboard", "screen"), shown("range"))
        assertEquals(listOf("Range bars", "Dashboard", "screen"), shown("CARDS"))
    }

    /** As the settings screen has the row: from preferences.xml and the English strings. */
    @Test
    fun phoneSensorsAreFoundByWhatTheySend() {
        fun elements(path: String, tag: String): List<Element> {
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(File("src/main/res/$path")).getElementsByTagName(tag)
            return (0 until nodes.length).map { nodes.item(it) as Element }
        }
        val strings = elements("values/strings.xml", "string").associate { it.getAttribute("name") to it.textContent }
        val row = elements("xml/preferences.xml", "Preference")
            .single { it.getAttribute("android:key") == "sensors_settings" }
        fun text(attribute: String) = strings.getValue(row.getAttribute(attribute).removePrefix("@string/"))
        val title = text("android:title")
        val summary = text("android:summary")

        assertTrue(SettingsSearch.matches("battery", title, summary))
        assertTrue(SettingsSearch.matches("sensor", title, summary))
    }

    @Test
    fun nothingFoundShowsNothing() = assertEquals(emptyList<String>(), shown("xyz"))

    @Test
    fun anEmptySearchShowsAll() {
        assertEquals(8, shown("").size)
        assertEquals(8, shown(null).size)
    }

    @Test
    fun rowsWithoutSummaryOrTitleDoNotMatch() {
        assertFalse(SettingsSearch.matches("a", null, null))
        assertTrue(SettingsSearch.matches("", null))
    }
}
