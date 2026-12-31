package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.Fix
import nl.hnogames.domoticz.sensors.source.HealthProblem
import nl.hnogames.domoticz.ui.sensors.SensorStatus
import nl.hnogames.domoticz.ui.sensors.SensorsModel
import nl.hnogames.domoticz.sensors.source.LastRunLocation
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.json.JSONObject
import nl.hnogames.domoticz.sensors.source.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class SensorStoreTest {
    private class Prefs : SensorPrefs {
        val values = HashMap<String, String>()
        var writable = true

        override fun get(key: String): String? = values[key]

        override fun put(key: String, value: String): Boolean {
            if (writable) values[key] = value
            return writable
        }

        var document: String
            get() = values.getValue("state")
            set(value) {
                values["state"] = value
            }
    }

    private val prefs = Prefs()
    private val store = SensorStore(prefs)

    private fun server(id: String, name: String) = ServerInfo().apply {
        serverName = name
        setServerUniqueId(id)
    }

    @Test
    fun optionsAreKeptPerSensor() {
        assertEquals(SensorOptions(), store.state()!!.options(PhoneSensor.CHARGING))
        store.setOptions(PhoneSensor.BATTERY_LEVEL, SensorOptions(5, true))
        store.setOn(true)
        assertEquals(SensorOptions(5, true), store.state()!!.options(PhoneSensor.BATTERY_LEVEL))
        assertEquals(SensorOptions(), store.state()!!.options(PhoneSensor.CHARGING))
    }

    @Test
    fun damagedOptionsMeanTheDefaultAndKeepTheRest() {
        for (options in listOf("7", "{\"battery_level\":7}", "{\"battery_level\":{\"factor\":3,\"wifiOnly\":\"yes\"}}",
            "{\"battery_level\":{\"factor\":2.5}}", "{\"battery_level\":{\"factor\":\"2\"}}")) {
            prefs.document = "{\"on\":true,\"options\":$options}"
            val state = store.state()!!
            assertTrue(state.on)
            assertEquals(options, SensorOptions(), state.options(PhoneSensor.BATTERY_LEVEL))
        }
    }

    @Test
    fun manyChoicesAreSetAtOnce() {
        val two = listOf(PhoneSensor.CHARGER, PhoneSensor.BATTERY_HEALTH)
        store.setChoices(two, true)
        assertTrue(two.all { store.state()!!.chosen(it) })
        store.setChoices(two, false)
        assertTrue(two.none { store.state()!!.chosen(it) })
    }

    private val home = server("h", "Home")
    private val office = server("o", "Office")
    private val servers = listOf(home, office)

    private fun sentBoth() {
        store.setOn(true)
        store.setChoice(PhoneSensor.COORDINATES, true)
        for (server in listOf(home, office)) {
            store.update(server, servers) {
                it.with(PhoneSensor.COORDINATES, located).with(PhoneSensor.BATTERY_LEVEL, located)
            }
        }
    }

    private val located = StoredDevice("d", DeviceRef(1, 2, "General", "Text"), sent = Sent(0, "10.0, 20.0", 1))

    private fun sent(server: ServerInfo, sensor: PhoneSensor) = store.record(server, servers)!!.devices[sensor]!!.sent

    @Test
    fun turningALocationSensorOffForgetsThePositionOnEveryServer() {
        val offs = listOf<() -> Unit>(
            { store.setChoice(PhoneSensor.COORDINATES, false) },
            { store.setChoices(listOf(PhoneSensor.COORDINATES, PhoneSensor.BATTERY_LEVEL), false) },
            { store.setOn(false) },
        )
        for (off in offs) {
            sentBoth()
            assertTrue(sent(office, PhoneSensor.COORDINATES) != null)
            off()
            for (server in listOf(home, office)) {
                assertNull(sent(server, PhoneSensor.COORDINATES))
                assertTrue(store.record(server, servers)!!.devices[PhoneSensor.COORDINATES]!!.ref != null)
                assertTrue(sent(server, PhoneSensor.BATTERY_LEVEL) != null)
            }
        }
    }

    @Test
    fun whereAnAddressWasLookedUpIsKeptAndForgottenWithIt() {
        store.setOn(true)
        store.setChoice(PhoneSensor.ADDRESS, true)
        val sent = Sent(0, "Street 1", 1, "10.0, 20.0")
        store.update(home, servers) { it.with(PhoneSensor.ADDRESS, located.copy(sent = sent)) }
        assertEquals("10.0, 20.0", sent(home, PhoneSensor.ADDRESS)!!.addressAt)
        store.setChoice(PhoneSensor.ADDRESS, false)
        assertNull(sent(home, PhoneSensor.ADDRESS))
        assertFalse(prefs.values.values.any { it.contains("addressAt") })
    }

    @Test
    fun aPositionIsNotSavedForASensorWhichIsOff() {
        sentBoth()
        store.setChoice(PhoneSensor.COORDINATES, false)
        store.update(home, servers) { it.with(PhoneSensor.COORDINATES, located) }
        assertNull(sent(home, PhoneSensor.COORDINATES))
        store.setChoice(PhoneSensor.COORDINATES, true)
        store.setOn(false)
        store.update(home, servers) { it.with(PhoneSensor.COORDINATES, located) }
        assertNull(sent(home, PhoneSensor.COORDINATES))
    }

    private val record = ServerRecord(
        hardwareName = "Phone sensors: Pixel [a1b2c3]",
        hardwareIdx = 4,
        devices = mapOf(
            PhoneSensor.BATTERY_LEVEL to StoredDevice(
                "Pixel Battery level", DeviceRef(7, 4, "General", "Percentage"), Sent(0, "80", 1234),
            ),
            PhoneSensor.CHARGING to StoredDevice("Pixel Charging"),
        ),
        authFailures = 2,
        failedAt = 99,
        creationRefused = true,
    )

    @Test
    fun aValueOfTheCarIsForgottenWhenItsSensorGoesOff() {
        store.setOn(true)
        store.setChoice(PhoneSensor.CAR_ODOMETER, true)
        val told = mapOf(PhoneSensor.CAR_ODOMETER to PhoneEvent(1234, 1), PhoneSensor.CAR_RANGE to PhoneEvent(300, 1))
        store.noteEvents(told)
        assertEquals(1234L, store.event(PhoneSensor.CAR_ODOMETER))
        // the range is off, so nothing of it is kept
        assertNull(store.event(PhoneSensor.CAR_RANGE))
        store.setChoice(PhoneSensor.CAR_ODOMETER, false)
        store.setChoice(PhoneSensor.CAR_ODOMETER, true)
        assertNull(store.event(PhoneSensor.CAR_ODOMETER))
    }

    @Test
    fun nothingStoredGivesTheDefaults() {
        val state = store.state()!!
        assertFalse(state.on)
        assertEquals(15, state.intervalMinutes)
        assertNull(state.server)
        assertNull(state.installCode)
        assertNull(state.lastResult)
        for (sensor in PhoneSensor.values()) assertEquals(!sensor.premium, state.chosen(sensor))
        assertEquals(ServerRecord(), store.record(home, servers))
        assertTrue(prefs.values.isEmpty())
    }

    @Test
    fun whatIsSetComesBack() {
        assertTrue(store.setOn(true))
        assertTrue(store.setInterval(30))
        assertTrue(store.setChoice(PhoneSensor.CHARGING, false))
        assertTrue(store.setChoice(PhoneSensor.RINGER, true))
        assertTrue(store.setServer("h", "Home"))
        assertTrue(store.setPhoneName("Pixel"))
        assertTrue(store.setResult(SensorResult.SIGN_IN, 5))
        val state = SensorStore(prefs).state()!!
        assertTrue(state.on)
        assertEquals(30, state.intervalMinutes)
        assertFalse(state.chosen(PhoneSensor.CHARGING))
        assertTrue(state.chosen(PhoneSensor.RINGER))
        assertEquals("h", state.server!!.id)
        assertEquals("Home", state.server!!.name)
        assertEquals("Pixel", state.phoneName)
        assertEquals(SensorResult.SIGN_IN, state.lastResult)
        assertEquals(5L, state.lastResultAt)
        store.setInterval(7)
        assertEquals(15, store.state()!!.intervalMinutes)
    }

    @Test
    fun aPauseWhichAnOlderBuildStoredIsDropped() {
        assertTrue(store.update(home, servers) { record })
        for (key in prefs.values.keys) {
            prefs.values[key] = prefs.values.getValue(key)
                .replace("\"signInFailures\"", "\"failures\"").replace("\"signInFailedAt\"", "\"failedAt\"")
        }
        val read = store.record(home, servers)!!
        assertEquals(0, read.authFailures)
        assertEquals(0L, read.failedAt)
        assertEquals(4, read.hardwareIdx)
    }

    @Test
    fun theInstallCodeIsMadeOnceAndOnlyWhenItCanBeKept() {
        prefs.writable = false
        assertNull(store.installCode(Random(1)))
        prefs.writable = true
        val code = store.installCode(Random(1))!!
        assertEquals(code, store.installCode(Random(2)))
    }

    @Test
    fun aRecordComesBackPerServer() {
        assertTrue(store.update(home, servers) { record })
        val read = SensorStore(prefs).record(home, servers)!!
        assertEquals(record.hardwareName, read.hardwareName)
        assertEquals(4, read.hardwareIdx)
        assertEquals(2, read.authFailures)
        assertEquals(99L, read.failedAt)
        assertTrue(read.creationRefused)
        val battery = read.devices.getValue(PhoneSensor.BATTERY_LEVEL)
        assertEquals(DeviceRef(7, 4, "General", "Percentage"), battery.ref)
        assertEquals("80", battery.sent!!.svalue)
        assertEquals(1234L, battery.sent!!.at)
        val charging = read.devices.getValue(PhoneSensor.CHARGING)
        assertEquals("Pixel Charging", charging.name)
        assertNull(charging.ref)
        assertNull(charging.sent)
        assertEquals(ServerRecord(), store.record(office, servers))

        store.update(home, servers) { ServerRecord() }
        assertEquals(ServerRecord(), store.record(home, servers))
    }

    @Test
    fun aServerIsFoundAgainAfterARenameAndAfterBeingAddedAgain() {
        store.update(home, servers) { record }
        store.update(office, servers) { ServerRecord(hardwareIdx = 8) }

        val renamed = server("h", "House")
        assertEquals(4, store.record(renamed, listOf(office, renamed))!!.hardwareIdx)
        store.update(renamed, listOf(office, renamed)) { it }

        val again = server("new", "House")
        assertEquals(4, store.record(again, listOf(again, office))!!.hardwareIdx)
        val other = server("x", "Other")
        assertNull(store.record(other, listOf(other))!!.hardwareIdx)
        assertEquals(8, store.record(office, listOf(again, office))!!.hardwareIdx)
        assertEquals(2, JSONObject(prefs.document).getJSONArray("servers").length())
    }

    @Test
    fun aServerWhichIsNotInTheListHasNoRecord() {
        val other = server("x", "Other")
        assertNull(store.record(other, servers))
        assertFalse(store.update(other, servers) { record })
        assertFalse(store.update(other, servers) { record })
        assertTrue(prefs.values.isEmpty())
    }

    @Test
    fun aServerWithoutANameLeavesTheDataReadable() {
        val nameless = ServerInfo().apply { setServerUniqueId("n") }
        assertTrue(store.update(nameless, listOf(nameless)) { record })
        assertEquals(4, store.record(nameless, listOf(nameless))!!.hardwareIdx)
        store.update(nameless, listOf(nameless)) { it }
        assertEquals(1, JSONObject(prefs.document).getJSONArray("servers").length())
    }

    @Test
    fun damagedDataIsNeverTakenForNothingAndIsNotOverwritten() {
        val damaged = listOf(
            "{",
            "",
            "{\"on\":\"maybe\"}",
            "{\"choices\":[]}",
            "{\"servers\":{}}",
            "{\"servers\":[{\"name\":\"Home\"}]}",
            "{\"servers\":[{\"id\":\"h\",\"name\":\"Home\",\"devices\":{\"charging\":{\"name\":\"x\",\"idx\":3}}}]}",
            "{\"servers\":[{\"id\":\"h\",\"name\":\"Home\",\"hardware\":\"four\"}]}",
        )
        for (text in damaged) {
            prefs.document = text
            assertNull(text, store.state())
            assertNull(text, store.record(home, servers))
            assertNull(text, store.installCode(Random(1)))
            assertFalse(text, store.setOn(false))
            assertFalse(text, store.update(home, servers) { record })
            assertEquals(text, prefs.document)
        }
    }

    @Test
    fun whatANewerVersionStoredStays() {
        prefs.document = "{\"later\":1,\"choices\":{\"steps\":true},\"servers\":[{\"id\":\"h\",\"name\":\"Home\"," +
            "\"more\":2,\"devices\":{\"steps\":{\"name\":\"Pixel Steps\"},\"charging\":{\"name\":\"c\",\"extra\":3}}}]}"
        assertTrue(store.setChoice(PhoneSensor.RINGER, true))
        assertTrue(store.update(home, servers) { it.copy(hardwareIdx = 1) })
        val document = JSONObject(prefs.document)
        assertEquals(1, document.getInt("later"))
        assertTrue(document.getJSONObject("choices").getBoolean("steps"))
        val server = document.getJSONArray("servers").getJSONObject(0)
        assertEquals(2, server.getInt("more"))
        assertEquals("Pixel Steps", server.getJSONObject("devices").getJSONObject("steps").getString("name"))
        assertEquals(3, server.getJSONObject("devices").getJSONObject("charging").getInt("extra"))
    }

    @Test
    fun theFileIsNotTheOneWhichIsExported() {
        assertFalse(SensorStore.FILE.endsWith("_preferences"))
        assertEquals("phone_sensors", SensorStore.FILE)
    }

    @Test
    fun thePositionInMemoryGoesWithTheLastLocationSensor() {
        store.setOn(true)
        store.setChoices(listOf(PhoneSensor.COORDINATES, PhoneSensor.AT_HOME), true)
        LastRunLocation.keep(Fix(10.0, 20.0, 10f, 0))
        store.setChoice(PhoneSensor.COORDINATES, false)
        assertTrue(LastRunLocation.fix() != null)
        store.setChoice(PhoneSensor.AT_HOME, false)
        assertTrue(LastRunLocation.fix() == null)
        store.setChoice(PhoneSensor.AT_HOME, true)
        LastRunLocation.keep(Fix(10.0, 20.0, 10f, 0))
        store.setOn(false)
        assertTrue(LastRunLocation.fix() == null)
    }

    @Test
    fun anotherServerForgetsHowTheLastRunEnded() {
        store.setServer("h", "Home")
        store.setResult(SensorResult.SIGN_IN, 5)
        store.setServer("h", "Home")
        assertEquals(SensorResult.SIGN_IN, store.state()!!.lastResult)
        store.setServer("o", "Office")
        assertNull(store.state()!!.lastResult)
    }

    @Test
    fun aFirstSetUpWhichWaitsForAnAnswerIsNoStopOfUpdates() {
        var now = Moment(1_000, 1_000, 1)
        val store = SensorStore(prefs) { now }
        store.setOn(true)
        store.setServer("h", "Home")
        for (waiting in listOf(SensorResult.SIGN_IN, SensorResult.EXISTING_PHONE, SensorResult.NO_RIGHTS)) {
            store.setResult(waiting, now.wall)
            now = Moment(now.wall + 7_200_000, now.up + 7_200_000, 1)
            store.noteSilence(false)
            assertEquals(0L, store.state()!!.stopped)
        }
    }

    @Test
    fun whatWasLastSentToTheChosenServerIsFoundWithoutTheServerList() {
        val sent = """"servers":[{"id":"h","name":"Home","devices":{"android_auto":{"name":"a","sent":{"n":1,"s":"","t":5}}}}]"""
        prefs.document = """{"server":{"id":"h","name":"Home"},$sent}"""
        assertEquals(1, store.lastSent(PhoneSensor.ANDROID_AUTO)?.nvalue)
        assertNull(store.lastSent(PhoneSensor.CHARGER))
        prefs.document = """{"server":{"id":"o","name":"Office"},$sent}"""
        assertNull(store.lastSent(PhoneSensor.ANDROID_AUTO))
    }

    @Test
    fun theLastGoodRunIsKeptThroughFailures() {
        store.setOn(true)
        store.setServer("h", "Home")
        store.setResult(SensorResult.OK, 5)
        store.setResult(SensorResult.SIGN_IN, 9)
        assertEquals(5L, store.state()!!.lastOkAt)
        store.setResult(SensorResult.DEVICES_MISSING, 11)
        assertEquals(11L, store.state()!!.lastOkAt)
        store.setOn(false)
        assertEquals(0L, store.state()!!.lastOkAt)
        store.setOn(true)
        store.setResult(SensorResult.OK, 13)
        store.setServer("o", "Office")
        assertEquals(0L, store.state()!!.lastOkAt)
    }

    @Test
    fun fasterWhileChargingIsOffUntilChosen() {
        assertFalse(store.state()!!.faster)
        store.setFaster(true)
        assertTrue(store.state()!!.faster)
    }

    @Test
    fun aResetMakesDamagedDataUsableAgain() {
        prefs.document = "{"
        assertNull(store.state())
        assertTrue(store.reset())
        assertFalse(store.state()!!.on)
    }

    @Test
    fun theConsentStaysWhenAServerIsStartedOver() {
        val home = ServerInfo().apply {
            serverName = "Home"
            setServerUniqueId("h")
        }
        val consent = Consent(1, "h", "Home", 5, setOf("home.example", "192.168.0.2"))
        assertTrue(store.setConsent(consent))
        store.update(home, listOf(home)) { SensorActions.startOver() }
        store.setServer("o", "Office")
        assertEquals(consent, SensorStore(prefs).state()!!.consent)
        store.forgetInstall()
        assertEquals(null, store.state()!!.consent)
    }

    /** The choice is kept over turning the sensors off; a copy of the app's data does not keep it. */
    @Test
    fun theChosenWatchIsKeptUntilTheInstallIsForgotten() {
        assertEquals(null, store.watchNode())
        store.watch(WatchStatus.NO_REPLY)
        assertTrue(store.chooseWatch("node-1"))
        // what was heard of the watch before is gone
        assertEquals(null, store.state()!!.watch)
        store.setOn(false)
        assertEquals("node-1", SensorStore(prefs).watchNode())
        assertFalse(store.state().toString().contains("node-1"))
        store.forgetInstall()
        assertEquals(null, store.watchNode())
    }

    @Test
    fun theWatchKeptByARunDoesNotReplaceAChoiceAndGoesWithTheInstall() {
        val memory = store.watchMemory
        memory.used("node-1")
        memory.keep("node-1")
        memory.keep("node-2")
        assertEquals("node-1", SensorStore(prefs).watchNode())
        store.chooseWatch("node-2")
        assertEquals("node-2", memory.chosen())
        assertEquals("node-1", memory.lastUsed())
        store.forgetInstall()
        assertEquals(null, memory.chosen())
        assertEquals(null, memory.lastUsed())
    }

    @Test
    fun aSensorTurnedOffDuringARunIsNotNotedAsWithoutAPosition() {
        val located = PhoneSensor.values().filter { it.location }.take(2)
        store.setOn(true)
        store.setChoices(located, true)
        store.setChoice(located[1], false)
        store.positions(located.associateWith { false })
        assertEquals(setOf(located[0]), store.state()!!.noPosition)
    }

    /** FREE_STORAGE and RINGER stand for health sensors of two groups, of which there is none yet. */
    private val healthStore = SensorStore(prefs, health = {
        when (it) {
            PhoneSensor.FREE_STORAGE -> HealthKind.STEPS
            PhoneSensor.CHARGER -> HealthKind.DISTANCE
            PhoneSensor.RINGER -> HealthKind.WEIGHT
            else -> null
        }
    })

    private fun healthConsent(server: ServerInfo) = HealthConsent(
        HealthConsent.VERSION, server.serverUniqueId, server.serverName, 5, SensorGate.hosts(server),
    )

    private fun consented(group: HealthGroup, server: ServerInfo = home, list: List<ServerInfo> = servers) =
        healthStore.state()!!.healthConsented(group, server, list)

    @Test
    fun whatAReadOfHealthConnectSaidGoesWithItsSensor() {
        fun problem(kind: HealthKind = HealthKind.STEPS) = healthStore.state()!!.healthProblem(kind)
        fun note(problem: HealthProblem?, kind: HealthKind = HealthKind.STEPS) =
            healthStore.healthProblems(mapOf(kind to problem))
        healthStore.setOn(true)
        healthStore.setChoices(listOf(PhoneSensor.FREE_STORAGE, PhoneSensor.CHARGER), true)
        note(HealthProblem.NO_DATA)
        note(HealthProblem.FAILED, HealthKind.DISTANCE)
        assertEquals(HealthProblem.NO_DATA, problem())
        // one kind says nothing about another
        assertEquals(HealthProblem.FAILED, problem(HealthKind.DISTANCE))
        healthStore.setChoice(PhoneSensor.FREE_STORAGE, false)
        assertNull(problem())
        assertEquals(HealthProblem.FAILED, problem(HealthKind.DISTANCE))
        note(null, HealthKind.DISTANCE)
        assertNull(problem(HealthKind.DISTANCE))
        note(HealthProblem.FAILED)
        healthStore.setOn(false)
        assertNull(problem())
        note(HealthProblem.REFUSED)
        healthStore.forgetInstall()
        assertNull(problem())
        note(HealthProblem.SETTLING)
        assertEquals(
            SensorStatus.HEALTH_SETTLING,
            SensorsModel.healthStatus(healthStore.state()!!, PhoneSensor.STEPS_TODAY),
        )
    }

    @Test
    fun whereTheNextRunBeginsToReadIsKept() {
        assertNull(healthStore.healthFirst())
        healthStore.setHealthFirst(HealthKind.WEIGHT)
        assertEquals(HealthKind.WEIGHT, SensorStore(prefs).healthFirst())
        healthStore.forgetInstall()
        assertNull(healthStore.healthFirst())
    }

    @Test
    fun aHealthConsentIsForOneGroupAndNotTheLocationOne() {
        healthStore.setHealthConsent(HealthGroup.ACTIVITY, healthConsent(home))
        assertTrue(consented(HealthGroup.ACTIVITY))
        assertFalse(consented(HealthGroup.BODY))
        assertNull(healthStore.state()!!.consent)
        healthStore.setConsent(Consent(1, "h", "Home", 5))
        assertFalse(consented(HealthGroup.BODY))
    }

    @Test
    fun aHealthConsentIsForOneServerAtItsHosts() {
        home.remoteServerUrl = "https://home.example"
        home.remoteServerPort = "443"
        healthStore.setHealthConsent(HealthGroup.SLEEP, healthConsent(home))
        assertTrue(consented(HealthGroup.SLEEP))
        assertFalse(consented(HealthGroup.SLEEP, office))
        home.remoteServerUrl = "https://elsewhere.example"
        assertFalse(consented(HealthGroup.SLEEP))
        home.remoteServerUrl = "http://home.example"
        assertTrue(consented(HealthGroup.SLEEP))
        home.remoteServerPort = "8080"
        assertFalse(consented(HealthGroup.SLEEP))
    }

    @Test
    fun aHealthConsentToAnEarlierWarningDoesNotCount() {
        val old = healthConsent(home).copy(version = HealthConsent.VERSION - 1)
        healthStore.setHealthConsent(HealthGroup.BODY, old)
        assertFalse(consented(HealthGroup.BODY))
        assertEquals("HealthConsent", old.toString())
    }

    @Test
    fun aGroupsConsentEndsWithItsLastSensor() {
        healthStore.setOn(true)
        healthStore.setChoices(listOf(PhoneSensor.FREE_STORAGE, PhoneSensor.CHARGER, PhoneSensor.RINGER), true)
        healthStore.setHealthConsent(HealthGroup.ACTIVITY, healthConsent(home))
        healthStore.setHealthConsent(HealthGroup.BODY, healthConsent(home))
        healthStore.setOn(false)
        healthStore.setChoice(PhoneSensor.FREE_STORAGE, false)
        assertTrue(consented(HealthGroup.ACTIVITY))
        healthStore.setChoice(PhoneSensor.CHARGER, false)
        assertFalse(consented(HealthGroup.ACTIVITY))
        assertTrue(consented(HealthGroup.BODY))
        healthStore.forgetInstall()
        assertFalse(consented(HealthGroup.BODY))
    }

    @Test
    fun aHealthValueIsForgottenWhenItsSensorOrAllAreOff() {
        val offs = listOf<() -> Unit>(
            { healthStore.setChoice(PhoneSensor.FREE_STORAGE, false) },
            { healthStore.setOn(false) },
        )
        for (off in offs) {
            healthStore.setOn(true)
            healthStore.setChoice(PhoneSensor.FREE_STORAGE, true)
            for (server in servers) healthStore.update(server, servers) { it.with(PhoneSensor.FREE_STORAGE, located) }
            assertTrue(sent(office, PhoneSensor.FREE_STORAGE) != null)
            off()
            for (server in servers) assertNull(sent(server, PhoneSensor.FREE_STORAGE))
            // a value which was on the way is not kept either
            healthStore.update(home, servers) { it.with(PhoneSensor.FREE_STORAGE, located) }
            assertNull(sent(home, PhoneSensor.FREE_STORAGE))
        }
    }
}
