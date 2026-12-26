package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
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
        starters = listOf(StarterEvent.CONNECT, StarterEvent.DISCONNECT)
            .map { RoutineStarter(StarterKind.WIFI, "home", it, name = "Home net") },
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

    @Test fun leavingANetworkSendsTheCodeOfTheSharedIdTheActiveServerHadBefore() {
        val events = RoutineEvents { _, _, _, _ -> }
        stored(home.copy(serverId = null, serverName = null, activeServer = true))
        prefs.map[RoutineStore.CODES_KEY] =
            RoutineCodes.write(mapOf("r1" to mapOf("a1" to RoutineCode(5, false, "x", "admin", "1234"))))
        events.wifi(store, "home", "new-admin", "admin", false, OldPin("x", "admin"))
        stored()
        val left = events.wifi(store, "away", "new-admin", "admin", false, OldPin("x", "admin"))
        assertEquals(
            listOf(WifiSend(5, false, null, "new-admin", "admin", "1234")),
            (left.update as WifiUpdate.Changed).change.off,
        )
    }

    @Test fun aMemoryThatCannotBeStoredStartsNothing() {
        stored(home)
        prefs.fail = true
        val update = store.changeWifi("home", "s1", "Home")
        assertEquals(null to null, WifiStep.of(update, "home", true))
    }

    @Test fun routinesThatCannotBeReadOnlyTellOfTheJoin() {
        assertEquals(
            null to WifiStep("home", StarterEvent.CONNECT, true),
            WifiStep.of(WifiUpdate.Unreadable, "home", true),
        )
    }

    @Test fun aStoredChangeStartsLeavingAndJoiningWithOneAnnouncement() {
        val change = WifiChange("a", "b", emptyList(), true, null)
        assertEquals(
            WifiStep("a", StarterEvent.DISCONNECT, false) to WifiStep("b", StarterEvent.CONNECT, true),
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

    /** A renewal: the memory is forgotten and the starters are noted, then the first look at the network. */
    @Test fun aRenewalStartsNothingByItselfAndTheNextChangeDoes() {
        stored(home)
        store.changeWifi("home", "s1", "Home")
        store.forgetWifi()
        store.arm(store.activeStarters { true }, "home")

        val back = change("home")
        assertEquals(emptyList<WifiSend>(), back.off)
        assertEquals(null, back.leave)
        assertTrue(home.id in back.skipJoin)

        change("away")
        assertFalse(home.id in change("home").skipJoin)
    }
}
