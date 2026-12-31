package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.Fix
import nl.hnogames.domoticz.sensors.source.AddressLookup
import nl.hnogames.domoticz.sensors.source.AddressSource
import nl.hnogames.domoticz.sensors.source.EventSource
import nl.hnogames.domoticz.sensors.source.HomeAnswer
import nl.hnogames.domoticz.sensors.source.HomeAnswers
import nl.hnogames.domoticz.sensors.source.RunHome
import nl.hnogames.domoticz.sensors.source.homeKey
import nl.hnogames.domoticz.sensors.source.HomeSource
import nl.hnogames.domoticz.sensors.source.LocationSource
import nl.hnogames.domoticz.sensors.source.AlarmRaw
import nl.hnogames.domoticz.sensors.source.BatteryRaw
import nl.hnogames.domoticz.sensors.source.NetworkRaw
import nl.hnogames.domoticz.sensors.source.PhoneSource
import nl.hnogames.domoticz.sensors.source.FakeWatch
import nl.hnogames.domoticz.sensors.source.HealthSource
import nl.hnogames.domoticz.sensors.source.RunWatch
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticz.sensors.source.WatchStatus
import nl.hnogames.domoticzapi.Containers.HardwareInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import nl.hnogames.domoticz.ui.sensors.SensorsModel
import org.json.JSONObject
import org.junit.Before
import org.junit.Test
import java.util.Random

class SensorRunTest {
    /** The process is gone. */
    private class Died : Error()

    private class Prefs : SensorPrefs {
        var value: String? = null
        var writes = 0
        var dieAtWrite = 0

        override fun get(key: String): String? = value

        override fun put(key: String, value: String): Boolean {
            this.value = value
            if (++writes == dieAtWrite) throw Died()
            return true
        }
    }

    private class Device(var idx: Int, var hardwareIdx: Int, var name: String, var type: String, var subType: String) {
        var used = true
        var icon: Int? = null
        var status: String? = null
    }

    /** A server which does what it is asked, and can lose the reply or die with the process afterwards. */
    private class Server : VirtualDevices {
        val hardware = ArrayList<Pair<Int, String>>()
        var hardwareType = 15
        val devices = ArrayList<Device>()
        val calls = ArrayList<String>()
        val updates = ArrayList<Pair<Int, String>>()
        var awaited = false
        var fail: Pair<String, DeviceFailure>? = null
        var dieAtCall = 0
        var onCall: (String) -> Unit = {}
        /** Requests which the server answers with a 500: these exactly, or all which end in a space and start so. */
        val broken = HashSet<String>()
        private var next = 10

        private fun <T> call(name: String, effect: () -> T): T {
            calls += name
            fail?.let { if (name.startsWith(it.first)) throw DeviceException(it.second) }
            if (broken.any { name == it || (it.endsWith(" ") && name.startsWith(it)) }) {
                throw DeviceException(DeviceFailure.SERVER_ERROR)
            }
            val result = effect()
            onCall(name)
            if (calls.size == dieAtCall) throw Died()
            return result
        }

        override fun signInAwaited() = awaited

        var configHome: Position? = null
        var forecast: Position? = null

        override fun home() = call("home") { configHome }

        override fun forecastHome() = call("forecastHome") { forecast }

        override fun admin() = true

        override fun hardware() = call("hardware") { hardware.map { HardwareInfo(it.first, it.second, hardwareType) } }

        private fun listed(of: List<Device>) = of.map { device ->
            ListedDevice(
                device.idx, device.hardwareIdx, hardware.first { it.first == device.hardwareIdx }.second,
                device.name, device.type, device.subType, ListedDevice.switchState(device.status),
                used = device.used, customImage = device.icon ?: 0,
            )
        }

        override fun devices(idx: List<Int>) = call("read") { listed(devices.filter { it.idx in idx }) }

        override fun allDevices() = call("all") { listed(devices) }

        override fun addHardware(name: String) = call("addHardware") { next++.also { hardware += it to name } }

        override fun createDevice(hardwareIdx: Int, name: String, type: SensorDeviceType) = call("createDevice") {
            next++.also { devices += Device(it, hardwareIdx, name, type.replyType, type.replySubType) }
        }

        var address: String? = "https://home:443"

        override fun origin() = call("origin") { address }

        /** A device whose updates the server answers with a redirect. */
        var redirected: Int? = null

        override fun update(idx: Int, value: SensorValue, origin: String?) = call("update $idx") {
            if (idx == redirected) throw DeviceException(DeviceFailure.REDIRECTED)
            if (origin != null && origin != address) throw DeviceException(DeviceFailure.ADDRESS_CHANGED)
            updates += idx to "${value.nvalue}|${value.svalue}"
            devices.firstOrNull { it.idx == idx && it.type == SensorDeviceType.SWITCH.replyType }?.status =
                if (value.nvalue == 1) "On" else "Off"
            Unit
        }

        override fun setIcon(idx: Int, name: String, icon: Int) = call("icon $idx") {
            val device = devices.first { it.idx == idx }
            device.name = name
            device.icon = icon
            device.used = true
        }

        override fun setUnused(idx: Int) = call("unused $idx") { devices.first { it.idx == idx }.used = false }

        override fun completeDevices(idx: List<Int>) = throw AssertionError("a run deletes nothing")

        override fun deleteDevice(idx: Int) = throw AssertionError("a run deletes nothing")

        override fun deleteHardware(idx: Int) = throw AssertionError("a run deletes nothing")

        fun count(name: String) = calls.count { it.startsWith(name) }

        fun device(sensor: PhoneSensor) = devices.first { it.name.endsWith(sensor.deviceLabel) }
    }

    private class Phone : PhoneSource {
        var level = 80
        override fun battery() = BatteryRaw(level = level, scale = 100, status = 2, plugged = 1)
        override fun network() = NetworkRaw(wifi = true)
        var free: Long? = null
        var freeReads = 0
        override fun freeBytes(): Long? = free.also { freeReads++ }
        override fun ringerMode(): Int? = null
        override fun interruptionFilter(): Int? = null
        override fun powerSaving(): Boolean? = null
        override fun nextAlarm(): AlarmRaw? = null
    }

    private val prefs = Prefs()
    private val store = SensorStore(prefs)
    private val server = Server()
    private val phone = Phone()
    private var now = 1_000_000_000L
    private var paused = false
    private val home = ServerInfo().apply {
        serverName = "Home"
        setServerUniqueId("h")
    }
    private val servers = listOf(home)
    private val free = listOf(PhoneSensor.BATTERY_LEVEL, PhoneSensor.CHARGING, PhoneSensor.CONNECTION)

    @Before
    fun turnOn() {
        store.setOn(true)
        store.setServer("h", "Home")
        store.setPhoneName("Pixel")
    }

    private var limits = RunLimits()
    private var ticks = 0L
    private var followUps = 0
    private var retries = 0

    private var wifi = true
    private var needs: (PhoneSensor) -> SensorNeeds = { it.needs }
    private var facts =
        PhoneFacts(permission = true, precise = true, background = true, locationOn = true, healthApp = true)
    private var verdict = AddressVerdict.SAFE
    private var lookups = 0

    private var fix: Fix? = null
    private var homeAnswer: HomeAnswer? = null
    private var address: String? = null

    private fun reader() = SensorReader(
        phone, FakeSystem(), FakeScreen(), FakeAudio(),
        location = object : LocationSource {
            override fun fix() = fix
        },
        home = object : HomeSource {
            override fun home() = homeAnswer
        },
        addresses = object : AddressSource {
            override fun address(fix: Fix) = address.also { geocoded++ }
        },
        events = object : EventSource {
            override fun event(sensor: PhoneSensor) = car[sensor]
        },
        watch = RunWatch(watch) {},
        health = object : HealthSource {
            override fun reading(kind: HealthKind): SensorReading? = when (kind) {
                HealthKind.SYSTOLIC_PRESSURE -> systolic
                HealthKind.DIASTOLIC_PRESSURE -> diastolic
                else -> null
            }?.let { SensorReading.Whole(it, measuredAt) }
        },
    )

    private var systolic: Long? = null
    private var diastolic: Long? = null
    private var measuredAt = "first"

    private val systolicSensor = PhoneSensor.LAST_SYSTOLIC_PRESSURE
    private val diastolicSensor = PhoneSensor.LAST_DIASTOLIC_PRESSURE

    private fun measure(upper: Long, lower: Long, at: String) {
        systolic = upper
        diastolic = lower
        measuredAt = at
        now += 60_000
        server.updates.clear()
    }

    /** Only the two pressures, 120 over 80 sent. */
    private fun pressure() {
        PhoneSensor.values().forEach { store.setChoice(it, it == systolicSensor || it == diastolicSensor) }
        needs = { SensorNeeds() }
        measure(120, 80, "first")
        run()
        assertEquals(setOf("0|120", "0|80"), pressures())
    }

    private fun pressures() = server.updates.map { it.second }.toSet()

    @Test
    fun bothPressuresGoWhenOnlyOneMovedEnough() {
        store.setOptions(diastolicSensor, SensorOptions(factor = 5))
        pressure()
        measure(130, 81, "second")
        run()
        assertEquals(setOf("0|130", "0|81"), pressures())
        now += 60_000
        server.updates.clear()
        run()
        assertTrue(server.updates.isEmpty())
    }

    @Test
    fun aNewMeasurementWhichMovedNeitherSendsNothing() {
        store.setOptions(systolicSensor, SensorOptions(factor = 5))
        store.setOptions(diastolicSensor, SensorOptions(factor = 5))
        pressure()
        measure(121, 81, "second")
        run()
        assertTrue(server.updates.isEmpty())
    }

    @Test
    fun aPressureWhichDidNotGetThroughFollowsAlsoWhenItBarelyMoved() {
        store.setOptions(diastolicSensor, SensorOptions(factor = 5))
        pressure()
        measure(130, 81, "second")
        server.redirected = idx(diastolicSensor)
        run()
        assertEquals(setOf("0|130"), pressures())
        server.redirected = null
        now += 60_000
        server.updates.clear()
        run()
        assertEquals(setOf("0|81"), pressures())
    }

    @Test
    fun aSplitPairIsSentAgainAsOneWithALaterMeasurement() {
        store.setOptions(systolicSensor, SensorOptions(factor = 5))
        store.setOptions(diastolicSensor, SensorOptions(factor = 5))
        pressure()
        measure(130, 87, "second")
        server.redirected = idx(diastolicSensor)
        run()
        server.redirected = null
        measure(131, 82, "third")
        run()
        assertEquals(setOf("0|131", "0|82"), pressures())
    }

    @Test
    fun wiFiOnlyOfOnePressureHoldsBoth() {
        pressure()
        store.setOptions(diastolicSensor, SensorOptions(wifiOnly = true))
        assertTrue(store.state()!!.options(systolicSensor).wifiOnly)
        wifi = false
        measure(130, 85, "second")
        run()
        assertTrue(server.updates.isEmpty())
        wifi = true
        now += 60_000
        run()
        assertEquals(setOf("0|130", "0|85"), pressures())
    }

    @Test
    fun theLimitOfARunLeavesNoPressureBehind() {
        pressure()
        limits = RunLimits(updates = 1)
        measure(130, 85, "second")
        run()
        assertEquals(1, server.updates.size)
        assertEquals(1, followUps)
        run()
        assertEquals(setOf("0|130", "0|85"), pressures())
        assertEquals(1, followUps)
    }

    @Test
    fun theTimeLimitOfARunLeavesNoPressureBehind() {
        pressure()
        limits = RunLimits(millis = 50)
        server.onCall = { if (it.startsWith("update")) ticks += 60 }
        measure(130, 85, "second")
        run()
        assertEquals(1, server.updates.size)
        assertEquals(1, followUps)
        run()
        assertEquals(setOf("0|130", "0|85"), pressures())
        assertEquals(1, followUps)
    }

    @Test
    fun aRefusedPressureStartsNoChainOfRuns() {
        pressure()
        measure(130, 85, "second")
        server.broken += "update ${idx(diastolicSensor)}"
        run()
        assertEquals(setOf("0|130"), pressures())
        // at once, so that the refused one still waits
        repeat(2) { run() }
        assertEquals(0, followUps)
    }

    @Test
    fun aFactorDoesNotTouchThePressureWhichIsOff() {
        pressure()
        store.setOptions(diastolicSensor, SensorOptions(wifiOnly = true))
        store.setChoice(diastolicSensor, false)
        val stored = JSONObject(prefs.value!!)
        stored.getJSONObject("options").getJSONObject(systolicSensor.id).put("wifiOnly", false)
        prefs.value = stored.toString()
        store.setOptions(systolicSensor, SensorsModel.factorChange(store.state()!!, systolicSensor, 5)!!)
        assertTrue(store.state()!!.options(diastolicSensor).wifiOnly)
        // a changed switch still counts for both
        store.setOptions(systolicSensor, SensorOptions(factor = 5, wifiOnly = true))
        store.setOptions(systolicSensor, SensorOptions(factor = 5, wifiOnly = false))
        assertFalse(store.state()!!.options(diastolicSensor).wifiOnly)
    }

    /** As stored before the two shared "Only on Wi-Fi": only the diastolic one holds it. */
    private fun wifiOnlyOfDiastolicAlone() {
        pressure()
        store.setOptions(diastolicSensor, SensorOptions(wifiOnly = true))
        val stored = JSONObject(prefs.value!!)
        stored.getJSONObject("options").getJSONObject(systolicSensor.id).put("wifiOnly", false)
        prefs.value = stored.toString()
        assertFalse(store.state()!!.options(systolicSensor).wifiOnly)
    }

    @Test
    fun theSwitchOfTheOtherPressureTurnsWiFiOnlyOff() {
        wifiOnlyOfDiastolicAlone()
        val state = store.state()!!
        assertNull(SensorsModel.wifiChange(state, systolicSensor, true))
        store.setOptions(systolicSensor, SensorsModel.wifiChange(state, systolicSensor, false)!!)
        assertFalse(store.state()!!.wifiOnly(systolicSensor))
        assertFalse(store.state()!!.wifiOnly(diastolicSensor))
    }

    @Test
    fun aFactorOfTheOtherPressureKeepsWiFiOnly() {
        wifiOnlyOfDiastolicAlone()
        store.setOptions(systolicSensor, SensorsModel.factorChange(store.state()!!, systolicSensor, 5)!!)
        assertTrue(store.state()!!.options(systolicSensor).wifiOnly)
        assertTrue(store.state()!!.options(diastolicSensor).wifiOnly)
        assertEquals(5, store.state()!!.options(systolicSensor).factor)
    }

    @Test
    fun aPressureDueOnlyByItsPartnerIsSaidToWaitForWiFi() {
        store.setOptions(diastolicSensor, SensorOptions(factor = 5))
        pressure()
        store.setOptions(diastolicSensor, SensorOptions(factor = 5, wifiOnly = true))
        val devices = record().devices
        fun waits(upper: String) = SensorsModel.waitsForWifi(
            store.state()!!, diastolicSensor, devices[diastolicSensor], SensorValue(0, "81", addressAt = "second"),
            false, now, devices[systolicSensor], SensorValue(0, upper, addressAt = "second"),
        )
        assertTrue(waits("130"))
        // neither moved enough
        store.setOptions(systolicSensor, SensorOptions(factor = 5, wifiOnly = true))
        assertFalse(waits("121"))
    }

    @Test
    fun aPressureWithoutItsPartnerGoesOnItsOwn() {
        pressure()
        store.setChoice(diastolicSensor, false)
        measure(130, 85, "second")
        run()
        assertEquals(setOf("0|130"), pressures())
    }

    private val watch = FakeWatch()

    /** What the car told last. */
    private val car = HashMap<PhoneSensor, Long>()

    private var geocoded = 0
    private var asksHome = false

    /** Turns on the first [count] sensors which the fakes can tell. */
    private fun choose(count: Int) {
        val chosen = PhoneSensor.values().filter { reader().read(it) != null }.take(count)
        assertEquals(count, chosen.size)
        PhoneSensor.values().forEach { store.setChoice(it, it in chosen) }
    }

    @Test
    fun thirtyNewSensorsAreThereAfterTwoRuns() {
        choose(30)
        run()
        assertEquals(25, server.devices.size)
        assertEquals(1, followUps)
        run()
        assertEquals(30, server.devices.size)
        assertEquals(30, server.devices.map { it.name }.toSet().size)
        assertEquals(30, server.updates.map { it.first }.toSet().size)
        assertEquals(1, followUps)
    }

    @Test
    fun fortyOfFortyOneDueValuesGoInOneRun() {
        limits = RunLimits(creations = 100)
        choose(41)
        run()
        assertEquals(40, server.updates.size)
        run()
        assertEquals(41, server.updates.map { it.first }.toSet().size)
    }

    private fun run(force: Boolean = false, on: Server = server, list: List<ServerInfo> = servers) = SensorRun(
        store, list, { on }, reader(), "Model", { paused }, { now }, Random(1),
        limits = limits, elapsed = { ticks }, followUp = { followUps++ }, onWifi = { wifi },
        retryLater = { retries++ }, needs = { needs(it) }, phoneFacts = { facts },
        home = if (!asksHome) null else { server, ask ->
            RunHome(server.homeKey, ask, cached = { null }, elapsed = { now }, answers = HomeAnswers())
        },
        address = {
            lookups++
            verdict
        },
    ).also { ran = it }.run(force)

    private lateinit var ran: SensorRun

    @Test
    fun aRunTellsWhatItSentAndHowItEnded() {
        run()
        assertEquals(SensorResult.OK.name, ran.outcome)
        assertEquals(3, ran.due)
        assertEquals(3, ran.sent)
        now += 60_000
        run()
        assertEquals(0, ran.due)
        assertEquals(0, ran.sent)
        store.setOn(false)
        run()
        assertEquals(RunEnd.NO_SENSORS, ran.outcome)
    }

    /** Makes FREE_STORAGE stand for a location sensor, of which there is none yet. */
    private fun locationSensor() {
        phone.free = 5_000_000_000L
        store.setChoice(PhoneSensor.FREE_STORAGE, true)
        needs = { SensorNeeds(location = it == PhoneSensor.FREE_STORAGE) }
    }

    private fun consent() = store.setConsent(Consent(SensorGate.CONSENT_VERSION, "h", "Home", now))

    @Test
    fun aBlockedSensorHasNoDeviceIsNotReadAndKeepsItsChoice() {
        locationSensor()
        run()
        assertEquals(3, server.devices.size)
        assertEquals(0, phone.freeReads)
        assertEquals(0, server.count("origin"))
        assertTrue(store.state()!!.chosen(PhoneSensor.FREE_STORAGE))
        assertEquals(SensorResult.OK, store.state()!!.lastResult)
        consent()
        verdict = AddressVerdict.NOT_SECURE
        run()
        assertEquals(3, server.devices.size)
        assertEquals(0, phone.freeReads)
        verdict = AddressVerdict.SAFE
        run()
        assertEquals(4, server.devices.size)
        assertEquals(4, updated().size)
    }

    @Test
    fun anAddressIsLookedUpOncePerPhaseAndOnceMoreBeforeEachSend() {
        locationSensor()
        store.setChoice(PhoneSensor.BATTERY_LEVEL, true)
        needs = { SensorNeeds(location = it == PhoneSensor.FREE_STORAGE || it == PhoneSensor.BATTERY_LEVEL) }
        consent()
        run()
        // making the devices, reading, and each of the two values
        assertEquals(4, lookups)
    }

    @Test
    fun aPermissionLostBetweenTwoRequestsStopsTheValue() {
        locationSensor()
        consent()
        run()
        val private = idx(PhoneSensor.FREE_STORAGE)
        now += 60_000
        allDue()
        server.updates.clear()
        server.onCall = { if (it.startsWith("update ")) facts = facts.copy(background = false) }
        run(force = true)
        assertEquals(3, updated().size)
        assertFalse(private in updated())
    }

    @Test
    fun aPrivateValueGoesOnlyToTheAddressWhichWasChecked() {
        locationSensor()
        consent()
        run()
        val private = idx(PhoneSensor.FREE_STORAGE)
        now += 60_000
        allDue()
        server.updates.clear()
        // the phone moves to the other address right after it was asked for
        var moves = 0
        server.onCall = { if (it == "origin") server.address = "http://elsewhere${moves++}:80" }
        run(force = true)
        assertEquals(3, updated().size)
        assertFalse(private in updated())
    }

    private fun idx(sensor: PhoneSensor) = server.device(sensor).idx

    private fun updated() = server.updates.map { it.first }.toSet()

    /** So that each value is due again, also a switch or a text. */
    private fun allDue() = store.update(home, servers) { record ->
        record.copy(devices = record.devices.mapValues { it.value.copy(sent = null) })
    }

    @Test
    fun anAddressWhichChangedSkipsOnlyThatValue() {
        run()
        now += 60_000
        allDue()
        server.updates.clear()
        server.fail = "update ${idx(PhoneSensor.BATTERY_LEVEL)}" to DeviceFailure.ADDRESS_CHANGED
        run(force = true)
        assertEquals(2, updated().size)
        assertEquals(SensorResult.OK, store.state()!!.lastResult)
        assertEquals(SensorResult.OK.name, ran.outcome)
        // still due
        server.fail = null
        server.updates.clear()
        run()
        assertEquals(setOf(idx(PhoneSensor.BATTERY_LEVEL)), updated())
    }

    @Test
    fun aRunInWhichOnlyTheAddressChangedIsNotSaidToHaveSent() {
        run()
        now += 60_000
        // only one value is due
        store.update(home, servers) { record ->
            record.changed(PhoneSensor.BATTERY_LEVEL) { it.copy(sent = null) }
        }
        server.fail = "update ${idx(PhoneSensor.BATTERY_LEVEL)}" to DeviceFailure.ADDRESS_CHANGED
        run()
        assertEquals(0, ran.sent)
        assertEquals(RunEnd.INTERRUPTED, ran.outcome)
    }

    @Test
    fun aRunSaysWhenTheGateKeptSomeBack() {
        run()
        assertEquals(false, ran.partHeld)
        // no consent yet
        locationSensor()
        now += 60_000
        run()
        assertEquals(true, ran.partHeld)
        consent()
        run()
        assertEquals(false, ran.partHeld)
    }

    @Test
    fun aServerErrorWhileHidingStillLetsTheValuesGo() {
        server.broken += listOf("icon ", "unused ")
        run()
        assertEquals(3, updated().size)
        assertEquals(SensorResult.OK, store.state()!!.lastResult)
    }

    @Test
    fun aDeviceWhichTheServerFailsForIsSkippedAndWaitsLonger() {
        run()
        val bad = idx(PhoneSensor.BATTERY_LEVEL)
        server.broken += "update $bad"
        fun again(after: Long): Boolean {
            now += after
            allDue()
            server.calls.clear()
            server.updates.clear()
            run(force = true)
            return server.count("update $bad") == 1
        }
        assertTrue(again(60_000))
        assertEquals(2, updated().size)
        assertEquals(SensorResult.OK, store.state()!!.lastResult)
        val minute = 60_000L
        assertFalse(again(9 * minute))
        assertTrue(again(minute))
        assertFalse(again(59 * minute))
        assertTrue(again(minute))
        server.broken.clear()
        assertTrue(again(360 * minute))
        assertTrue(again(minute))
    }

    @Test
    fun threeServerErrorsInARowEndTheRunAndTheOthersGetTheirTurn() {
        choose(5)
        run()
        val all = server.devices.map { it.idx }
        server.broken += "update "
        now += 60_000
        allDue()
        server.calls.clear()
        run(force = true)
        assertEquals(3, server.count("update "))
        assertEquals(SensorResult.NO_CONNECTION, store.state()!!.lastResult)
        assertEquals(1, retries)
        server.broken.clear()
        server.updates.clear()
        now += 60_000
        allDue()
        run(force = true)
        assertEquals(2, updated().size)
        assertTrue(all.containsAll(updated()))
        assertEquals(SensorResult.OK, store.state()!!.lastResult)
    }

    private fun only(vararg sensors: PhoneSensor) =
        PhoneSensor.values().forEach { store.setChoice(it, it in sensors) }

    private fun refusals(sensor: PhoneSensor) = record().devices.getValue(sensor).refusals

    @Test
    fun oneBrokenDeviceIsNotASilentServer() {
        phone.free = 5_000_000_000L
        only(PhoneSensor.BATTERY_LEVEL, PhoneSensor.CHARGING, PhoneSensor.CONNECTION, PhoneSensor.FREE_STORAGE)
        run()
        val bad = server.device(PhoneSensor.BATTERY_LEVEL).idx
        val healthy = server.device(PhoneSensor.FREE_STORAGE).idx
        server.broken += "update $bad"
        phone.level = 50
        repeat(4) {
            now += 25 * 60 * 60_000L
            // the others went recently, so only the broken one is due
            store.update(home, servers) { record ->
                record.copy(devices = record.devices.mapValues { (sensor, device) ->
                    val sent = device.sent!!
                    if (sensor == PhoneSensor.BATTERY_LEVEL) device
                    else device.copy(sent = Sent(sent.nvalue, sent.svalue, now))
                })
            }
            server.calls.clear()
            run()
            assertEquals(SensorResult.OK, result())
            assertEquals(listOf("update $bad", "update $healthy"), server.calls.filter { it.startsWith("update ") })
            assertFalse(record().silent)
        }
        assertEquals(4, refusals(PhoneSensor.BATTERY_LEVEL))
        assertEquals(0, retries)
    }

    @Test
    fun withoutANumberNothingUnchangedIsSentAndTheWaitStaysShort() {
        only(PhoneSensor.CHARGING, PhoneSensor.CONNECTION)
        run()
        val bad = server.device(PhoneSensor.CHARGING).idx
        server.broken += "update $bad"
        fun charging(on: Boolean) = store.update(home, servers) { record ->
            val device = record.devices.getValue(PhoneSensor.CHARGING)
            record.changed(PhoneSensor.CHARGING) {
                it.copy(sent = if (on) device.sent else Sent(0, "", now))
            }
        }
        val sent = record().devices.getValue(PhoneSensor.CHARGING).sent!!
        charging(false)
        repeat(4) {
            now += 61 * 60_000
            server.calls.clear()
            run()
            assertEquals(listOf("update $bad"), server.calls.filter { it.startsWith("update ") })
            assertEquals(SensorResult.NO_CONNECTION, result())
        }
        assertEquals(SensorBackoff.SILENT_FAILURES, refusals(PhoneSensor.CHARGING))
        // while it waits, still not told well
        now += 60_000
        run()
        assertEquals(SensorResult.NO_CONNECTION, result())
        // the value went back to what the server has: nothing is waiting for it any more
        store.update(home, servers) { record -> record.changed(PhoneSensor.CHARGING) { it.copy(sent = sent) } }
        server.calls.clear()
        run()
        assertEquals(0, server.count("update "))
        assertEquals(SensorResult.OK, result())
    }

    @Test
    fun aServerWhichFailsAfterTakingAValueIsSilent() {
        choose(5)
        run()
        allDue()
        var taken = 0
        server.onCall = { if (it.startsWith("update ") && ++taken == 1) server.broken += "update " }
        now += 60_000
        run(force = true)
        assertEquals(SensorResult.NO_CONNECTION, result())
        assertTrue(record().silent)
    }

    @Test
    fun anOldValueOfTheCarIsNeverAProbe() {
        car[PhoneSensor.CAR_RANGE] = 210
        only(PhoneSensor.CHARGING, PhoneSensor.CAR_RANGE)
        run()
        val range = server.device(PhoneSensor.CAR_RANGE).idx
        // a silent record and nothing due
        store.update(home, servers) { it.copy(silent = true) }
        now += 61 * 60_000
        server.calls.clear()
        run()
        assertEquals(0, server.count("update "))
        // nor beside a device which the server fails for
        val charging = server.device(PhoneSensor.CHARGING).idx
        server.broken += "update $charging"
        store.update(home, servers) { record ->
            record.changed(PhoneSensor.CHARGING) { it.copy(sent = Sent(0, "", now)) }
        }
        now += 61 * 60_000
        server.calls.clear()
        run()
        assertEquals(listOf("update $charging"), server.calls.filter { it.startsWith("update ") })
        assertEquals(0, server.count("update $range"))
    }

    @Test
    fun aSilentServerWithOnlyTheCarRecoversWithItsNextValue() {
        car[PhoneSensor.CAR_ODOMETER] = 1000
        only(PhoneSensor.CAR_ODOMETER)
        run()
        val odometer = server.device(PhoneSensor.CAR_ODOMETER).idx
        server.broken += "update $odometer"
        car[PhoneSensor.CAR_ODOMETER] = 1010
        now += 61 * 60_000
        run()
        assertTrue(record().silent)
        assertEquals(SensorResult.NO_CONNECTION, result())
        server.broken.clear()
        car[PhoneSensor.CAR_ODOMETER] = 1020
        now += 61 * 60_000
        server.calls.clear()
        run()
        assertEquals(listOf("update $odometer"), server.calls.filter { it.startsWith("update ") })
        assertEquals("1020", record().devices.getValue(PhoneSensor.CAR_ODOMETER).sent!!.svalue)
        assertFalse(record().silent)
        assertEquals(SensorResult.OK, result())
    }

    private val watchSensors = PhoneSensor.values().filter { it.watch }.toTypedArray()

    @Test
    fun theWatchIsAskedOnceInARunWhichMakesAndSendsItsDevices() {
        only(*watchSensors)
        run()
        assertEquals(4, server.devices.size)
        assertEquals(4, server.updates.size)
        assertEquals(1, watch.asked)
    }

    @Test
    fun theWatchIsNotLookedForWithoutAWatchSensor() {
        only(PhoneSensor.BATTERY_LEVEL)
        run()
        assertEquals(0, watch.looked)
        assertEquals(0, watch.asked)
    }

    @Test
    fun nothingOfAWatchWhichDoesNotAnswerIsSentNotEvenWhenForced() {
        only(*watchSensors)
        run()
        watch.reply = null
        now += 25 * 60 * 60_000L
        server.updates.clear()
        run(force = true)
        assertTrue(server.updates.isEmpty())
        assertEquals(WatchStatus.NO_REPLY, store.state()!!.watch)
    }

    @Test
    fun aWatchValueWhichDidNotChangeIsNotSentAgain() {
        only(*watchSensors)
        run()
        now += 25 * 60 * 60_000L
        server.updates.clear()
        run(force = true)
        assertTrue(server.updates.isEmpty())
        assertNull(store.state()!!.watch)
    }

    @Test
    fun onlyTheConnectionTellsThatTheWatchIsGone() {
        only(*watchSensors)
        run()
        watch.nodes = emptySet()
        now += 60_000
        server.updates.clear()
        run()
        assertEquals(listOf(server.device(PhoneSensor.WATCH_CONNECTED).idx), server.updates.map { it.first })
        assertEquals(WatchStatus.NO_WATCH, store.state()!!.watch)
    }

    /** A thousandth of a degree north is about 111 m. */
    private fun at(north: Double) = Fix(10.0 + north, 20.0, 10f, 0)

    @Test
    fun theSameAddressElsewhereIsNotLookedUpThereAgain() {
        only(PhoneSensor.ADDRESS)
        consent()
        fix = at(0.0)
        address = "Line"
        run()
        val sent = record().devices.getValue(PhoneSensor.ADDRESS).sent!!
        fix = at(0.002)
        now += 60_000
        geocoded = 0
        run()
        assertEquals(1, geocoded)
        assertEquals(1, server.updates.size)
        assertEquals(sent.at, record().devices.getValue(PhoneSensor.ADDRESS).sent!!.at)
        now += 60_000
        run()
        assertEquals(1, geocoded)
    }

    @Test
    fun onlyTheAddressAndASilentServerCanStillClear() {
        only(PhoneSensor.ADDRESS)
        consent()
        fix = at(0.0)
        address = "Line"
        run()
        server.broken += "update "
        fix = at(0.002)
        address = "Other"
        now += 60_000
        run()
        assertEquals(SensorResult.NO_CONNECTION, result())
        // back where the server's address is from
        fix = at(0.0)
        now += 60_000
        run()
        assertEquals(SensorResult.OK, result())
    }

    @Test
    fun aRefusedPasswordIsTriedOnceWhenHomeIsAsked() {
        asksHome = true
        only(PhoneSensor.DISTANCE_HOME)
        consent()
        fix = at(0.0)
        server.fail = "home" to DeviceFailure.SIGN_IN
        run()
        assertEquals(listOf("home"), server.calls.filter { it != "origin" })
        assertEquals(SensorResult.SIGN_IN, result())
        assertEquals(1, record().authFailures)
    }

    private fun atHomeWanted() {
        asksHome = true
        only(PhoneSensor.DISTANCE_HOME)
        consent()
        fix = at(0.0)
    }

    private fun homeQuestions() = server.calls.filter { it == "home" || it == "forecastHome" }

    private fun distance() = record().devices[PhoneSensor.DISTANCE_HOME]?.sent?.svalue

    @Test
    fun aServerWithoutALocationInItsConfigurationIsAskedForTheForecastOne() {
        atHomeWanted()
        server.forecast = Position(10.0, 20.0)
        run()
        assertEquals(listOf("home", "forecastHome"), homeQuestions())
        assertEquals("0.0", distance())
        assertFalse(store.state()!!.noHome)
    }

    @Test
    fun theLocationInTheConfigurationIsEnough() {
        atHomeWanted()
        server.configHome = Position(10.0, 20.0)
        run()
        assertEquals(listOf("home"), homeQuestions())
        assertEquals("0.0", distance())
    }

    @Test
    fun aRefusedOrUnknownForecastQuestionLeavesHomeUnknownAndNoFailedRun() {
        for (failure in listOf(DeviceFailure.FORBIDDEN, DeviceFailure.REJECTED)) {
            atHomeWanted()
            // one which needs no home, so that there is something to send
            only(PhoneSensor.DISTANCE_HOME, PhoneSensor.COORDINATES)
            server.fail = "forecastHome" to failure
            server.calls.clear()
            run()
            assertEquals(listOf("home", "forecastHome"), homeQuestions())
            assertFalse(store.state()!!.noHome)
            assertEquals(SensorResult.OK, result())
        }
    }

    @Test
    fun anUnknownHomeDoesNotKeepSayingThatNoneIsSet() {
        atHomeWanted()
        run()
        assertTrue(store.state()!!.noHome)
        server.fail = "forecastHome" to DeviceFailure.FORBIDDEN
        run()
        assertFalse(store.state()!!.noHome)
    }

    @Test
    fun aRefusedSignInAtTheForecastQuestionIsTriedOnce() {
        atHomeWanted()
        server.fail = "forecastHome" to DeviceFailure.SIGN_IN
        run()
        assertEquals(SensorResult.SIGN_IN, result())
        assertEquals(1, record().authFailures)
    }

    @Test
    fun nothingMoreIsAskedAboutHomeWhenTheSensorWasSwitchedOffMeanwhile() {
        atHomeWanted()
        server.onCall = { if (it == "home") store.setChoice(PhoneSensor.DISTANCE_HOME, false) }
        run()
        assertEquals(listOf("home"), homeQuestions())
    }

    @Test
    fun aLookUpWhichKeepsFailingIsTold() {
        fun outcome(outcome: AddressLookup) = store.addressLookup(outcome)
        store.setChoice(PhoneSensor.ADDRESS, true)
        repeat(2) { outcome(AddressLookup.FAILED) }
        assertFalse(store.state()!!.noAddress)
        outcome(AddressLookup.FAILED)
        assertTrue(store.state()!!.noAddress)
        outcome(AddressLookup.FOUND)
        assertFalse(store.state()!!.noAddress)
        outcome(AddressLookup.MISSING)
        assertTrue(store.state()!!.noAddress)
        store.setChoice(PhoneSensor.ADDRESS, false)
        assertFalse(store.state()!!.noAddress)
    }

    @Test
    fun aRunInWhichNothingGotThroughIsNotAGoodOne() {
        store.setChoice(PhoneSensor.CHARGING, false)
        store.setChoice(PhoneSensor.CONNECTION, false)
        run()
        server.broken += "update "
        now += 60_000
        run(force = true)
        assertEquals(SensorResult.NO_CONNECTION, store.state()!!.lastResult)
    }

    @Test
    fun aServerWhichTakesNothingIsNeverSaidToBeWell() {
        run()
        val good = store.state()!!
        server.broken += "update "
        repeat(6) {
            now += 60_000
            allDue()
            run()
            assertEquals(SensorResult.NO_CONNECTION, store.state()!!.lastResult)
        }
        assertEquals(good.lastOkAt, store.state()!!.lastOkAt)
        assertEquals(good.heard, store.state()!!.heard)
        // no device waits longer than an hour while nothing gets through
        val devices = store.record(home, servers)!!.devices.values
        assertTrue(devices.all { it.refusals <= SensorBackoff.SILENT_FAILURES })
        // all of them wait, and still one is tried
        server.calls.clear()
        now += 60_000
        run()
        assertEquals(1, server.calls.count { it.startsWith("update ") })
        assertEquals(SensorResult.NO_CONNECTION, store.state()!!.lastResult)

        server.broken.clear()
        server.updates.clear()
        followUps = 0
        now += 60_000
        run()
        assertEquals(1, server.updates.size)
        assertEquals(1, followUps)
        assertEquals(SensorResult.OK, store.state()!!.lastResult)
        now += 60_000
        run()
        assertEquals(3, updated().size)
    }

    @Test
    fun aValueWhichTheGateKeepsBackIsNotAGoodRun() {
        locationSensor()
        free.filter { it != PhoneSensor.FREE_STORAGE }.forEach { store.setChoice(it, false) }
        consent()
        run()
        val good = store.state()!!
        verdict = AddressVerdict.NOT_HOME
        now += 60 * 60_000
        run()
        assertEquals(good.lastOkAt, store.state()!!.lastOkAt)
        // held back, not missing: no overdue warning
        assertEquals(now, store.state()!!.heard.wall)
    }

    @Test
    fun aRunWhichTheGateHoldsBackIsNotToldAsNothingNew() {
        locationSensor()
        free.filter { it != PhoneSensor.FREE_STORAGE }.forEach { store.setChoice(it, false) }
        consent()
        verdict = AddressVerdict.NOT_HOME
        now += 60_000
        run()
        assertEquals(RunEnd.HELD_BACK, ran.outcome)
    }

    @Test
    fun anAddressWhichChangedAtAReadEndsTheRunAsInterrupted() {
        run()
        now += 60_000
        server.fail = "read" to DeviceFailure.ADDRESS_CHANGED
        run()
        assertEquals(0, ran.sent)
        assertEquals(RunEnd.INTERRUPTED, ran.outcome)
    }

    @Test
    fun aRunWhichEndsOnTheWayIsToldAsInterrupted() {
        server.onCall = { if (it.startsWith("update ")) store.setOn(false) }
        run()
        assertEquals(1, server.updates.size)
        assertEquals(RunEnd.INTERRUPTED, ran.outcome)
    }

    @Test
    fun devicesWhichAreThereAreSentToWhenNoOtherCanBeMade() {
        run()
        choose(8)
        server.broken += "createDevice"
        server.updates.clear()
        now += 60_000
        allDue()
        run()
        assertEquals(3, updated().size)
        assertEquals(SensorResult.FAILED, store.state()!!.lastResult)
    }

    @Test
    fun aDeviceWhichCannotBeMadeForAServerErrorDoesNotStopTheOthers() {
        var made = 0
        server.onCall = {
            if (it == "createDevice" && ++made == 1) {
                server.devices.removeAt(server.devices.lastIndex)
                throw DeviceException(DeviceFailure.SERVER_ERROR)
            }
        }
        run()
        assertEquals(2, server.devices.size)
        assertEquals(2, updated().size)
        assertEquals(SensorResult.FAILED, store.state()!!.lastResult)
        now += 60 * 60_000
        run()
        assertEquals(3, server.devices.size)
    }

    @Test
    fun threeBrokenDevicesWhichAreTheOnlyOnesDueDoNotMakeTheServerSilent() {
        phone.free = 5_000_000_000L
        store.setChoice(PhoneSensor.FREE_STORAGE, true)
        run()
        val broken = listOf(PhoneSensor.BATTERY_LEVEL, PhoneSensor.CHARGING, PhoneSensor.CONNECTION)
        broken.forEach { server.broken += "update ${idx(it)}" }
        // so that the three differ from what was sent, and the fourth does not
        broken.forEach { sensor ->
            store.update(servers[0], servers) { record -> record.changed(sensor) { it.copy(sent = null) } }
        }
        server.updates.clear()
        now += 60_000
        run()
        assertEquals(setOf(idx(PhoneSensor.FREE_STORAGE)), updated())
        assertEquals(SensorResult.OK, store.state()!!.lastResult)
        assertTrue(!record().silent)
        assertEquals(0, retries)
    }

    @Test
    fun threeServerErrorsInARowEndTheMaking() {
        choose(5)
        server.broken += "createDevice"
        run()
        assertEquals(3, server.count("createDevice"))
        assertEquals(SensorResult.FAILED, store.state()!!.lastResult)
    }

    @Test
    fun whatTellsAboutTheConnectionDoesNotWaitForWiFi() {
        store.setOptions(PhoneSensor.CONNECTION, SensorOptions(wifiOnly = true))
        wifi = false
        run()
        assertEquals(3, updated().size)
    }

    @Test
    fun aRunWithNothingToSendIsNotAMissingOne() {
        free.forEach { store.setChoice(it, false) }
        now += 24 * 60 * 60_000L
        run()
        assertEquals(now, store.state()!!.heard.wall)
        assertTrue(server.calls.isEmpty())
    }

    @Test
    fun aSensorForWiFiOnlyWaitsForIt() {
        run()
        store.setOptions(PhoneSensor.BATTERY_LEVEL, SensorOptions(wifiOnly = true))
        server.updates.clear()
        wifi = false
        now += 60_000
        run(force = true)
        assertTrue(server.updates.none { it.second == "0|80" })
        server.updates.clear()
        wifi = true
        now += 60_000
        run(force = true)
        assertTrue(server.updates.any { it.second == "0|80" })
    }

    @Test
    fun noDeviceIsMadeForASensorWhichWaitsForWiFi() {
        store.setOptions(PhoneSensor.BATTERY_LEVEL, SensorOptions(wifiOnly = true))
        wifi = false
        run()
        assertEquals(2, server.devices.size)
        wifi = true
        run()
        assertEquals(3, server.devices.size)
    }

    @Test
    fun whatIsOverTheUpdateLimitFollowsInTheNextRun() {
        limits = RunLimits(updates = 2)
        run()
        assertEquals(listOf("0|80", "1|"), server.updates.map { it.second })
        assertEquals(SensorResult.OK, result())
        server.updates.clear()
        now += 60_000
        run()
        assertEquals(listOf("0|Wi-Fi"), server.updates.map { it.second })
        assertEquals(0, followUps)
    }

    @Test
    fun sendNowHasNoUpdateLimit() {
        limits = RunLimits(updates = 1)
        run(force = true)
        assertEquals(3, server.updates.size)
    }

    @Test
    fun devicesOverTheLimitAreMadeByARunWhichFollows() {
        limits = RunLimits(creations = 2)
        run()
        assertEquals(2, server.devices.size)
        assertEquals(2, server.updates.size)
        assertEquals(1, followUps)
        assertEquals(SensorResult.OK, result())
        run()
        assertSetUpOnce()
        assertEquals(3, server.updates.size)
        assertEquals(1, followUps)
    }

    @Test
    fun aRunOutOfTimeStopsAndTheNextOneGoesOn() {
        limits = RunLimits(millis = 100)
        server.onCall = { if (it == "createDevice") ticks += 60 }
        run()
        assertEquals(2, server.devices.size)
        assertEquals(0, server.updates.size)
        assertEquals(SensorResult.OK, result())
        assertEquals(0, followUps)
        server.onCall = {}
        run()
        assertSetUpOnce()
        assertEquals(3, server.updates.size)
    }

    @Test
    fun changedValuesGoFirstAndAHeartbeatWaitsNoLongerThanTwice() {
        fun order(vararg waiting: Pair<SendPlan.Due, Long>, now: Long) =
            RunLimits().order(waiting.toList(), { it.first }, { it.second }, now).map { it.second }
        val changed = SendPlan.Due.CHANGED
        val heartbeat = SendPlan.Due.HEARTBEAT
        val at = 10 * SendPlan.HEARTBEAT_MS
        assertEquals(
            listOf(at - 5, at - 1, at - SendPlan.HEARTBEAT_MS),
            order(heartbeat to at - SendPlan.HEARTBEAT_MS, changed to at - 1, changed to at - 5, now = at),
        )
        val long = at - 2 * SendPlan.HEARTBEAT_MS
        assertEquals(listOf(long, at - 5), order(changed to at - 5, heartbeat to long, now = at))
    }

    private fun record() = store.record(home, servers)!!
    private fun result() = store.state()!!.lastResult
    private fun code() = store.state()!!.installCode!!
    private fun foreignName() = "Phone sensors: Old [zzzzzz]"

    /** Nothing was made twice, and each sensor writes to its own device. */
    private fun assertSetUpOnce() {
        assertEquals(1, server.hardware.size)
        assertEquals(free.map { "Pixel ${it.deviceLabel}" }, server.devices.map { it.name })
        for (sensor in free) assertEquals(server.device(sensor).idx, record().devices.getValue(sensor).ref!!.idx)
    }

    @Test
    fun theFirstRunMakesTheDevicesAndSends() {
        run()
        assertSetUpOnce()
        assertEquals(listOf("0|80", "1|", "0|Wi-Fi"), server.updates.map { it.second })
        assertEquals(SensorResult.OK, result())

        server.calls.clear()
        server.updates.clear()
        now += 60_000
        phone.level = 79
        run()
        assertEquals(listOf("read", "update ${server.device(PhoneSensor.BATTERY_LEVEL).idx}"), server.calls)
    }

    @Test
    fun aSwitchWhichWasChangedOnTheServerIsSetBackOnce() {
        run()
        val charging = server.device(PhoneSensor.CHARGING)
        val connection = server.device(PhoneSensor.CONNECTION)
        charging.status = "Off"
        // what a text shows is not compared: the server may have cleaned it
        connection.status = "Off"
        server.updates.clear()
        now += 60_000
        run()
        assertEquals(listOf(charging.idx to "1|"), server.updates)

        server.updates.clear()
        run()
        charging.status = null
        run()
        charging.status = "Set Level: 50 %"
        run()
        assertTrue(server.updates.isEmpty())
    }

    @Test
    fun anOldSwitchOfTheCarIsNotSetBackWhenItWasTappedOnTheServer() {
        car[PhoneSensor.CAR_LOW_ENERGY] = 0
        only(PhoneSensor.CAR_LOW_ENERGY)
        run()
        server.device(PhoneSensor.CAR_LOW_ENERGY).status = "On"
        server.updates.clear()
        now += 60_000
        run()
        assertTrue(server.updates.isEmpty())
    }

    @Test
    fun sendNowRepeatsNumbersButNeverASwitchOrAText() {
        run()
        server.updates.clear()
        run(force = true)
        assertEquals(listOf("0|80"), server.updates.map { it.second })
    }

    @Test
    fun aDeathAfterAnyRequestLeadsToNoSecondDevice() {
        for (at in 1..20) {
            setUpAgain()
            server.dieAtCall = at
            try {
                run()
            } catch (e: Died) {
                // as meant
            }
            server.dieAtCall = 0
            run()
            assertSetUpOnce()
            assertNotUsed()
        }
    }

    @Test
    fun aDeathAfterAnyStoredStepLeadsToNoSecondDevice() {
        for (at in 1..30) {
            setUpAgain()
            prefs.dieAtWrite = prefs.writes + at
            try {
                run()
            } catch (e: Died) {
                // as meant
            }
            prefs.dieAtWrite = 0
            run()
            assertSetUpOnce()
            assertNotUsed()
        }
    }

    private fun assertNotUsed() {
        assertTrue(server.devices.none { it.used })
        assertEquals(30, server.device(PhoneSensor.CHARGING).icon)
    }

    /** The requests which change how a device is listed. */
    private fun listing() = server.calls.filter { it.startsWith("icon ") || it.startsWith("unused ") }

    private fun pendingHide() = record().devices.values.any { it.hide }

    @Test
    fun aNewDeviceIsMadeNotUsedOnceBeforeItsFirstValue() {
        run()
        assertNotUsed()
        val charging = server.device(PhoneSensor.CHARGING).idx
        assertEquals("Pixel Charging", server.device(PhoneSensor.CHARGING).name)
        for (device in server.devices) {
            val unused = server.calls.indexOf("unused ${device.idx}")
            assertTrue(unused >= 0 && unused < server.calls.indexOf("update ${device.idx}"))
        }
        assertEquals(listOf("icon $charging"), server.calls.filter { it.startsWith("icon") })
        assertTrue(server.calls.indexOf("icon $charging") < server.calls.indexOf("unused $charging"))
        assertEquals(false, pendingHide())

        // what the user chooses afterwards stays
        server.devices.forEach { it.used = true }
        server.calls.clear()
        now += 60_000
        phone.level = 50
        run(force = true)
        assertEquals(emptyList<String>(), listing())
        assertTrue(server.devices.all { it.used })
    }

    @Test
    fun aDeviceWhichWasThereAlreadyIsLeftAsItIs() {
        run()
        store.update(home, servers) { it.copy(devices = emptyMap()) }
        server.devices.forEach { it.used = true }
        server.calls.clear()
        run()
        assertSetUpOnce()
        assertEquals(emptyList<String>(), listing())
    }

    @Test
    fun aDeviceWhoseReplyWasLostIsStillMadeNotUsed() {
        server.onCall = { if (it == "createDevice") throw DeviceException(DeviceFailure.NO_CONNECTION) }
        run()
        server.onCall = {}
        now += 60 * 60_000L
        run()
        assertSetUpOnce()
        assertNotUsed()
    }

    @Test
    fun aLostRequestIsAskedAgainOnlyForADeviceWhichIsStillOurs() {
        server.fail = "unused" to DeviceFailure.FAILED
        run()
        assertEquals(3, server.updates.size)
        assertTrue(record().devices.values.all { it.hide })

        server.fail = null
        val battery = server.device(PhoneSensor.BATTERY_LEVEL)
        battery.hardwareIdx = 99
        server.hardware += 99 to "Other"
        server.calls.clear()
        run()
        assertTrue("unused ${battery.idx}" !in server.calls)
        assertEquals(2, server.calls.count { it.startsWith("unused ") })
        server.calls.clear()
        run()
        assertEquals(emptyList<String>(), listing())
    }

    @Test
    fun aRejectionIsNotAskedAgainAndDoesNotStopTheValues() {
        for (request in listOf("icon", "unused")) {
            setUpAgain()
            server.updates.clear()
            server.fail = request to DeviceFailure.REJECTED
            run()
            assertEquals(3, server.updates.size)
            assertEquals(false, pendingHide())
            assertEquals(SensorResult.OK, result())
            assertEquals(if (request == "icon") 0 else 3, server.devices.count { it.used })
        }
    }

    @Test
    fun a403OnMakingADeviceNotUsedEndsTheRunAndPauses() {
        for (request in listOf("icon", "unused")) {
            setUpAgain()
            server.updates.clear()
            server.fail = request to DeviceFailure.FORBIDDEN
            run()
            assertEquals(1, server.calls.count { it.startsWith(request) })
            assertEquals(0, server.updates.size)
            assertEquals(SensorResult.NO_SWITCH_RIGHTS, result())
            assertEquals(1, record().authFailures)
            assertEquals(false, pendingHide())
        }
    }

    /** The unused requests of a run fail, so every new device is left pending. */
    private fun leavePending() {
        server.fail = "unused" to DeviceFailure.FAILED
        run()
        server.fail = null
        server.calls.clear()
    }

    @Test
    fun aPendingHideIsDroppedAfterADay() {
        leavePending()
        now += 24 * 60 * 60_000L + 1
        run()
        assertEquals(emptyList<String>(), listing())
        assertEquals(false, pendingHide())
        assertTrue(server.devices.all { it.used })
    }

    @Test
    fun aPendingHideWithoutATimeIsDropped() {
        leavePending()
        store.update(home, servers) { record ->
            record.copy(devices = record.devices.mapValues { it.value.copy(hideAt = 0) })
        }
        run()
        assertEquals(emptyList<String>(), listing())
    }

    @Test
    fun anIconWhichGotThroughIsNotAskedAgain() {
        leavePending()
        run()
        assertEquals(0, server.calls.count { it.startsWith("icon ") })
        assertNotUsed()
    }

    @Test
    fun aDeviceForWhichTheUserPickedAnIconStaysUsed() {
        for (icon in listOf(5, 0)) {
            setUpAgain()
            leavePending()
            val charging = server.device(PhoneSensor.CHARGING)
            charging.icon = icon
            run()
            assertTrue(charging.used)
            assertTrue("unused ${charging.idx}" !in server.calls)
        }
    }

    @Test
    fun aDeviceWhichIsNotUsedAlreadyIsNotAskedAboutAgain() {
        leavePending()
        server.devices.forEach { it.used = false }
        run()
        assertEquals(emptyList<String>(), listing())
        assertEquals(false, pendingHide())
    }

    @Test
    fun aDeviceWhichWasNotMadeLeavesNothingToHide() {
        server.fail = "createDevice" to DeviceFailure.REJECTED
        run()
        assertEquals(false, pendingHide())
    }

    @Test
    fun everySwitchHasItsOwnIcon() {
        for (sensor in PhoneSensor.values()) {
            assertEquals(sensor.name, sensor.type.shape == DeviceShape.SWITCH, sensor.icon != null)
        }
    }

    private fun setUpAgain() {
        server.hardware.clear()
        server.devices.clear()
        server.calls.clear()
        prefs.value = null
        turnOn()
    }

    @Test
    fun aLostReplyLeadsToNoSecondDevice() {
        for (lost in listOf("addHardware", "createDevice")) {
            setUpAgain()
            server.onCall = { if (it == lost) throw DeviceException(DeviceFailure.NO_CONNECTION) }
            run()
            assertEquals(SensorResult.NO_CONNECTION, result())
            server.onCall = {}
            run()
            assertSetUpOnce()
        }
    }

    @Test
    fun hardwareOfAnotherInstallIsAskedAboutAndCanBeContinued() {
        server.hardware += 1 to foreignName()
        server.devices += Device(2, 1, "Old Battery level", "General", "Percentage")
        run()
        assertEquals(SensorResult.EXISTING_PHONE, result())
        assertEquals(0, server.count("add") + server.count("create") + server.count("update"))

        store.update(home, servers) { SensorActions.continueWith(it, it.found.single()) }
        run()
        assertEquals(1, server.hardware.size)
        assertEquals(3, server.devices.size)
        assertEquals(2, record().devices.getValue(PhoneSensor.BATTERY_LEVEL).ref!!.idx)
        assertEquals("Old Charging", server.devices[1].name)
        assertEquals(3, server.updates.size)
    }

    @Test
    fun addingAsANewPhoneLeavesTheOtherHardwareAlone() {
        server.hardware += 1 to foreignName()
        server.devices += Device(2, 1, "Pixel Battery level", "General", "Percentage")
        run()
        store.update(home, servers, SensorActions::addAsNewPhone)
        run()
        assertEquals(2, server.hardware.size)
        assertEquals(4, server.devices.size)
        assertTrue(server.updates.none { it.first == 2 })
    }

    @Test
    fun aDeletedDeviceIsOnlyMadeAgainWhenAsked() {
        run()
        server.devices.remove(server.device(PhoneSensor.CHARGING))
        run()
        assertEquals(2, server.devices.size)
        assertEquals(SensorResult.DEVICES_MISSING, result())
        assertEquals(DeviceProblem.MISSING, record().devices.getValue(PhoneSensor.CHARGING).problem)

        store.update(home, servers) { SensorActions.createAgain(it, PhoneSensor.CHARGING) }
        run()
        assertEquals(3, server.devices.size)
        assertEquals(SensorResult.OK, result())
    }

    /** The database was restored: the user's own things now have the stored numbers. */
    @Test
    fun aRestoredServerGetsNothingWrittenOrCreatedInAForeignIdx() {
        run()
        server.hardware[0] = server.hardware[0].first to "Dummy"
        for (device in server.devices) device.name = "Kitchen"
        server.updates.clear()
        store.update(home, servers) { SensorActions.createAgain(it, PhoneSensor.CONNECTION) }
        val before = server.count("create") + server.count("add")
        phone.level = 10
        run(force = true)
        assertTrue(server.updates.isEmpty())
        assertEquals(before, server.count("create") + server.count("add"))
        assertEquals(SensorResult.HARDWARE_UNKNOWN, result())
    }

    @Test
    fun hardwareOfAnotherTypeGetsNoDevices() {
        run()
        server.hardwareType = 94
        store.update(home, servers) { SensorActions.createAgain(it, PhoneSensor.CONNECTION) }
        server.devices.remove(server.device(PhoneSensor.CONNECTION))
        run()
        assertEquals(2, server.devices.size)
        assertEquals(SensorResult.HARDWARE_UNKNOWN, result())
    }

    @Test
    fun renamedHardwareStillTakesANewDevice() {
        run()
        server.hardware[0] = server.hardware[0].first to "My phone"
        server.devices.remove(server.device(PhoneSensor.CONNECTION))
        store.update(home, servers) { SensorActions.createAgain(it, PhoneSensor.CONNECTION) }
        run()
        assertSetUpOnce()
        assertEquals(SensorResult.OK, result())
    }

    @Test
    fun aRefusedSignInWaitsLonger() {
        server.fail = "hardware" to DeviceFailure.SIGN_IN
        run()
        assertEquals(SensorResult.SIGN_IN, result())
        assertEquals(1, record().authFailures)
        server.calls.clear()
        now += 59 * 60_000
        run()
        assertTrue(server.calls.isEmpty())
        server.fail = null
        store.update(home, servers, SensorActions::tryAgain)
        run()
        assertSetUpOnce()
        assertEquals(0, record().authFailures)
    }

    @Test
    fun sendNowTriesAlsoDuringAPause() {
        server.fail = "hardware" to DeviceFailure.SIGN_IN
        run()
        server.fail = null
        run(force = true)
        assertSetUpOnce()
        assertEquals(0, record().authFailures)
    }

    @Test
    fun aFailureWhichIsNoRefusalDoesNotPause() {
        run()
        server.fail = "read" to DeviceFailure.FAILED
        repeat(3) { run() }
        assertEquals(SensorResult.FAILED, result())
        assertEquals(0, record().authFailures)
        server.fail = null
        server.updates.clear()
        phone.level = 50
        now += 31 * 60_000
        run()
        assertEquals(listOf("0|50"), server.updates.map { it.second })
    }

    @Test
    fun runUponRunWhichFailedIsSpacedOut() {
        run()
        server.fail = "read" to DeviceFailure.FAILED
        server.calls.clear()
        repeat(6) {
            now += 60_000
            run()
        }
        assertEquals(3, server.count("read"))
        now += 31 * 60_000
        run()
        assertEquals(4, server.count("read"))
        // from then on an hour
        now += 31 * 60_000
        run()
        assertEquals(4, server.count("read"))
        // a tap asks at once
        store.update(home, servers, SensorActions::tryAgain)
        run()
        assertEquals(5, server.count("read"))
        assertEquals(1, record().failedRuns)
        server.fail = null
        run()
        assertEquals(0, record().failedRuns)
    }

    @Test
    fun aRunWhichAsksNothingKeepsWhatWasTold() {
        val silent = PhoneSensor.values().first { reader().read(it) == null }
        PhoneSensor.values().forEach { store.setChoice(it, it == silent) }
        store.setResult(SensorResult.SIGN_IN, now)
        store.update(home, servers) { it.copy(authFailures = 1, failedAt = now - 2 * 60 * 60_000) }
        run()
        assertTrue(server.calls.isEmpty())
        assertEquals(SensorResult.SIGN_IN, result())
        assertEquals(1, record().authFailures)
    }

    /** A run which was refused, an hour ago. */
    private fun refusedSignIn() {
        run()
        server.fail = "read" to DeviceFailure.SIGN_IN
        run()
        assertEquals(1, record().authFailures)
        server.fail = null
        now += 61 * 60_000
        phone.level = 50
    }

    @Test
    fun aReadWhichGetsThroughDoesNotEndTheCountOfRefusedSignIns() {
        // a server which lets a guest read refuses only the values
        refusedSignIn()
        server.fail = "update" to DeviceFailure.SIGN_IN
        run()
        assertEquals(SensorResult.SIGN_IN, result())
        assertEquals(2, record().authFailures)
    }

    @Test
    fun aValueWhichGetsThroughEndsTheCountAtOnce() {
        refusedSignIn()
        store.setResult(SensorResult.NO_CONNECTION, now)
        var sent = 0
        server.onCall = { if (it.startsWith("update ") && ++sent == 1) {
            server.fail = "update" to DeviceFailure.NO_CONNECTION
        } }
        run(force = true)
        assertEquals(1, sent)
        assertEquals(0, record().authFailures)
    }

    @Test
    fun aSensorWithoutAValueCostsNoLists() {
        run()
        val silent = PhoneSensor.values().first { reader().read(it) == null }
        store.setChoice(silent, true)
        server.calls.clear()
        run()
        assertEquals(0, server.count("hardware"))
        assertEquals(0, server.count("all"))
        assertEquals(SensorResult.OK, result())
    }

    @Test
    fun aLostConnectionAsksForOneMoreRun() {
        run()
        assertEquals(0, retries)
        server.fail = "read" to DeviceFailure.NO_CONNECTION
        run()
        assertEquals(1, retries)
        server.fail = "read" to DeviceFailure.FAILED
        run()
        assertEquals(1, retries)
    }

    @Test
    fun anAccountWhichMayNotAddDevicesIsNotAskedAgain() {
        server.fail = "addHardware" to DeviceFailure.FORBIDDEN
        run()
        assertEquals(SensorResult.NO_RIGHTS, result())
        server.calls.clear()
        run()
        assertTrue(server.calls.isEmpty())
        assertEquals(SensorResult.NO_RIGHTS, result())
        server.fail = null
        store.update(home, servers, SensorActions::tryAgain)
        run()
        assertSetUpOnce()
    }

    @Test
    fun aRefusedDeviceEndsTheRunOnceAndTheOthersGoOn() {
        run()
        val battery = server.device(PhoneSensor.BATTERY_LEVEL).idx
        server.fail = "update $battery" to DeviceFailure.FORBIDDEN
        server.updates.clear()
        server.calls.clear()
        phone.level = 50
        run(force = true)
        assertEquals(listOf("read", "update $battery"), server.calls)
        assertEquals(DeviceProblem.FORBIDDEN, record().devices.getValue(PhoneSensor.BATTERY_LEVEL).problem)
        assertEquals(SensorResult.OK, result())
        assertEquals(0, record().authFailures)

        store.update(home, servers) { record ->
            record.changed(PhoneSensor.CONNECTION) { it.copy(sent = null) }
        }
        server.calls.clear()
        now += 30 * 60_000
        run()
        assertEquals(listOf("read", "update ${server.device(PhoneSensor.CONNECTION).idx}"), server.calls)
        assertEquals(DeviceProblem.FORBIDDEN, record().devices.getValue(PhoneSensor.BATTERY_LEVEL).problem)

        server.fail = null
        now += 31 * 60_000
        server.updates.clear()
        run()
        assertEquals("0|50", server.updates.first().second)
        assertNull(record().devices.getValue(PhoneSensor.BATTERY_LEVEL).problem)
    }

    @Test
    fun aRejectedUpdateGoesOnAndIsSentAgain() {
        run()
        val battery = server.device(PhoneSensor.BATTERY_LEVEL).idx
        server.fail = "update $battery" to DeviceFailure.REJECTED
        store.update(home, servers) { record -> record.changed(PhoneSensor.CONNECTION) { it.copy(sent = null) } }
        server.updates.clear()
        phone.level = 50
        run()
        assertEquals(listOf("0|Wi-Fi"), server.updates.map { it.second })
        assertNull(record().devices.getValue(PhoneSensor.BATTERY_LEVEL).sent)
    }

    @Test
    fun aTimeoutEndsTheRunWithoutAPause() {
        server.fail = "hardware" to DeviceFailure.NO_CONNECTION
        run()
        assertEquals(SensorResult.NO_CONNECTION, result())
        assertEquals(0, record().authFailures)
    }

    @Test
    fun turningOffOrASensorOffCountsAtTheNextRequest() {
        server.onCall = { if (it == "addHardware") store.setOn(false) }
        run()
        assertEquals(listOf("hardware", "addHardware"), server.calls)

        setUpAgain()
        server.onCall = { if (it == "createDevice") store.setChoice(PhoneSensor.CHARGING, false) }
        run()
        assertEquals(listOf("Pixel Battery level", "Pixel Connection type"), server.devices.map { it.name })
    }

    @Test
    fun nothingIsAskedWhileACodeIsAwaitedOrTheServerIsGone() {
        server.awaited = true
        run()
        assertEquals(SensorResult.SIGN_IN, result())
        run(list = emptyList())
        assertEquals(SensorResult.SERVER_GONE, result())
        assertTrue(server.calls.isEmpty())
    }

    @Test
    fun whatWasToldWithoutARequestIsClearedWithoutOne() {
        // the only chosen sensor cannot be read and has no device: these runs ask nothing
        PhoneSensor.values().forEach { store.setChoice(it, it == PhoneSensor.FREE_STORAGE) }
        run(list = emptyList())
        assertEquals(SensorResult.SERVER_GONE, result())
        run()
        assertEquals(null, result())
        server.awaited = true
        run()
        assertEquals(SensorResult.SIGN_IN, result())
        server.awaited = false
        run()
        assertEquals(null, result())
        assertTrue(server.calls.isEmpty())
    }

    @Test
    fun aValueWhichIsRedirectedDoesNotStopTheOthers() {
        run()
        server.redirected = idx(PhoneSensor.BATTERY_LEVEL)
        server.updates.clear()
        now += 60_000
        allDue()
        run()
        assertEquals(setOf(idx(PhoneSensor.CHARGING), idx(PhoneSensor.CONNECTION)), updated())
        assertEquals(SensorResult.REDIRECTED, result())
    }

    @Test
    fun aPositionWhichIsOnItsWayIsNotKeptForASensorTurnedOffMeanwhile() {
        store.setChoice(PhoneSensor.COORDINATES, true)
        fix = Fix(10.0, 20.0, 10f, 0)
        consent()
        run()
        val private = idx(PhoneSensor.COORDINATES)
        assertTrue(record().devices[PhoneSensor.COORDINATES]!!.sent != null)
        now += 60_000
        allDue()
        server.onCall = { if (it == "update $private") store.setChoice(PhoneSensor.COORDINATES, false) }
        run()
        assertEquals(null, record().devices[PhoneSensor.COORDINATES]!!.sent)
    }

    @Test
    fun whatTheOldServerSaidAboutHomeIsNotKeptAfterASwitch() {
        store.setChoice(PhoneSensor.DISTANCE_HOME, true)
        consent()
        homeAnswer = HomeAnswer(null)
        fix = Fix(10.0, 20.0, 10f, 0)
        server.onCall = { if (it.startsWith("update")) store.setServer("o", "Other") }
        run()
        assertTrue(!store.state()!!.noHome)
    }

    @Test
    fun nearTheEdgeOfHomeTheSwitchStaysAsItWas() {
        store.setChoice(PhoneSensor.AT_HOME, true)
        consent()
        homeAnswer = HomeAnswer(Position(10.0, 20.0))
        fix = Fix(10.01, 20.0, 10f, 0)
        run()
        assertEquals(0, record().devices[PhoneSensor.AT_HOME]!!.sent!!.nvalue)
        // 189 m: would be home if nothing was told before
        fix = Fix(10.0017, 20.0, 10f, 0)
        server.updates.clear()
        now += 60_000
        run()
        assertTrue(idx(PhoneSensor.AT_HOME) !in updated())
        fix = Fix(10.0, 20.0, 10f, 0)
        run()
        assertEquals(1, record().devices[PhoneSensor.AT_HOME]!!.sent!!.nvalue)
    }

    @Test
    fun withoutALocationInDomoticzNothingIsSentAndThatIsNoted() {
        store.setChoice(PhoneSensor.DISTANCE_HOME, true)
        consent()
        homeAnswer = HomeAnswer(null)
        fix = Fix(10.0, 20.0, 10f, 0)
        run()
        assertTrue(record().devices[PhoneSensor.DISTANCE_HOME]?.sent == null)
        assertTrue(store.state()!!.noHome)
        assertEquals(emptySet<PhoneSensor>(), store.state()!!.noPosition)
        homeAnswer = HomeAnswer(Position(10.0, 20.0))
        run()
        assertEquals("0.0", record().devices[PhoneSensor.DISTANCE_HOME]!!.sent!!.svalue)
        assertTrue(!store.state()!!.noHome)
    }

    @Test
    fun anAddressIsSentAgainOnlyAfterMoving100Metres() {
        store.setChoice(PhoneSensor.ADDRESS, true)
        consent()
        address = "Street 1"
        fix = Fix(10.0, 20.0, 10f, 0)
        run()
        assertEquals("10.00000, 20.00000", record().devices[PhoneSensor.ADDRESS]!!.sent!!.addressAt)
        // the house number flips while the phone lies still
        address = "Street 3"
        fix = Fix(10.0005, 20.0, 10f, 0)
        now += 60_000
        run()
        assertEquals("Street 1", record().devices[PhoneSensor.ADDRESS]!!.sent!!.svalue)
        assertEquals(emptySet<PhoneSensor>(), store.state()!!.noPosition)
        fix = Fix(10.002, 20.0, 10f, 0)
        run()
        assertEquals("Street 3", record().devices[PhoneSensor.ADDRESS]!!.sent!!.svalue)
    }

    @Test
    fun aRunWhichGetsNoPositionIsNoted() {
        store.setChoice(PhoneSensor.COORDINATES, true)
        consent()
        run()
        assertEquals(setOf(PhoneSensor.COORDINATES), store.state()!!.noPosition)
        fix = Fix(10.0, 20.0, 10f, 0)
        run()
        assertEquals(emptySet<PhoneSensor>(), store.state()!!.noPosition)
    }

    @Test
    fun premiumSensorsNeedPremiumNotBeingPaused() {
        store.setChoice(PhoneSensor.CHARGER, true)
        paused = true
        run()
        assertEquals(3, server.devices.size)
        paused = false
        run()
        assertEquals("Pixel Charger type", server.devices.last().name)
    }

    @Test
    fun damagedDataAsksNothing() {
        prefs.value = "{"
        run()
        assertTrue(server.calls.isEmpty())
    }

    @Test
    fun aRejectedCreateLeavesTheOtherDevicesGoingAndWaits() {
        run()
        store.setChoice(PhoneSensor.CHARGER, true)
        server.fail = "createDevice" to DeviceFailure.REJECTED
        server.updates.clear()
        phone.level = 50
        run()
        assertEquals(listOf("0|50"), server.updates.map { it.second })
        assertEquals(SensorResult.REFUSED, result())

        server.calls.clear()
        now += 30 * 60_000
        phone.level = 40
        run()
        assertEquals(listOf("read", "update ${server.device(PhoneSensor.BATTERY_LEVEL).idx}"), server.calls)
        assertEquals(SensorResult.REFUSED, result())

        server.fail = null
        now += 31 * 60_000
        run()
        assertEquals("Pixel Charger type", server.devices.last().name)
        assertEquals(SensorResult.OK, result())
    }

    @Test
    fun rejectedHardwareIsNotAskedForAgainAtOnce() {
        server.fail = "addHardware" to DeviceFailure.REJECTED
        run()
        assertEquals(SensorResult.REFUSED, result())
        server.calls.clear()
        now += 59 * 60_000
        run()
        assertTrue(server.calls.isEmpty())
        assertEquals(SensorResult.REFUSED, result())

        // then again, and longer after the second time
        now += 2 * 60_000
        run()
        assertEquals(1, server.count("addHardware"))
        server.calls.clear()
        now += 61 * 60_000
        run()
        assertTrue(server.calls.isEmpty())

        server.fail = null
        store.update(home, servers, SensorActions::tryAgain)
        run()
        assertSetUpOnce()
        assertEquals(0, record().hardwareRefusals)
    }

    @Test
    fun anAccountWhichMayNotAddAnExtraDeviceStillSends() {
        run()
        store.setChoice(PhoneSensor.CHARGER, true)
        server.fail = "createDevice" to DeviceFailure.FORBIDDEN
        server.updates.clear()
        phone.level = 50
        run()
        assertEquals(listOf("0|50"), server.updates.map { it.second })
        assertEquals(SensorResult.NO_RIGHTS, result())

        server.calls.clear()
        phone.level = 40
        run()
        assertEquals(listOf("read", "update ${server.device(PhoneSensor.BATTERY_LEVEL).idx}"), server.calls)
    }

    @Test
    fun aDeviceWhichCannotBeReadBackLeavesTheOthersGoing() {
        run()
        store.setChoice(PhoneSensor.CHARGER, true)
        server.onCall = { if (it == "createDevice") server.devices.last().hardwareIdx = 999 }
        server.hardware += 999 to "Other"
        server.updates.clear()
        phone.level = 50
        run()
        assertEquals(listOf("0|50"), server.updates.map { it.second })
        assertEquals(SensorResult.FAILED, result())
        server.calls.clear()
        run()
        assertEquals(0, server.count("create"))
    }

    @Test
    fun aDeviceWhichTheServerNeverListsIsNotMadeAgainAndAgain() {
        run()
        store.setChoice(PhoneSensor.CHARGER, true)
        server.onCall = { if (it == "createDevice") server.devices.last().hardwareIdx = 999 }
        server.hardware += 999 to "Other"
        run()
        repeat(3) {
            now += 25 * 60 * 60_000L
            server.calls.clear()
            run()
            assertEquals(0, server.count("create"))
            assertEquals(SensorResult.FAILED, result())
        }
        // also not after "Send now", which ends the pauses
        store.update(home, servers, SensorActions::tryAgain)
        run()
        assertEquals(4, server.devices.size)
        // turning it on again asks once more
        store.update(home, servers) { SensorActions.turnedOn(it, PhoneSensor.CHARGER) }
        run()
        assertEquals(5, server.devices.size)
    }

    @Test
    fun aDeviceWhichIsRefusedEveryTimeWaitsLongerEveryTime() {
        server.fail = "createDevice" to DeviceFailure.REJECTED
        run()
        now += 2 * 60 * 60_000L
        run()
        assertEquals(2, record().devices.getValue(PhoneSensor.BATTERY_LEVEL).refusals)
    }

    @Test
    fun noDeviceIsMadeForWhatThePhoneCannotTellNow() {
        store.setChoice(PhoneSensor.FREE_STORAGE, true)
        run()
        assertSetUpOnce()
        assertNull(record().devices[PhoneSensor.FREE_STORAGE])
        assertEquals(SensorResult.OK, result())
        phone.free = 5_000_000_000L
        run()
        assertEquals(4, server.devices.size)
        assertEquals("Pixel Free storage", server.devices.last().name)
    }

    /** As the previous version left it: the device and what is stored carry the former name. */
    private fun madeByThePreviousVersion() {
        store.setChoice(PhoneSensor.HEADPHONES, true)
        run()
        server.device(PhoneSensor.HEADPHONES).name = "Pixel Headphones"
        store.update(home, servers) { record ->
            record.changed(PhoneSensor.HEADPHONES) { it.copy(name = "Pixel Headphones") }
        }
        server.calls.clear()
        server.updates.clear()
    }

    private fun assertFormerDeviceKept(idx: Int) {
        assertEquals(4, server.devices.size)
        assertEquals("Pixel Headphones", server.devices.first { it.idx == idx }.name)
        assertEquals(idx, record().devices.getValue(PhoneSensor.HEADPHONES).ref!!.idx)
        assertEquals(0, server.count("create"))
    }

    @Test
    fun aDeviceWithItsFormerNameIsStillOursAndKeepsIt() {
        madeByThePreviousVersion()
        val idx = record().devices.getValue(PhoneSensor.HEADPHONES).ref!!.idx
        run()
        assertFormerDeviceKept(idx)
        assertEquals(SensorResult.OK, result())
    }

    @Test
    fun aDeviceWithItsFormerNameIsFoundAgainAfterAReinstall() {
        madeByThePreviousVersion()
        val idx = record().devices.getValue(PhoneSensor.HEADPHONES).ref!!.idx
        val code = code()
        prefs.value = null
        turnOn()
        prefs.value = org.json.JSONObject(prefs.value!!).put("code", code).toString()
        store.setChoice(PhoneSensor.HEADPHONES, true)
        run()
        assertFormerDeviceKept(idx)
        assertEquals(listOf(idx), server.updates.map { it.first }.filter { it == idx })
    }

    @Test
    fun aFormerNameWhichWasOnlyAskedForGivesADeviceWithTodaysName() {
        run()
        store.setChoice(PhoneSensor.HEADPHONES, true)
        store.update(home, servers) { it.with(PhoneSensor.HEADPHONES, StoredDevice("Pixel Headphones")) }
        run()
        assertEquals("Pixel Audio output connected", server.devices.last().name)
    }

    @Test
    fun ownHardwareWithoutARecordKeepsItsPhoneName() {
        run()
        val code = code()
        prefs.value = null
        turnOn()
        // the same install code, and another name than the hardware was made with
        prefs.value = org.json.JSONObject(prefs.value!!).put("code", code).put("phone", "Other").toString()
        run()
        assertSetUpOnce()
    }

    @Test
    fun anAccountWhichMayNotSendAnythingPausesTheServer() {
        server.fail = "update" to DeviceFailure.FORBIDDEN
        run()
        assertEquals(1, server.count("update"))
        assertEquals(SensorResult.NO_SWITCH_RIGHTS, result())
        server.calls.clear()
        now += 30 * 60_000
        run()
        assertTrue(server.calls.isEmpty())
        assertEquals(SensorResult.NO_SWITCH_RIGHTS, result())

        // another device gets its turn after the pause
        now += 31 * 60_000
        run()
        assertEquals(listOf("read", "update ${server.device(PhoneSensor.CHARGING).idx}"), server.calls)

        server.fail = null
        store.update(home, servers, SensorActions::tryAgain)
        run()
        assertEquals(3, server.updates.size)
        assertEquals(SensorResult.OK, result())
        assertTrue(record().accepted)
    }

    @Test
    fun aSignInOrNewSettingsEndThePause() {
        run()
        server.fail = "read" to DeviceFailure.SIGN_IN
        run()
        assertEquals(1, record().authFailures)
        assertEquals(false, SensorSignIn.reset(store, servers, "Elsewhere", false))
        assertEquals(1, record().authFailures)

        assertTrue(SensorSignIn.reset(store, servers, "Home", false))
        assertEquals(0, record().authFailures)
        assertTrue(record().accepted)

        assertTrue(SensorSignIn.reset(store, servers, "Home", true))
        assertEquals(false, record().accepted)
    }

    @Test
    fun aRenamedDeviceStaysKnownWhenTheHardwareIsRenamedLater() {
        run()
        server.device(PhoneSensor.BATTERY_LEVEL).name = "Battery"
        run()
        server.hardware[0] = server.hardware[0].first to "My phone"
        server.updates.clear()
        phone.level = 50
        run()
        assertEquals(listOf("0|50"), server.updates.map { it.second })
        assertEquals(SensorResult.OK, result())
    }

    @Test
    fun aRunWhichAnotherServerTookOverSaysNothing() {
        server.onCall = {
            if (it == "hardware") {
                store.setServer("o", "Office")
                throw DeviceException(DeviceFailure.NO_CONNECTION)
            }
        }
        run()
        assertNull(result())
    }

    /** Makes FREE_STORAGE stand for a health sensor, of which there is none yet. */
    private fun healthSensor() {
        phone.free = 5_000_000_000L
        store.setChoice(PhoneSensor.FREE_STORAGE, true)
        needs = { SensorNeeds(health = HealthKind.STEPS.takeIf { _ -> it == PhoneSensor.FREE_STORAGE }) }
    }

    @Test
    fun aHealthValueWaitsForItsOwnConsentAndASafeAddress() {
        healthSensor()
        home.remoteServerUrl = "http://home.example"
        // the location warning is another one
        consent()
        run()
        assertEquals(0, phone.freeReads)
        assertEquals(0, server.count("origin"))
        store.setHealthConsent(
            HealthGroup.ACTIVITY,
            HealthConsent(HealthConsent.VERSION, "h", "Home", now, SensorGate.hosts(home)),
        )
        // http away from home
        for (away in listOf(AddressVerdict.NOT_HOME, AddressVerdict.NOT_SECURE)) {
            verdict = away
            run()
            assertEquals(0, phone.freeReads)
            assertEquals(3, server.devices.size)
        }
        verdict = AddressVerdict.SAFE
        run()
        assertEquals(4, server.devices.size)
        assertEquals(4, updated().size)
    }

    @Test
    fun aHealthValueGoesOnlyToTheAddressWhichWasChecked() {
        healthSensor()
        store.setHealthConsent(HealthGroup.ACTIVITY, HealthConsent(HealthConsent.VERSION, "h", "Home", now))
        run()
        val private = idx(PhoneSensor.FREE_STORAGE)
        now += 60_000
        allDue()
        server.updates.clear()
        var moves = 0
        server.onCall = { if (it == "origin") server.address = "http://elsewhere${moves++}:80" }
        run(force = true)
        assertFalse(private in updated())
    }
}
