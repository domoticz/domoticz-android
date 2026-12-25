package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.TriggerMigration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiMemoryTest {
    private val lamp = RoutineAction(5, "Lamp", false, RoutineCommand.FOLLOW_TRIGGER, exact = true, id = "a1")

    /** As converted from an old trigger: on at joining, off at leaving. */
    private fun wifi(
        id: String = "r1", ssid: String = "home", enabled: Boolean = true, action: RoutineAction = lamp,
    ) = RoutineFixtures.routine(id).copy(
        starters = listOf(StarterEvent.CONNECT, StarterEvent.DISCONNECT)
            .map { RoutineStarter(StarterKind.WIFI, ssid, it, name = "Home net") },
        actions = listOf(action),
        enabled = enabled,
    )

    private fun change(
        routines: List<Routine>, ssid: String, last: Remembered?, codes: RoutineCodeMap = emptyMap(),
        activeId: String = "s1", activeName: String = "Home",
    ) = WifiMemories.change(routines, codes, ssid, last, activeId, activeName)

    private fun joined(routine: Routine = wifi(), codes: RoutineCodeMap = emptyMap()) =
        change(listOf(routine), "home", null, codes).next!!

    private val lampOff = WifiSend(5, false, null, "s1", "Home", "")

    @Test fun aCodeBoundToASharedIdIsSentToTheServerWhichHadItUnderThatName_only() {
        val follows = wifi().copy(serverId = null, serverName = null, activeServer = true)
        val last = joined(follows, mapOf("r1" to mapOf("a1" to RoutineCode(5, false, "x", "admin", "1234"))))
        fun off(id: String, name: String, old: OldPin?) =
            WifiMemories.change(emptyList(), emptyMap(), "x", last, id, name, old).off
        assertEquals(
            listOf(WifiSend(5, false, null, "new-admin", "admin", "1234")),
            off("new-admin", "admin", OldPin("x", "admin")),
        )
        assertEquals(emptyList<WifiSend>(), off("new-guest", "guest", OldPin("x", "guest")))
        assertEquals(emptyList<WifiSend>(), off("other", "admin", null))
    }

    @Test fun joiningRemembers_andRejoiningDoesNothing() {
        val first = change(listOf(wifi()), "home", null)
        assertEquals("home", first.join)
        assertNull(first.leave)
        assertTrue(first.stores)
        val again = change(listOf(wifi()), "home", first.next)
        assertEquals(WifiChange(null, null, emptyList(), false, null), again)
    }

    @Test fun leavingWithTheRoutineOnIsLeftToTheRoutine() {
        val change = change(listOf(wifi()), "elsewhere", joined())
        assertEquals("home", change.leave)
        assertEquals(emptyList<WifiSend>(), change.off)
        assertTrue(change.stores)
        assertNull(change.next)
    }

    /** The check decides then; it may not be passed by. */
    @Test fun aRoutineWithChecksCoversTheAction_andIsNeverRememberedItself() {
        val checked = wifi().copy(checks = listOf(RoutineCheck.Night()))
        assertEquals(emptyList<WifiLeaving>(), joined(checked).memory.leaving)
        assertEquals(emptyList<WifiSend>(), change(listOf(checked), "x", joined()).off)
    }

    @Test fun aDeletedRoutineSwitchesOffOnce() {
        val first = change(emptyList(), "x", joined())
        assertEquals(listOf(lampOff), first.off)
        assertEquals("home", first.leave)
        assertNull(first.next)
        // the memory is written before anything is sent, so the next change has nothing left
        assertEquals(emptyList<WifiSend>(), change(emptyList(), "y", first.next).off)
    }

    @Test fun aSwitchedOffRoutineSwitchesOffOnce() {
        val off = change(listOf(wifi(enabled = false)), "x", joined())
        assertEquals(listOf(lampOff), off.off)
        assertNull(off.next)
    }

    @Test fun movingSwitchesThePreviousOffWhenTheNewOneIsOff() {
        val work = wifi("r2", "work", enabled = false, action = lamp.copy(idx = 9))
        val change = change(listOf(work), "work", joined())
        assertEquals("home" to null, change.leave to change.join)
        assertEquals(listOf(lampOff), change.off)
        assertTrue(change.stores)
        assertNull(change.next)
    }

    @Test fun onlyConvertedActionsThatFollowAreRemembered() {
        for (action in listOf(lamp.copy(exact = false), lamp.copy(command = RoutineCommand.ON), lamp.copy(unconfirmed = true))) {
            assertEquals(emptyList<WifiLeaving>(), joined(wifi(action = action)).memory.leaving)
        }
    }

    @Test fun aCodeStaysWithItsServer() {
        val codes = mapOf("r1" to mapOf("a1" to RoutineCode(5, false, "s1", "Home", "1234")))
        val last = joined(codes = codes)
        val (values, removed) = WifiMemories.write(last)
        assertFalse("1234" in values.getValue(WifiMemories.KEY))
        assertEquals(emptySet<String>(), removed)
        val read = WifiMemories.read(values[WifiMemories.KEY], values[WifiMemories.CODES_KEY])
        assertEquals(last, read)
        assertEquals(listOf(lampOff.copy(password = "1234")), change(emptyList(), "x", read).off)

        val follows = last.copy(
            memory = last.memory.copy(leaving = last.memory.leaving.map { it.copy(serverId = null, serverName = null) }),
        )
        // the server is named for the send, so a switch in between cannot redirect the code
        assertEquals(listOf(lampOff.copy(password = "1234")), change(emptyList(), "x", follows).off)
        assertEquals(
            emptyList<WifiSend>(),
            change(emptyList(), "x", follows, activeId = "s2", activeName = "Other").off,
        )
    }

    @Test fun onlyARoutineForTheSameServerCoversTheAction() {
        val last = joined()
        // another routine that starts on leaving, with the same switch
        fun leaver(id: String?, name: String?, active: Boolean = false) =
            wifi("r2").copy(serverId = id, serverName = name, activeServer = active)

        assertEquals(listOf(lampOff), change(listOf(leaver("s2", "Other")), "x", last).off)
        for (same in listOf(leaver("s1", "Renamed"), leaver("s9", "Home"), leaver(null, null, active = true))) {
            assertEquals(emptyList<WifiSend>(), change(listOf(same), "x", last).off)
        }
        // the active server is another one now: the routine that follows it does not cover the action for s1
        assertEquals(
            listOf(lampOff),
            change(listOf(leaver(null, null, active = true)), "x", last, activeId = "s2", activeName = "Other").off,
        )
    }

    @Test fun anEditedRoutineThatIsStillOnCounts_notWhatWasRemembered() {
        val last = joined()
        for (edited in listOf(
            wifi(action = lamp.copy(idx = 9)),
            wifi().copy(starters = wifi().starters.filter { it.event == StarterEvent.CONNECT }),
        )) {
            assertEquals(emptyList<WifiSend>(), change(listOf(edited), "x", last).off)
        }
        val (values, _) = WifiMemories.write(last)
        assertEquals("r1", WifiMemories.read(values[WifiMemories.KEY], null)!!.memory.leaving.single().routineId)
    }

    @Test fun theSameSwitchOfTwoRoutinesIsSentOnce_andByTheOneThatIsGone() {
        val both = change(listOf(wifi(), wifi("r2")), "home", null).next!!
        assertEquals(listOf(lampOff), change(emptyList(), "x", both).off)
        // r1 is on and edited, r2 is gone
        assertEquals(listOf(lampOff), change(listOf(wifi(action = lamp.copy(idx = 9))), "x", both).off)
    }

    @Test fun whatCannotBeReadIsNoMemory() {
        assertNull(WifiMemories.read(null, null))
        assertNull(WifiMemories.read("nonsense", null))
        assertNull(WifiMemories.read("""{"version":2}""", null))
        assertEquals(emptyMap<String, String>() to setOf(WifiMemories.KEY, WifiMemories.CODES_KEY), WifiMemories.write(null))
    }

    @Test fun theOldEntry() {
        val active = TriggerMigration.Server("s1", "Home")
        val raw = """{"enabled":true,"ssid":"home","name":"N","switchIdx":5,"switchPassword":"1234","value":""}"""
        val kept = (WifiMemories.fromOld(raw, { false }, active) as OldWifi.Keep).remembered
        assertEquals(listOf(WifiLeaving(5, false, null, null, null)), kept.memory.leaving)
        val owner = wifi().copy(activeServer = true)
        assertEquals("r1", WifiMemories.bind(kept, listOf(owner)).memory.leaving.single().routineId)
        assertNull(WifiMemories.bind(kept, listOf(wifi(ssid = "work"))).memory.leaving.single().routineId)
        assertEquals(RoutineCode(5, false, "s1", "Home", "1234"), kept.codes.getValue("0"))
        assertTrue(WifiMemories.needsServer(raw))
        assertEquals(
            OldWifi.Keep(Remembered(WifiMemory("home", true, "", emptyList()))),
            WifiMemories.fromOld(raw, { true }, active),
        )
        for (empty in listOf("null", "{}")) assertEquals(OldWifi.Nothing, WifiMemories.fromOld(empty, { false }, active))
        for (bad in listOf("[", "7", """{"switchIdx":"x"}""")) {
            assertEquals(OldWifi.Unreadable, WifiMemories.fromOld(bad, { false }, active))
        }
    }
}
