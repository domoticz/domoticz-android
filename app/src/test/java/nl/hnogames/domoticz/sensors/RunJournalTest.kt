package nl.hnogames.domoticz.sensors

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunJournalTest {
    private var stored: String? = null
    private val journal = RunJournal(object : SensorPrefs {
        override fun get(key: String) = stored
        override fun put(key: String, value: String): Boolean {
            stored = value
            return true
        }
    })
    private val phone = RunPhone(10, doze = true, unrestricted = false)

    private fun start(at: Long = 1) = journal.start(at, RunTrigger.PERIODIC, false, phone)

    @Test
    fun thatSomeWereHeldBackIsKept() {
        var stored: String? = null
        val journal = RunJournal(object : SensorPrefs {
            override fun get(key: String) = stored
            override fun put(key: String, value: String): Boolean {
                stored = value
                return true
            }
        })
        val id = journal.start(1, RunTrigger.PERIODIC, false, RunPhone(null, false, false))
        journal.end(id, RunEnd(SensorResult.OK.name, partHeld = true))
        assertEquals(true, journal.runs().single().end!!.partHeld)
    }

    @Test
    fun aRunIsKeptWithHowItEnded() {
        val id = journal.start(5, RunTrigger.RETRY, true, phone)
        val end = RunEnd(SensorResult.OK.name, due = 4, sent = 3, millis = 200, stop = 2)
        journal.end(id, end)
        assertEquals(listOf(RunEntry(id, 5, RunTrigger.RETRY, true, phone, end)), journal.runs())
        assertEquals(1, journal.runs().single().end?.left)
    }

    @Test
    fun aRunWithoutAnEndStays() {
        start()
        val second = start(2)
        journal.end(second, RunEnd(RunEnd.NOTHING_NEW))
        assertNull(journal.runs()[0].end)
        assertEquals(RunEnd.NOTHING_NEW, journal.runs()[1].end?.result)
    }

    @Test
    fun onlyTheLastRunsAreKept() {
        repeat(RunJournal.SIZE + 5) { start(it.toLong()) }
        assertEquals(RunJournal.SIZE, journal.runs().size)
        assertEquals(5L, journal.runs().first().at)
        assertEquals(RunJournal.SIZE + 5L, journal.runs().last().id)
    }

    @Test
    fun damagedDataIsStartedOver() {
        for (damaged in listOf("no json", "{}", "[1, {}, {\"id\": 1, \"trigger\": \"NEW\"}]")) {
            stored = damaged
            assertTrue(journal.runs().isEmpty())
            start()
            assertEquals(1, journal.runs().size)
        }
    }

    @Test
    fun onlyTheseFieldsAreStored() {
        journal.end(start(), RunEnd(RunEnd.ERROR, stop = 1))
        val entry = JSONArray(stored).getJSONObject(0)
        assertEquals(
            setOf("id", "at", "trigger", "paused", "doze", "unrestricted", "bucket", "result", "due", "sent", "millis", "stop"),
            entry.keys().asSequence().toSet(),
        )
    }

    @Test
    fun theTriggerFollowsFromTheRequest() {
        assertEquals(RunTrigger.PERIODIC, RunTrigger.of(faster = false, retry = false, soon = false, force = null))
        assertEquals(RunTrigger.CHANGE, RunTrigger.of(faster = false, retry = false, soon = false, force = false))
        assertEquals(RunTrigger.SEND_NOW, RunTrigger.of(faster = false, retry = false, soon = false, force = true))
        assertEquals(RunTrigger.CHARGING, RunTrigger.of(faster = true, retry = false, soon = false, force = null))
        assertEquals(RunTrigger.RETRY, RunTrigger.of(faster = false, retry = true, soon = false, force = null))
        assertEquals(RunTrigger.SOON, RunTrigger.of(faster = false, retry = false, soon = true, force = null))
    }
}
