package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private fun change(ssid: String) = (store.changeWifi(ssid, "s1", "Home") as WifiUpdate.Changed).change

    @Test fun aNewTagOpensTheEditorOnlyWhereNoLockIsAskedFor() {
        assertEquals(NewTagOffer.EDITOR, NewTagOffer.of(premium = true, startupLock = false))
        assertEquals(NewTagOffer.APP, NewTagOffer.of(premium = true, startupLock = true))
        assertEquals(NewTagOffer.NONE, NewTagOffer.of(premium = false, startupLock = false))
        assertEquals(NewTagOffer.NONE, NewTagOffer.of(premium = false, startupLock = true))
    }

    @Test fun aTagIsNewOnlyWhenNoRoutineCanHaveIt() {
        assertTrue(NewTagOffer.isNew(emptyList(), unknown = false, held = false))
        assertFalse(NewTagOffer.isNew(listOf("r1"), unknown = false, held = false))
        assertFalse(NewTagOffer.isNew(emptyList(), unknown = true, held = false))
        assertFalse(NewTagOffer.isNew(emptyList(), unknown = false, held = true))
    }

    @Test fun aMemoryThatCannotBeStoredStartsNothing() {
        stored(home)
        prefs.fail = true
        val update = store.changeWifi("home", "s1", "Home")
        assertEquals(null to null, WifiStep.of(update, "home", true))
    }

    @Test fun routinesThatCannotBeReadOnlyTellOfTheJoin() {
        assertEquals(
            null to WifiStep("home", TriggerEvent.CONNECT, true),
            WifiStep.of(WifiUpdate.Unreadable, "home", true),
        )
    }

    @Test fun aStoredChangeStartsLeavingAndJoiningWithOneAnnouncement() {
        val change = WifiChange("a", "b", emptyList(), true, null)
        assertEquals(
            WifiStep("a", TriggerEvent.DISCONNECT, false) to WifiStep("b", TriggerEvent.CONNECT, true),
            WifiStep.of(WifiUpdate.Changed(change), "b", true),
        )
    }

    @Test fun aSwitchOffDroppedForAnUnreadableRoutineIsToldOnce() {
        stored(home)
        change("home")
        prefs.map[RoutineStore.KEY] = RoutineJson.write(
            listOf(RoutineEntry.Ready(home.copy(enabled = false)))
        ).replace("\"routines\":[", "\"routines\":[{\"id\":\"x\",\"future\":true},")
        assertEquals(0, change("elsewhere").off.size)
        val repair = store.repairs().single()
        assertEquals(RepairProblem.LEAVING_NOT_SENT, repair.problem)
        assertEquals(RepairOrigin.RUN, repair.origin)
        assertNull(repair.name)
        // forgotten: it is not sent once the routine can be read again
        stored(home.copy(enabled = false))
        assertEquals(0, change("third").off.size)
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
        val joined = change("home")
        assertEquals("home", joined.join)
        assertTrue(WifiMemories.KEY in prefs.map)
        stored(home.copy(enabled = false))
        val left = change("elsewhere")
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
        assertEquals(WifiUpdate.NotStored, store.changeWifi("elsewhere", "s1", "Home"))
        assertTrue(WifiMemories.KEY in prefs.map)
    }

    @Test fun routinesThatCannotBeReadSendNothingAndKeepTheMemory() {
        stored(home)
        store.changeWifi("home", "s1", "Home")
        prefs.map[RoutineStore.KEY] = "broken{"
        assertEquals(WifiUpdate.Unreadable, store.changeWifi("elsewhere", "s1", "Home"))
        assertTrue(WifiMemories.KEY in prefs.map)
    }
}
