package nl.hnogames.domoticz.routines

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TriggerMigrationTest {
    private val server = TriggerMigration.Server("id1", "Home")

    private fun entries(raw: String) = JsonParser.parseString(raw).asJsonArray.map { it.asJsonObject }

    @Test
    fun stampsUnstampedEntries_keepingOtherFields() {
        val out = TriggerMigration.stamp("""[{"id":"a","switchIdx":4,"future":true}]""", server)!!
        val e = entries(out).single()
        assertEquals("id1", e.get("serverId").asString)
        assertEquals("Home", e.get("serverName").asString)
        assertEquals(4, e.get("switchIdx").asInt)
        assertEquals(true, e.get("future").asBoolean)
    }

    @Test
    fun onlyUnstampedEntriesAreStamped() {
        val raw = """[{"id":"a","serverId":"x","serverName":"Other"},{"id":"b"},{"id":"c","serverName":"NameOnly"}]"""
        val list = entries(TriggerMigration.stamp(raw, server)!!)
        assertEquals("Other", list[0].get("serverName").asString)
        assertEquals("x", list[0].get("serverId").asString)
        assertEquals("Home", list[1].get("serverName").asString)
        assertEquals("NameOnly", list[2].get("serverName").asString)
        assertEquals(false, list[2].has("serverId"))
    }

    @Test
    fun runningTwice_changesNothing() {
        val once = TriggerMigration.stamp("""[{"id":"a"},{"id":"b"}]""", server)!!
        assertNull(TriggerMigration.stamp(once, server))
        assertNull(TriggerMigration.stamp(once, TriggerMigration.Server("id2", "Away")))
    }

    @Test
    fun noActiveServer_changesNothing() {
        val raw = """[{"id":"a"}]"""
        assertNull(TriggerMigration.stamp(raw, null))
        assertNull(TriggerMigration.stamp(raw, TriggerMigration.Server(null, null)))
        assertNull(TriggerMigration.stamp(raw, TriggerMigration.Server("", "")))
    }

    @Test
    fun unreadableOrMissingLists_areLeftAlone() {
        for (raw in listOf(null, "null", "", "{oops", "{}")) assertNull(raw, TriggerMigration.stamp(raw, server))
        assertNull(TriggerMigration.stamp("[]", server))
    }

    @Test
    fun nextGeofenceId_isAboveEveryExistingId() {
        assertEquals(1, TriggerMigration.nextGeofenceId(emptyList()))
        assertEquals(1, TriggerMigration.nextGeofenceId(null))
        assertEquals(500001, TriggerMigration.nextGeofenceId(listOf(7, 500000, 12)))
    }

    @Test
    fun activeServerFromPrefs_takesStoredIdAndName() {
        val s = TriggerMigration.activeServerFromPrefs(
            """{"SERVER_UNIQUE_ID":"u1","SERVER_NAME":"Home","REMOTE_SERVER_URL":"x"}""",
            """[{"SERVER_NAME":"Other"}]"""
        )!!
        assertEquals("u1", s.id)
        assertEquals("Home", s.name)
    }

    @Test
    fun activeServerFromPrefs_withoutStoredId_isNameOnly_neverGenerated() {
        val s = TriggerMigration.activeServerFromPrefs("""{"SERVER_NAME":"Home"}""", null)!!
        assertNull(s.id)
        assertEquals("Home", s.name)
    }

    @Test
    fun activeServerFromPrefs_fallsBackToFirstStoredServer() {
        val list = """[{"SERVER_NAME":"First","SERVER_UNIQUE_ID":"f"},{"SERVER_NAME":"Second"}]"""
        for (active in listOf(null, "", "{oops", "[]", """{"SERVER_NAME":""}""")) {
            val s = TriggerMigration.activeServerFromPrefs(active, list)!!
            assertEquals(active, "First", s.name)
            assertEquals("f", s.id)
        }
    }

    @Test
    fun activeServerFromPrefs_nothingUsable_isNull() {
        assertNull(TriggerMigration.activeServerFromPrefs(null, null))
        assertNull(TriggerMigration.activeServerFromPrefs("", ""))
        assertNull(TriggerMigration.activeServerFromPrefs("{}", "[]"))
        assertNull(TriggerMigration.activeServerFromPrefs("{}", "{oops"))
        assertNull(TriggerMigration.activeServerFromPrefs("{}", """[{"SERVER_NAME":""}]"""))
    }

    @Test
    fun needsStamp_matchesStamp() {
        assertEquals(true, TriggerMigration.needsStamp("""[{"id":"a"}]"""))
        assertEquals(true, TriggerMigration.needsStamp("""[{"id":"a","serverName":"X"},{"id":"b"}]"""))
        assertEquals(false, TriggerMigration.needsStamp("""[{"id":"a","serverName":"X"}]"""))
        for (raw in listOf(null, "null", "", "{oops", "{}", "[]")) assertEquals(raw, false, TriggerMigration.needsStamp(raw))
    }
}
