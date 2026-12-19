package nl.hnogames.domoticz.triggers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerStampTest {
    private class Entry(override var serverId: String? = null, override var serverName: String? = null) : ServerScoped

    private val server = TriggerMigration.Server("id-1", "Home")

    @Test
    fun stampsOnlyEntriesWithoutAServer() {
        val fresh = Entry()
        val other = Entry("id-2", "Cabin")
        val nameOnly = Entry(null, "Cabin")
        assertTrue(TriggerStamp.stampUnstamped(listOf(fresh, other, nameOnly, null), server))
        assertEquals("id-1", fresh.serverId)
        assertEquals("Home", fresh.serverName)
        assertEquals("id-2", other.serverId)
        assertEquals("Cabin", other.serverName)
        assertNull(nameOnly.serverId)
        assertEquals("Cabin", nameOnly.serverName)
    }

    @Test
    fun noServerOrAllStampedChangesNothing() {
        val fresh = Entry()
        assertFalse(TriggerStamp.stampUnstamped(listOf(fresh), null))
        assertFalse(TriggerStamp.stampUnstamped(listOf(fresh), TriggerMigration.Server(null, "")))
        assertFalse(TriggerStamp.stampUnstamped(null, server))
        assertNull(fresh.serverId)
        assertFalse(TriggerStamp.stampUnstamped(listOf(Entry("a", "b")), server))
    }

    @Test
    fun serverWithOnlyANameStampsTheName() {
        val fresh = Entry()
        assertTrue(TriggerStamp.stampUnstamped(listOf(fresh), TriggerMigration.Server(null, "Home")))
        assertNull(fresh.serverId)
        assertEquals("Home", fresh.serverName)
    }
}
