package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineFiringTest {
    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)
    private val lamp = RoutineAction(5, "Lamp", false, RoutineCommand.FOLLOW_TRIGGER, exact = true, id = "a1")

    private val home = RoutineFixtures.routine("r1").copy(
        triggers = listOf(TriggerEvent.CONNECT, TriggerEvent.DISCONNECT)
            .map { RoutineTrigger(TriggerKind.WIFI, "home", it, name = "Home net") },
        actions = listOf(lamp),
    )

    private fun stored(vararg routines: Routine) {
        prefs.map[RoutineStore.KEY] = RoutineJson.write(routines.map { RoutineEntry.Ready(it) })
    }

    @Test fun exactlyOneWayRuns() {
        for (own in listOf(false, true)) {
            val ran = mutableListOf<String>()
            FiringPath.run(own, { ran += "routines" }, { ran += "lists" })
            assertEquals(listOf(if (own) "routines" else "lists"), ran)
        }
    }

    @Test fun aScannedCode() {
        assertEquals(QrOutcome.STARTED, QrOutcome.of(started = true, knownButOff = false, unreadable = true))
        assertEquals(QrOutcome.OFF, QrOutcome.of(started = false, knownButOff = true, unreadable = false))
        assertEquals(QrOutcome.UNREADABLE, QrOutcome.of(started = false, knownButOff = false, unreadable = true))
        assertEquals(QrOutcome.UNKNOWN, QrOutcome.of(started = false, knownButOff = false, unreadable = false))
    }

    @Test fun theWifiMemoryIsStoredBeforeAnythingIsSent() {
        stored(home)
        val joined = store.changeWifi("home", "s1", "Home")!!
        assertEquals("home", joined.join)
        assertTrue(WifiMemories.KEY in prefs.map)
        stored(home.copy(enabled = false))
        val left = store.changeWifi("elsewhere", "s1", "Home")!!
        assertEquals(1, left.off.size)
        // forgotten already, so it cannot be sent twice
        assertNull(prefs.map[WifiMemories.KEY])
        assertEquals("Home net", left.noticeName(emptyList(), emptyList()))
    }

    @Test fun nothingIsSentWhenTheMemoryCannotBeStored() {
        stored(home)
        store.changeWifi("home", "s1", "Home")
        stored(home.copy(enabled = false))
        prefs.fail = true
        assertNull(store.changeWifi("elsewhere", "s1", "Home"))
        assertTrue(WifiMemories.KEY in prefs.map)
    }

    @Test fun routinesThatCannotBeReadSendNothingAndKeepTheMemory() {
        stored(home)
        store.changeWifi("home", "s1", "Home")
        prefs.map[RoutineStore.KEY] = "broken{"
        assertNull(store.changeWifi("elsewhere", "s1", "Home"))
        assertTrue(WifiMemories.KEY in prefs.map)
    }
}
