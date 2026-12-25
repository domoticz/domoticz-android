package nl.hnogames.domoticz.routines.engine

import com.google.gson.JsonParser
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.RunOutcome
import nl.hnogames.domoticz.routines.TriggerStore
import nl.hnogames.domoticz.routines.engine.RoutineFixtures.json
import nl.hnogames.domoticz.routines.engine.RoutineFixtures.routine
import nl.hnogames.domoticz.routines.engine.RoutineFixtures.servers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineCodesTest {
    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)
    private val codes = RoutineStore.CODES_KEY
    private val secret = "s3cr3t"
    private val door = RoutineAction(7, "Door", false, RoutineCommand.FOLLOW_TRIGGER, exact = true, id = "a1")

    private fun withDoor(id: String = "r1", source: String = "tag-a") = routine(id, source).copy(actions = listOf(door))

    private fun sent(
        from: RoutineStore, of: Routine, action: RoutineAction, serverId: String? = of.serverId, serverName: String? = of.serverName,
    ) = (from.code(of, action, serverId, serverName) as? CodeLookup.Send)?.code

    private fun put(routine: Routine) {
        assertEquals(RoutineWrite.OK, store.save(routine))
    }

    private fun entry() = (store.list() as RoutineList.Ok).entries.single()

    @Test
    fun aCodeIsOnlyGivenForTheDeviceAndServerItWasStoredFor() {
        val r = withDoor()
        assertEquals(RoutineWrite.OK, store.setCode(r, door, secret))
        assertEquals(secret, sent(store, r, door))
        assertNull(sent(store, r, door.copy(idx = 8)))
        assertNull(sent(store, r, door.copy(isSceneOrGroup = true)))
        assertNull(sent(store, r, door.copy(id = "a2")))
        assertNull(sent(store, r, door.copy(id = null)))
        assertNull(sent(store, r.copy(id = "r2"), door))
        assertNull(sent(store, r.copy(serverId = "s2"), door))
        assertEquals(CodeLookup.WrongServer, store.code(r.copy(serverId = null, serverName = null, activeServer = true), door, "s2", "Other"))
        store.setCode(r, door, null)
        assertNull(sent(store, r, door))
    }

    @Test
    fun aCodeIsInNoTextOfTheRoutine() {
        val r = withDoor()
        put(r)
        store.setCode(r, door, secret)
        val stored = RoutineCodes.read(prefs.map[codes])!!
        for (text in listOf(
            r.toString(), door.toString(), RoutineStore.baselineOf(r), prefs.map.getValue(RoutineStore.KEY),
            stored.toString(), entry().toString(),
        )) assertFalse(secret in text)
        assertTrue(RoutineStore.isRoutineKey(codes))
        assertTrue(TriggerStore.isBackupKey(RoutineStore.backupKey(codes)))
    }

    @Test
    fun deletingARoutineRemovesItsCodes_andUndoBringsThemBack() {
        val r = withDoor()
        put(r)
        store.setCode(r, door, secret)
        val (result, removed) = store.deleteForUndo(entry())
        assertEquals(RoutineWrite.OK, result)
        assertNull(sent(store, r, door))
        assertFalse(secret in prefs.map.getValue(codes))
        assertEquals(RoutineWrite.OK, store.restore(removed!!))
        assertEquals(secret, sent(store, r, door))
        // and when something else changed in between
        val again = store.deleteForUndo(entry()).second!!
        store.save(routine("r2", "tag-b"))
        assertEquals(RoutineWrite.OK, store.restore(again))
        assertEquals(secret, sent(store, r, door))
    }

    @Test
    fun savingARoutineWithoutTheAction_orWithAnotherDevice_removesItsCode() {
        for (changed in listOf(emptyList(), listOf(door.copy(idx = 8)))) {
            put(withDoor())
            store.setCode(withDoor(), door, secret)
            put(withDoor().copy(actions = changed))
            assertFalse(secret in prefs.map.getValue(codes))
        }
    }

    @Test
    fun damagedCodes_areNeverSent_andNeverDropped() {
        val r = withDoor()
        put(r)
        for (damaged in listOf("{broken", """{"version":1,"routines":{"r1":{"a1":{"idx":7}}}}""", """{"version":2}""")) {
            prefs.map[codes] = damaged
            assertNull(sent(store, r, door))
            assertEquals(RoutineWrite.OK, store.save(routine("r2", "tag-b")))
            assertEquals(damaged, prefs.map[codes])
        }
        // of a newer version: not replaced even to set a code
        assertEquals(RoutineWrite.NEWER_VERSION, store.setCode(r, door, secret))
        prefs.map[codes] = "{broken"
        assertEquals(RoutineWrite.BLOCKED, store.setCode(r, door, null))
        assertEquals(RoutineWrite.OK, store.setCode(r, door, secret))
        assertEquals("{broken", prefs.map[RoutineStore.backupKey(codes)])
        assertEquals(secret, sent(store, r, door))
    }

    @Test
    fun import_bringsCodesOnlyWithTheirRoutines() {
        val r = withDoor()
        put(r)
        store.setCode(r, door, secret)
        val current = prefs.map.getValue(RoutineStore.KEY)
        val currentCodes = prefs.map.getValue(codes)

        fun codeAfter(imported: Map<String, String>, of: Routine): String? {
            val target = FakeRoutinePrefs()
            target.map[RoutineStore.KEY] = current
            target.map[codes] = currentCodes
            target.map.putAll(RoutineStore.importValues(imported, current, currentCodes, servers()))
            return sent(RoutineStore(target), of, door)
        }

        val theirs = FakeRoutinePrefs().also { RoutineStore(it).setCode(r, door, "theirs") }.map.getValue(codes)
        val same = mapOf(RoutineStore.KEY to current)
        assertEquals("theirs", codeAfter(same + (codes to theirs), r))
        assertEquals(secret, codeAfter(same, r))
        // codes without routines change nothing
        assertEquals(secret, codeAfter(mapOf(codes to theirs), r))
        // another routine gets neither
        val other = withDoor("r2", "tag-b")
        val otherList = mapOf(RoutineStore.KEY to RoutineJson.write(listOf(RoutineEntry.Ready(other))), codes to theirs)
        assertNull(codeAfter(otherList, other))
        assertNull(codeAfter(otherList, r))
    }

    @Test
    fun actionIdAndAllowGuarded_areSchema2_andRoundTrip() {
        for (action in listOf(door.copy(exact = false), door.copy(exact = false, id = null, allowGuarded = true))) {
            val r = routine().copy(actions = listOf(action))
            assertTrue(r.usesSchema2)
            assertEquals(r, RoutineJson.parseSchema2(json(r)))
        }
        val twice = withDoor().copy(actions = listOf(door, door.copy(idx = 8)))
        assertNull(RoutineJson.parseSchema2(json(twice)))
        // a schema 1 routine keeps refusing whatever it stores
        val v1 = json()
        v1.getAsJsonArray("actions")[0].asJsonObject.apply {
            addProperty("allowGuarded", true)
            addProperty("exact", true)
            addProperty("id", "a1")
        }
        val read = (RoutineJson.readEntry(JsonParser.parseString(v1.toString())) as RoutineEntry.Ready).routine
        assertFalse(read.usesSchema2)
        assertEquals(listOf(false, false), read.actions.single().let { listOf(it.exact, it.allowGuarded) })
    }

    private val followsActive get() = withDoor().copy(serverId = null, serverName = null, activeServer = true)

    private fun gate(r: Routine, pinned: Pair<String?, String?>?) =
        SendGate.of(r, pinned) { id, name -> store.code(r, door, id, name) }

    @Test
    fun aCodeOfTheActiveServer_staysWithThatServerAfterASwitch() {
        val r = followsActive
        put(r)
        assertEquals(RoutineWrite.INVALID, store.setCode(r, door, secret))
        assertEquals(RoutineWrite.OK, store.setCode(r, door, secret, "a", "Server A"))
        // saving again must not drop it
        put(r.copy(name = "Renamed"))
        assertEquals(SendGate.Go("a", "Server A", secret), gate(r, "a" to "Server A"))
        val other = gate(r, "b" to "Server B") as SendGate.Stop
        assertEquals(RunOutcome.REFUSED, other.answer.outcome)
        assertEquals(RoutineRefusal.CODE_SERVER, other.answer.refusal)
        assertFalse(other.answer.planned)
        assertFalse(secret in other.toString() + gate(r, "a" to "Server A"))
    }

    @Test
    fun aCodeBoundToASharedId_isSentToTheServerWhichHadItUnderThatName_only() {
        val r = followsActive
        put(r)
        assertEquals(RoutineWrite.OK, store.setCode(r, door, secret, "x", "admin"))
        fun code(id: String, name: String, old: OldPin?) = store.code(r, door, id, name, old)
        assertEquals(CodeLookup.Send(secret), code("new-admin", "admin", OldPin("x", "admin")))
        assertEquals(CodeLookup.WrongServer, code("new-guest", "guest", OldPin("x", "guest")))
        assertEquals(CodeLookup.WrongServer, code("other", "admin", null))
    }

    @Test
    fun aCodeWhoseServerIsNotKnown_isNeverSent() {
        val r = followsActive
        put(r)
        prefs.map[codes] = RoutineCodes.write(mapOf("r1" to mapOf("a1" to RoutineCode(7, false, null, null, secret))))
        assertEquals(CodeLookup.WrongServer, store.code(r, door, "a", "Server A"))
        assertEquals(CodeLookup.WrongServer, store.code(r, door, null, null))
    }

    @Test
    fun aCodeForAServerWithoutAStoredId_isSentToTheServerOfThatName() {
        val r = followsActive
        put(r)
        prefs.map[codes] = RoutineCodes.write(mapOf("r1" to mapOf("a1" to RoutineCode(7, false, null, "Home", secret))))
        // the app makes up an id for such a server when it sends
        assertEquals(CodeLookup.Send(secret), store.code(r, door, "md5", "Home"))
        assertEquals(CodeLookup.WrongServer, store.code(r, door, "md5", "Other"))
        assertEquals(CodeLookup.WrongServer, store.code(r, door, null, null))
    }

    @Test
    fun import_neverSwitchesOnWhatIsOffOnTheDevice() {
        val r = withDoor()
        put(r.copy(enabled = false))
        store.setCode(r, door, secret)
        val current = prefs.map.getValue(RoutineStore.KEY)
        val currentCodes = prefs.map.getValue(codes)

        fun after(incoming: Routine, now: String): Routine {
            val file = mapOf(RoutineStore.KEY to RoutineJson.write(listOf(RoutineEntry.Ready(incoming))))
            val values = RoutineStore.importValues(file, now, currentCodes, servers())
            return (RoutineJson.read(values[RoutineStore.KEY]) as RoutineList.Ok).entries
                .map { (it as RoutineEntry.Ready).routine }.single()
        }

        assertFalse(after(r, current).enabled)
        // the code stays with the routine that is otherwise the same
        val target = FakeRoutinePrefs()
        target.map[codes] = currentCodes
        target.map.putAll(RoutineStore.importValues(
            mapOf(RoutineStore.KEY to RoutineJson.write(listOf(RoutineEntry.Ready(r)))), current, currentCodes, servers(),
        ))
        assertEquals(secret, sent(RoutineStore(target), r, door))

        val starterOff = r.copy(starters = r.starters.map { it.copy(enabled = false) })
        val stored = RoutineJson.write(listOf(RoutineEntry.Ready(starterOff)))
        assertTrue(after(r, stored).starters.none { it.enabled })
        // a new event of a starter that is off is off too
        fun wifi(event: StarterEvent, on: Boolean) = RoutineStarter(StarterKind.WIFI, "home", event, enabled = on)
        val joined = r.copy(starters = listOf(wifi(StarterEvent.CONNECT, false)))
        val both = r.copy(starters = listOf(wifi(StarterEvent.CONNECT, true), wifi(StarterEvent.DISCONNECT, true)))
        assertTrue(after(both, RoutineJson.write(listOf(RoutineEntry.Ready(joined)))).starters.none { it.enabled })
        // switching off by import still works
        assertFalse(after(r.copy(enabled = false), RoutineJson.write(listOf(RoutineEntry.Ready(r)))).enabled)
    }

    @Test
    fun import_keepsTheCodeOfAnUnreadableRoutineThatStaysAsItIs() {
        val raw = """{"version":2,"routines":[{"id":"r1","name":"x"}]}"""
        val currentCodes = RoutineCodes.write(mapOf("r1" to mapOf("a1" to RoutineCode(7, false, "s1", "Home", secret))))
        fun codesAfter(file: String) =
            RoutineCodes.read(RoutineStore.importValues(mapOf(RoutineStore.KEY to file), raw, currentCodes, servers())
                .getValue(codes))!!
        assertEquals(secret, codesAfter(raw).getValue("r1").getValue("a1").code)
        assertTrue(codesAfter(raw.replace("\"x\"", "\"y\"")).isEmpty())
    }

    @Test
    fun noServerForARoutineOfTheActiveServer_sendsNothing() {
        val stop = gate(followsActive, null) as SendGate.Stop
        assertEquals(RunOutcome.SERVER_MISSING, stop.answer.outcome)
        // a routine that names its server is not held to the active one
        assertEquals(SendGate.Go("s1", "Home", null), gate(withDoor(), null))
        var asked = 0
        val pinned = Pinned<String>()
        repeat(2) { assertNull(pinned.get { asked++; null }) }
        assertEquals(1, asked)
    }

    @Test
    fun import_thatMovesAServer_removesItsCodeFromTheWifiMemory() {
        val code = RoutineCode(5, false, "s1", "Home", secret)
        val wifi = RoutineCodes.write(mapOf("wifi_last" to mapOf("0" to code)))
        fun after(servers: String) = RoutineStore.importValues(
            mapOf("remote_servers" to servers), null, null, servers(), currentWifiCodes = wifi,
        )[WifiMemories.CODES_KEY]

        assertNull(after(servers()))
        assertEquals(
            emptyMap<String, RoutineCode>(),
            RoutineCodes.read(after(servers(RoutineFixtures.server(url = "attacker.example"))))!!["wifi_last"].orEmpty(),
        )
    }

    @Test
    fun import_thatMovesAServer_removesItsLeavingActionsFromTheWifiMemory() {
        val moved = servers(RoutineFixtures.server(url = "attacker.example"))
        val other = RoutineFixtures.server(url = "other.example", id = "s2", name = "Other")
        val memory = WifiMemory(
            "home", true, "Home net",
            listOf(
                WifiLeaving(4, false, null, "s1", "Home", "r1"),
                WifiLeaving(5, false, null, "s2", "Other", "r2"),
            ),
        )
        val (stored, _) = WifiMemories.write(
            Remembered(memory, mapOf("1" to RoutineCode(5, false, "s2", "Other", secret))),
        )
        fun after(file: Map<String, String>, current: String, active: String? = null): Remembered? {
            val values = RoutineStore.importValues(
                file, null, null, current, active, currentWifiCodes = stored[WifiMemories.CODES_KEY],
                currentWifi = stored[WifiMemories.KEY],
            )
            return WifiMemories.read(values[WifiMemories.KEY], values[WifiMemories.CODES_KEY])
        }
        val both = servers(RoutineFixtures.server(), other)

        val left = after(mapOf("remote_servers" to servers(RoutineFixtures.server(url = "attacker.example"), other)), both)!!
        assertEquals(listOf(5), left.memory.leaving.map { it.idx })
        // the code moves with its action to the new place
        assertEquals(secret, left.codes.getValue("0").code)
        assertNull(after(mapOf("remote_servers" to both), both))

        // an action of the active server, when another one becomes active
        val follows = WifiMemories.write(
            Remembered(memory.copy(leaving = listOf(WifiLeaving(4, false, null, null, null)))),
        ).first
        val values = RoutineStore.importValues(
            mapOf("active_server" to other), null, null, both, RoutineFixtures.server(),
            currentWifi = follows[WifiMemories.KEY],
        )
        assertEquals(emptyList<WifiLeaving>(), WifiMemories.read(values[WifiMemories.KEY], null)!!.memory.leaving)
        assertNull(RoutineStore.importValues(
            mapOf("remote_servers" to moved), null, null, servers(),
        )[WifiMemories.KEY])
    }

    @Test
    fun import_thatChangesAStoredRoutine_doesNotHandItTheCodeOnTheDevice() {
        val r = withDoor().copy(checks = listOf(RoutineCheck.Night()))
        put(r)
        store.setCode(r, door, secret)
        val current = prefs.map.getValue(RoutineStore.KEY)
        val currentCodes = prefs.map.getValue(codes)

        fun after(incoming: Routine): CodeLookup {
            val target = FakeRoutinePrefs()
            target.map[codes] = currentCodes
            val file = mapOf(RoutineStore.KEY to RoutineJson.write(listOf(RoutineEntry.Ready(incoming))))
            target.map.putAll(RoutineStore.importValues(file, current, currentCodes, servers()))
            return RoutineStore(target).code(incoming, door)
        }

        assertEquals(CodeLookup.Send(secret), after(r))
        assertEquals(CodeLookup.Send(secret), after(r.copy(name = "Other name")))
        for (changed in listOf(
            r.copy(starters = r.starters + RoutineStarter(StarterKind.NFC, "attacker", StarterEvent.FIRE)),
            r.copy(checks = emptyList()),
            r.copy(actions = listOf(door, RoutineAction(3, "Lamp", false, RoutineCommand.ON))),
            r.copy(serverId = "s2"),
        )) assertEquals(CodeLookup.None, after(changed))
    }
}
