package nl.hnogames.domoticz.preference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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

    @Test
    fun phoneSensorsAreFoundByWhatTheySend() {
        assertTrue(SettingsSearch.matches("battery", "Phone sensors", "Send battery, connection and more to Domoticz"))
        assertTrue(SettingsSearch.matches("sensor", "Phone sensors", null))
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
