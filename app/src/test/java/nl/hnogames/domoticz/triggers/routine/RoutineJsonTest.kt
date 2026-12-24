package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.file
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.json
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineJsonTest {
    private val full = routine().copy(
        triggers = listOf(
            RoutineTrigger(TriggerKind.NFC, "tag", TriggerEvent.FIRE),
            RoutineTrigger(TriggerKind.BEACON, "uuid|1|2", TriggerEvent.ENTER),
            RoutineTrigger(TriggerKind.WIFI, "home", TriggerEvent.DISCONNECT),
        ),
        checks = listOf(
            RoutineCheck.TimeWindow(1320, 360),
            RoutineCheck.Weekdays(setOf(1, 7)),
            RoutineCheck.Night(-30, 15),
            RoutineCheck.SensorRange(9, "Hall", "temp", -5.0, 21.5),
        ),
        actions = listOf(
            RoutineAction(1, "a", false, RoutineCommand.ON),
            RoutineAction(2, "b", true, RoutineCommand.OFF),
            RoutineAction(3, "c", false, RoutineCommand.TOGGLE),
            RoutineAction(4, "d", false, RoutineCommand.LEVEL, 40.0),
            RoutineAction(5, "e", false, RoutineCommand.SETPOINT, 19.5),
            RoutineAction(6, "f", false, RoutineCommand.SELECTOR_LEVEL, 20.0, levelName = "Away"),
            RoutineAction(7, "g", false, RoutineCommand.COLOR, 80.0, "{\"m\":3}"),
            RoutineAction(8, "h", false, RoutineCommand.FOLLOW_TRIGGER, levelName = "Home"),
        ),
    )

    private fun entries(raw: String) = (RoutineJson.read(raw) as RoutineList.Ok).entries

    private fun entry(o: JsonObject) = RoutineJson.readEntry(o)

    private fun problem(o: JsonObject) = (entry(o) as RoutineEntry.Blocked).problem

    private fun JsonObject.first(key: String) = getAsJsonArray(key)[0].asJsonObject

    private fun JsonObject.withCheck(check: String) = apply { getAsJsonArray("checks").add(JsonParser.parseString(check)) }

    @Test
    fun roundTrip_keepsEverything() {
        val written = RoutineJson.write(listOf(RoutineEntry.Ready(full)))
        assertEquals(full, (entries(written).single() as RoutineEntry.Ready).routine)
        assertEquals(written, RoutineJson.write(entries(written)))
    }

    @Test
    fun noPasswordIsEverStored() {
        assertFalse(RoutineJson.write(listOf(RoutineEntry.Ready(full))).contains("password", ignoreCase = true))
        for (cls in listOf(Routine::class.java, RoutineAction::class.java, RoutineTrigger::class.java))
            assertTrue(cls.declaredFields.none { it.name.contains("pass", ignoreCase = true) })
    }

    @Test
    fun aSelectorLevelNeedsItsName() {
        fun selector() = json().apply { first("actions").apply { addProperty("command", "SELECTOR_LEVEL"); addProperty("value", 10) } }
        assertEquals(RoutineProblem.DAMAGED, problem(selector()))
        val named = entry(selector().apply { first("actions").addProperty("levelName", "Low") }) as RoutineEntry.Ready
        assertEquals("Low", named.routine.actions.single().levelName)
        assertEquals(RoutineProblem.DAMAGED, problem(selector().apply { first("actions").addProperty("levelName", "") }))
    }

    @Test
    fun sensorMaxAge_defaultsToTwoHours() {
        val o = json().withCheck("""{"type":"sensor","idx":1,"name":"","field":"temp","min":1}""")
        val check = (entry(o) as RoutineEntry.Ready).routine.checks.single() as RoutineCheck.SensorRange
        assertEquals(7200, check.maxAgeSeconds)
    }

    @Test
    fun unknownFields_surviveAtEveryLevel() {
        val o = json(full)
        o.addProperty("new1", 1)
        o.getAsJsonObject("server").addProperty("new2", 2)
        o.first("when").addProperty("new3", 3)
        for (check in o.getAsJsonArray("checks")) check.asJsonObject.addProperty("new4", 4)
        o.first("actions").addProperty("new5", 5)
        val root = JsonParser.parseString(file(o)).asJsonObject.apply { addProperty("new0", 0) }
        val read = RoutineJson.read(root.toString()) as RoutineList.Ok
        assertTrue(read.entries.single() is RoutineEntry.Ready)
        val out = JsonParser.parseString(RoutineJson.write(read.entries, read.extra))
        assertEquals(root, out)
    }

    @Test
    fun oneDamagedAmongGood_isKeptAsItWas() {
        val bad = """{"schema":1,"id":"bad","name":7,"future":[1.50]}"""
        val raw = file(json(routine("a")), bad, "5", json(routine("b")))
        val read = entries(raw)
        assertEquals(listOf(true, false, false, true), read.map { it.runnable })
        val blocked = read[1] as RoutineEntry.Blocked
        assertEquals(RoutineProblem.DAMAGED, blocked.problem)
        assertEquals("bad", blocked.id)
        assertEquals(bad, blocked.raw)
        assertEquals(raw, RoutineJson.write(read))
    }

    @Test
    fun unknownTypes_needANewerVersion_andAreNeverDropped() {
        val newCheck = json().withCheck("""{"type":"moon"}""")
        assertEquals(RoutineProblem.NEEDS_NEWER_VERSION, problem(newCheck))
        assertFalse(entry(newCheck).runnable)
        assertTrue((entry(newCheck) as RoutineEntry.Blocked).raw.contains("moon"))
        assertEquals(RoutineProblem.NEEDS_NEWER_VERSION, problem(json().apply { first("when").addProperty("kind", "SHAKE") }))
        assertEquals(RoutineProblem.NEEDS_NEWER_VERSION, problem(json().apply { first("when").addProperty("event", "HOLD") }))
        assertEquals(RoutineProblem.NEEDS_NEWER_VERSION, problem(json().apply { first("actions").addProperty("command", "BLINK") }))
    }

    @Test
    fun newerSchema_isBlocked_andItsSourcesAreNotTrustedAsComplete() {
        val blocked = entry(json().apply { addProperty("schema", 3) }) as RoutineEntry.Blocked
        assertEquals(RoutineProblem.NEEDS_NEWER_VERSION, blocked.problem)
        assertEquals(listOf(RoutineSource("NFC", "tag-a")), blocked.sources)
        assertFalse(blocked.sourcesComplete)
    }

    private fun place() = JsonObject().apply { addProperty("radius", 100) }

    private val v2 = full.copy(
        serverId = null,
        serverName = null,
        activeServer = true,
        note = "Replaced by Evening",
        triggers = listOf(
            RoutineTrigger(TriggerKind.GEOFENCE, "7", TriggerEvent.ENTER, name = "Door", data = place()),
            RoutineTrigger(TriggerKind.GEOFENCE, "7", TriggerEvent.EXIT, name = "Door", data = place()),
            RoutineTrigger(TriggerKind.NFC, "tag", TriggerEvent.FIRE, enabled = false),
        ),
        actions = listOf(RoutineAction(1, "a", false, RoutineCommand.FOLLOW_TRIGGER, exact = true)),
    )

    private fun versionOf(raw: String) = JsonParser.parseString(raw).asJsonObject.get("version").asInt

    @Test
    fun schema1_isWrittenWhileNoNewFieldIsUsed() {
        val written = RoutineJson.write(listOf(RoutineEntry.Ready(full)))
        assertEquals(1, versionOf(written))
        for (key in listOf("\"events\"", "\"exact\"", "\"note\"", "\"active\"", "\"data\"")) assertFalse(written.contains(key))
    }

    @Test
    fun anySingleNewField_needsSchema2() {
        val plain = routine()
        val trigger = plain.triggers.single()
        for (changed in listOf(
            plain.copy(note = "n"),
            plain.copy(serverId = null, serverName = null, activeServer = true),
            plain.copy(actions = emptyList()),
            plain.copy(actions = plain.actions.map { it.copy(exact = true) }),
            plain.copy(triggers = listOf(trigger.copy(name = "n"))),
            plain.copy(triggers = listOf(trigger.copy(enabled = false))),
            plain.copy(triggers = listOf(trigger.copy(data = place()))),
        )) {
            val written = RoutineJson.write(listOf(RoutineEntry.Ready(changed)))
            assertEquals(2, versionOf(written))
            val stored = JsonParser.parseString(written).asJsonObject.getAsJsonArray("routines")[0].asJsonObject
            assertEquals(changed, RoutineJson.parseSchema2(stored))
        }
    }

    @Test
    fun schema2_roundTripsWithUnknownFields_andIsOneStarterPerSource() {
        val o = json(v2)
        assertEquals(2, o.getAsJsonArray("when").size())
        o.addProperty("new1", 1)
        o.getAsJsonObject("server").addProperty("new2", 2)
        o.first("when").addProperty("new3", 3)
        o.first("actions").addProperty("new4", 4)
        val read = RoutineJson.parseSchema2(o)!!
        assertEquals(o, RoutineJson.toJson(read))
        assertEquals(3, read.triggers.size)
    }

    @Test
    fun schema2_isRun_andKeptAsItIs() {
        val written = RoutineJson.write(listOf(RoutineEntry.Ready(v2), RoutineEntry.Ready(routine("plain"))))
        val read = RoutineJson.read(written) as RoutineList.Ok
        assertFalse(read.newer)
        assertEquals(listOf(true, true), read.entries.map { it.runnable })
        assertEquals(v2, (read.entries[0] as RoutineEntry.Ready).routine)
        assertEquals(written, RoutineJson.write(read.entries, read.extra))
    }

    @Test
    fun schema2_thatIsDamaged_saysSo_andIsKept() {
        for (o in listOf(json(v2).apply { addProperty("name", 7) }, json(v2).apply { remove("when") })) {
            val blocked = RoutineJson.readEntry(o) as RoutineEntry.Blocked
            assertEquals(RoutineProblem.DAMAGED, blocked.problem)
            assertFalse(blocked.runnable)
            assertFalse(blocked.sourcesComplete)
            assertEquals(o, JsonParser.parseString(blocked.raw))
        }
    }

    @Test
    fun aStarterWithoutASourceIsBlocked() {
        // an empty QR scan or SSID would match it
        for (source in listOf("\"\"", "null")) {
            val o = json(v2).apply { first("when").add("source", JsonParser.parseString(source)) }
            val blocked = RoutineJson.readEntry(o) as RoutineEntry.Blocked
            assertEquals(RoutineProblem.DAMAGED, blocked.problem)
            assertFalse(blocked.runnable)
        }
    }

    @Test
    fun schema2_thatCannotBeReadCompletely_needsANewerVersion() {
        val o = json(v2).apply { first("actions").addProperty("command", "DANCE") }
        val blocked = RoutineJson.readEntry(o) as RoutineEntry.Blocked
        assertEquals(RoutineProblem.NEEDS_NEWER_VERSION, blocked.problem)
        assertFalse(blocked.sourcesComplete)
        assertEquals(v2.triggers.map { RoutineSource(it.kind.name, it.source) }.distinct(), blocked.sources.distinct())
    }

    @Test
    fun schema2_damage_isNotParsed() {
        fun broken(change: (JsonObject) -> Unit) = RoutineJson.parseSchema2(json(v2).apply(change))
        assertEquals(null, broken { it.getAsJsonObject("server").addProperty("id", "s1") })
        assertEquals(null, broken { it.getAsJsonObject("server").addProperty("active", "yes") })
        assertEquals(null, broken { it.first("when").remove("enabled") })
        assertEquals(null, broken { it.first("when").add("events", com.google.gson.JsonArray()) })
        assertEquals(null, broken { it.first("when").getAsJsonArray("events").add("FIRE") })
        assertEquals(null, broken { it.first("actions").addProperty("exact", 1) })
    }

    @Test
    fun newerFile_blocksEveryRoutine() {
        val raw = file(json()).replaceFirst("\"version\":1", "\"version\":3")
        val read = RoutineJson.read(raw) as RoutineList.Ok
        assertTrue(read.newer)
        assertFalse(read.entries.single().runnable)
    }

    @Test
    fun unreadableValues() {
        for (raw in listOf("", "null", "[]", "{broken", "{}", """{"version":1,"routines":{}}""", """{"version":"1","routines":[]}"""))
            assertEquals(raw, RoutineList.Unreadable(false), RoutineJson.read(raw))
        assertEquals(RoutineList.Unreadable(true), RoutineJson.read("""{"version":3,"items":[]}"""))
        assertEquals(RoutineList.Missing, RoutineJson.read(null))
    }

    @Test
    fun invalidContent_isDamaged() {
        val cases = listOf<(JsonObject) -> Unit>(
            { it.remove("schema") },
            { it.remove("checks") },
            { it.addProperty("enabled", "yes") },
            { it.add("server", JsonObject()) },
            { it.getAsJsonArray("when").remove(0) },
            { it.getAsJsonArray("actions").remove(0) },
            { it.first("when").addProperty("event", "ENTER") },
            { it.first("actions").addProperty("idx", 1.5) },
            { it.first("actions").addProperty("command", "LEVEL") },
            { o -> o.first("actions").apply { addProperty("command", "LEVEL"); addProperty("value", 101) } },
            { o -> o.first("actions").apply { addProperty("command", "SETPOINT"); addProperty("value", 20); addProperty("scene", true) } },
            { it.withCheck("""{"type":"time","start":5,"end":5}""") },
            { it.withCheck("""{"type":"weekdays","days":[]}""") },
            { it.withCheck("""{"type":"sensor","idx":1,"name":"","field":"temp"}""") },
            { it.withCheck("""{"type":"sensor","idx":1,"name":"","field":"temp","min":2,"max":1}""") },
        )
        cases.forEachIndexed { i, change ->
            assertEquals("case $i", RoutineProblem.DAMAGED, problem(json().also(change)))
        }
    }

    @Test
    fun infiniteAndNaN_areRejected() {
        for (number in listOf("1e999", "-1e999", "NaN", "Infinity")) {
            val o = json().withCheck("""{"type":"sensor","idx":1,"name":"","field":"temp","min":$number}""")
            assertEquals(number, RoutineProblem.DAMAGED, problem(o))
        }
    }

    @Test
    fun atMostThirtyActions() {
        val action = routine().actions.single()
        assertTrue(entry(json(routine().copy(actions = List(30) { action }))).runnable)
        assertEquals(RoutineProblem.DAMAGED, problem(json(routine().copy(actions = List(31) { action }))))
    }

    @Test
    fun deeplyNestedInput_isUnreadable_andDoesNotCrash() {
        val n = 100_000
        val deep = "[".repeat(n) + "]".repeat(n)
        for (raw in listOf(
            """{"version":1,"routines":[{"schema":1,"x":$deep}]}""",
            """{"version":1,"routines":$deep}""",
            // single quotes and comments are accepted by the parser, so they must not hide the depth
            """{'version':1,/*"*/'x':$deep,'routines':[]}""",
        )) {
            assertEquals(RoutineList.Unreadable(false), RoutineJson.read(raw))
            assertEquals(StoredClaims.Unreadable, RoutineClaims.read(raw))
        }
    }

    @Test
    fun disabled_isNotRunnable() {
        assertFalse(entry(json(routine().copy(enabled = false))).runnable)
    }

    @Test
    fun toString_leavesDeviceDataOut() {
        val text = full.toString() + full.triggers + full.checks + full.actions + entries(file(json(full))) +
            RoutineJson.read(file(json(full)))
        for (secret in listOf("Evening", "Hall", "uuid", "home", "s1")) assertFalse(secret, text.contains(secret))
    }
}
