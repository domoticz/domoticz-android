package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticzapi.Containers.HardwareInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.Random

class SensorRemovalTest {
    private class Died : RuntimeException()

    private class Prefs : SensorPrefs {
        var value: String? = null
        override fun get(key: String) = value
        override fun put(key: String, value: String): Boolean {
            this.value = value
            return true
        }
    }

    private class Device(val idx: Int, var hardwareIdx: Int, var name: String)

    private class Server : VirtualDevices {
        /** idx to name and type */
        val hardware = LinkedHashMap<Int, Pair<String, Int>>()
        val devices = ArrayList<Device>()
        val calls = ArrayList<String>()
        var fail: Pair<String, DeviceFailure>? = null

        /** The call does what it was asked, and then the reply is lost or the process dies. */
        var lose: String? = null
        var dieAfter = 0
        var onCall: (String) -> Unit = {}

        private fun <T> call(name: String, effect: () -> T): T {
            calls += name
            fail?.let { if (name == it.first) throw DeviceException(it.second) }
            val result = effect()
            onCall(name)
            if (calls.size == dieAfter) throw Died()
            if (name == lose) throw DeviceException(DeviceFailure.NO_CONNECTION)
            return result
        }

        override fun signInAwaited() = false

        override fun home(): Position? = null
        override fun forecastHome(): Position? = null

        var administrator = true

        override fun admin() = administrator

        override fun hardware() = call("hardware") { hardware.map { HardwareInfo(it.key, it.value.first, it.value.second) } }

        override fun completeDevices(idx: List<Int>) = call("read") {
            devices.filter { idx.isEmpty() || it.idx in idx }.map {
                ListedDevice(it.idx, it.hardwareIdx, hardware[it.hardwareIdx]?.first.orEmpty(), it.name, "t", "s")
            }
        }

        override fun deleteDevice(idx: Int) = call("delete $idx") {
            devices.removeAll { it.idx == idx }
            Unit
        }

        override fun deleteHardware(idx: Int) = call("deleteHardware $idx") {
            hardware.remove(idx)
            devices.removeAll { it.hardwareIdx == idx }
            Unit
        }

        override fun devices(idx: List<Int>) = throw AssertionError("not the whole list")
        override fun allDevices() = throw AssertionError("not the whole list")
        override fun addHardware(name: String) = throw AssertionError()
        override fun createDevice(hardwareIdx: Int, name: String, type: SensorDeviceType) = throw AssertionError()
        override fun origin() = throw AssertionError()
        override fun update(idx: Int, value: SensorValue, origin: String?) = throw AssertionError()
        override fun setIcon(idx: Int, name: String, icon: Int) = throw AssertionError()
        override fun setUnused(idx: Int) = throw AssertionError()

        fun deletes() = calls.filter { it.startsWith("delete") }
    }

    private val prefs = Prefs()
    private val store = SensorStore(prefs)
    private val server = Server()
    private val home = ServerInfo().apply {
        serverName = "Home"
        setServerUniqueId("h")
    }
    private val servers = listOf(home)
    private val three = listOf(PhoneSensor.BATTERY_LEVEL, PhoneSensor.CHARGING, PhoneSensor.CONNECTION)

    /** Our hardware 1 with devices 11 to 13, another phone's hardware 2 with device 21, and device 31 elsewhere. */
    @Before
    fun setUp() {
        store.setOn(true)
        store.setServer("h", "Home")
        val code = store.installCode(Random(1))!!
        val name = SensorIdentity.hardwareName("Pixel", code)
        server.hardware[1] = name to 15
        server.hardware[2] = SensorIdentity.hardwareName("Tablet", "other1") to 15
        server.hardware[3] = "Zigbee" to 94
        server.devices += listOf(Device(11, 1, "a"), Device(12, 1, "b"), Device(13, 1, "c"))
        server.devices += listOf(Device(21, 2, "theirs"), Device(31, 3, "lamp"))
        store.update(home, servers) { record ->
            three.withIndex().fold(record.copy(hardwareName = name, hardwareIdx = 1)) { next, (i, sensor) ->
                next.with(sensor, StoredDevice("n$i", DeviceRef(11 + i, 1, "t", "s")))
            }
        }
    }

    private fun removal() = SensorRemoval(store, server, home, servers)
    private fun record() = store.record(home, servers)!!
    private fun removeAll() = removal().let { it.remove(it.plan(null)!!, null) }
    private fun idx() = server.devices.map { it.idx }

    @Test
    fun theQuestionNamesTheDevicesAsTheServerDoesAndChangesNothing() {
        server.devices[0].name = "Renamed"
        val plan = removal().plan(null)!!
        assertEquals(listOf("Renamed", "b", "c"), plan.devices.map { it.name })
        assertEquals(0, plan.unsure)
        assertTrue(server.deletes().isEmpty())
    }

    @Test
    fun theDevicesOfTheWatchGoAsThoseOfThePhone() {
        server.devices += Device(14, 1, "d")
        store.update(home, servers) {
            it.with(PhoneSensor.WATCH_CONNECTED, StoredDevice("n3", DeviceRef(14, 1, "t", "s")))
        }
        removeAll()
        assertEquals(listOf(21, 31), idx())
    }

    @Test
    fun ourDevicesAndTheEmptyHardwareGo() {
        val result = removeAll()
        assertEquals(RemovalEnd.DONE, result.end)
        assertEquals(3, result.removed)
        assertEquals(listOf("delete 11", "delete 12", "delete 13", "deleteHardware 1"), server.deletes())
        assertEquals(listOf(21, 31), idx())
        assertTrue(record().devices.isEmpty())
        assertNull(record().hardwareIdx)
    }

    @Test
    fun oneSensorLeavesTheRestAndTheHardware() {
        val removal = removal()
        removal.remove(removal.plan(PhoneSensor.CHARGING)!!, PhoneSensor.CHARGING)
        assertEquals(listOf("delete 12"), server.deletes())
        assertEquals(setOf(PhoneSensor.BATTERY_LEVEL, PhoneSensor.CONNECTION), record().devices.keys)
    }

    @Test
    fun aDeviceWhichIsNotProvenOursStays() {
        // moved into another phone's hardware, moved elsewhere, and the number given to another device
        server.devices[0].hardwareIdx = 2
        server.devices[1].hardwareIdx = 3
        server.devices.removeAt(2)
        server.devices += Device(13, 3, "new lamp")
        val plan = removal().plan(null)!!
        assertEquals(0, plan.devices.size)
        assertEquals(3, plan.unsure)
        removal().remove(plan, null)
        assertTrue(server.deletes().none { it.startsWith("delete ") })
        assertEquals(3, record().devices.size)
    }

    @Test
    fun aDeviceWhichChangesAfterTheQuestionStays() {
        val removal = removal()
        val plan = removal.plan(null)!!
        server.onCall = { if (it == "delete 11") server.devices.first { d -> d.idx == 12 }.hardwareIdx = 3 }
        val result = removal.remove(plan, null)
        // the hardware is empty then, as the device was moved out of it
        assertEquals(listOf("delete 11", "delete 13", "deleteHardware 1"), server.deletes())
        assertTrue(12 in idx())
        assertEquals(1, result.kept)
        assertEquals(2, result.removed)
    }

    @Test
    fun hardwareOfAnotherPhoneWhichWasContinuedWithIsLeft() {
        store.update(home, servers) { record ->
            record.copy(code = "other1").with(PhoneSensor.BATTERY_LEVEL, StoredDevice("theirs", DeviceRef(21, 2, "t", "s")))
        }
        removeAll()
        assertTrue("delete 21" !in server.calls)
        assertTrue("deleteHardware 2" !in server.calls)
        assertTrue(21 in idx())
    }

    @Test
    fun hardwareWhichIsNotVirtualIsLeft() {
        server.hardware[1] = server.hardware.getValue(1).first to 94
        removeAll()
        assertTrue(server.deletes().isEmpty())
    }

    @Test
    fun aNumberWhichTwoSensorsHoldIsNotDeleted() {
        store.update(home, servers) {
            it.with(PhoneSensor.CHARGING, StoredDevice("n", DeviceRef(11, 1, "t", "s")))
        }
        removeAll()
        assertTrue("delete 11" !in server.calls)
    }

    @Test
    fun aDeviceWhichIsGoneAlreadyIsForgottenWithoutADelete() {
        server.devices.removeAt(1)
        val removal = removal()
        val plan = removal.plan(null)!!
        assertEquals(listOf(11, 13), plan.devices.map { it.idx })
        assertEquals(listOf(12), plan.gone.map { it.idx })
        assertEquals(2, removal.remove(plan, null).removed)
        assertTrue("delete 12" !in server.calls)
        assertTrue(record().devices.isEmpty())
    }

    @Test
    fun aDeviceWhichCameBackAfterTheQuestionIsNotDeleted() {
        server.devices.removeAt(1)
        val removal = removal()
        val plan = removal.plan(null)!!
        server.devices += Device(12, 1, "b")
        removal.remove(plan, null)
        assertTrue("delete 12" !in server.calls)
        assertTrue(12 in idx())
    }

    @Test
    fun hardwareWithSomethingElseInItStays() {
        server.devices += Device(14, 1, "made by hand")
        removeAll()
        assertEquals(listOf("delete 11", "delete 12", "delete 13"), server.deletes())
        assertTrue(14 in idx())
        assertEquals(1, record().hardwareIdx)
    }

    @Test
    fun hardwareStaysWhenTheFullListIsEmpty() {
        server.devices.removeAll { it.hardwareIdx != 1 }
        removeAll()
        assertEquals(listOf("delete 11", "delete 12", "delete 13"), server.deletes())
        assertTrue(1 in server.hardware)
    }

    @Test
    fun anAnswerWithoutHardwareIsDoubtfulAndDeletesNothing() {
        val removal = removal()
        val plan = removal.plan(null)!!
        server.hardware.clear()
        assertNull(removal().plan(null))
        assertEquals(RemovalEnd.DOUBTFUL, removal.remove(plan, null).end)
        assertTrue(server.deletes().isEmpty())
        assertEquals(3, record().devices.size)
    }

    @Test
    fun aRefusalHalfwayStopsAndKeepsTheRest() {
        server.fail = "delete 12" to DeviceFailure.FORBIDDEN
        val result = removeAll()
        assertEquals(RemovalEnd.NO_RIGHTS, result.end)
        assertEquals(1, result.removed)
        assertEquals(listOf("delete 11", "delete 12"), server.deletes())
        assertEquals(setOf(PhoneSensor.CHARGING, PhoneSensor.CONNECTION), record().devices.keys)
    }

    @Test
    fun aListWhichCannotBeReadStopsEverything() {
        val removal = removal()
        val plan = removal.plan(null)!!
        server.fail = "read" to DeviceFailure.FAILED
        assertEquals(RemovalEnd.FAILED, removal.remove(plan, null).end)
        assertTrue(server.deletes().isEmpty())
    }

    @Test
    fun aLostReplyIsReadAgainAndStopsThere() {
        server.lose = "delete 11"
        val result = removeAll()
        assertEquals(RemovalEnd.NO_CONNECTION, result.end)
        assertEquals(1, result.removed)
        assertEquals(listOf("delete 11"), server.deletes())
        assertNull(record().devices[PhoneSensor.BATTERY_LEVEL])
        assertNotNull(record().devices[PhoneSensor.CHARGING])
    }

    @Test
    fun theProcessMayDieAfterAnyRequest() {
        val before = prefs.value
        val devices = ArrayList(server.devices)
        val hardware = LinkedHashMap(server.hardware)
        removeAll()
        val requests = server.calls.size
        for (die in 1..requests) {
            prefs.value = before
            server.devices.clear()
            server.devices += devices
            server.hardware.clear()
            server.hardware.putAll(hardware)
            server.calls.clear()
            server.dieAfter = die
            try {
                removeAll()
            } catch (e: Died) {
                // as when the app was closed
            }
            server.dieAfter = 0
            server.calls.clear()
            removeAll()
            assertEquals("died after $die", listOf(21, 31), idx())
            assertTrue("died after $die", record().devices.isEmpty())
            assertTrue("died after $die", 1 !in server.hardware)
            assertTrue("died after $die", server.hardware.keys.containsAll(listOf(2, 3)))
        }
    }

    @Test
    fun emptyHardwareWhichIsNotOursStays() {
        server.hardware[4] = SensorIdentity.hardwareName("Old", "other2") to 15
        server.hardware[5] = "Dummy" to 15
        removeAll()
        assertEquals(listOf("delete 11", "delete 12", "delete 13", "deleteHardware 1"), server.deletes())
        assertTrue(server.hardware.keys.containsAll(listOf(2, 3, 4, 5)))
    }

    @Test
    fun theQuestionSaysWhenTheHardwareGoesToo() {
        assertTrue(removal().plan(null)!!.entry)
        assertEquals(false, removal().plan(PhoneSensor.CHARGING)!!.entry)
        assertTrue(removeAll().entry)
    }

    @Test
    fun hardwareWhichWasLeftBehindCanStillBeRemoved() {
        server.fail = "deleteHardware 1" to DeviceFailure.NO_CONNECTION
        assertEquals(RemovalEnd.NO_CONNECTION, removeAll().end)
        assertTrue(record().devices.isEmpty())
        server.fail = null
        val plan = removal().plan(null)!!
        assertTrue(plan.entry)
        assertTrue(plan.devices.isEmpty())
        assertTrue(removal().remove(plan, null).entry)
        assertTrue(1 !in server.hardware)
        assertNull(record().hardwareIdx)
    }

    @Test
    fun hardwareWhichIsGoneAlreadyIsForgotten() {
        removeAll()
        store.update(home, servers) { it.copy(hardwareName = "gone", hardwareIdx = 1) }
        server.calls.clear()
        val plan = removal().plan(null)!!
        assertTrue(plan.entry)
        removal().remove(plan, null)
        assertNull(record().hardwareIdx)
        assertTrue(server.deletes().isEmpty())
    }

    @Test
    fun emptyHardwareWithSomethingElseInItIsNotOffered() {
        server.devices += Device(14, 1, "made by hand")
        assertEquals(false, removal().plan(null)!!.entry)
        val result = removeAll()
        assertEquals(false, result.entry)
        assertTrue(result.entryKept)
        assertEquals(false, removal().plan(null)!!.entry)
    }

    @Test
    fun withoutAdministratorRightsAMissingDeviceIsNotTakenAsGone() {
        server.administrator = false
        server.devices.removeAt(1)
        try {
            removal().plan(null)
            fail("asked")
        } catch (e: DeviceException) {
            assertEquals(DeviceFailure.FORBIDDEN, e.failure)
        }
        assertEquals(3, record().devices.size)
    }

    @Test
    fun rightsWhichWereLostAfterTheQuestionForgetNothing() {
        val removal = removal()
        val plan = removal.plan(null)!!
        server.administrator = false
        server.devices.removeAll { it.hardwareIdx == 1 }
        assertEquals(RemovalEnd.NO_RIGHTS, removal.remove(plan, null).end)
        assertEquals(3, record().devices.size)
        assertTrue(server.deletes().isEmpty())
    }

    @Test
    fun runsAreHeldBackWhileRemoving() {
        val gate = RunGate()
        var again = 0
        var ran = false
        assertTrue(gate.exclusive({
            gate.run(false, { throw AssertionError("a run during a removal") }, {})
        }, { again++ }))
        assertEquals(1, again)
        gate.run(false, { assertEquals(false, gate.exclusive({ ran = true }, {})) }, {})
        assertEquals(false, ran)
    }
}
