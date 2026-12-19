package nl.hnogames.domoticz.triggers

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
}
