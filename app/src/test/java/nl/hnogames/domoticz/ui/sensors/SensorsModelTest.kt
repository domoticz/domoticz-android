package nl.hnogames.domoticz.ui.sensors

import nl.hnogames.domoticz.sensors.DeviceProblem
import nl.hnogames.domoticz.sensors.DeviceRef
import nl.hnogames.domoticz.sensors.FoundPhone
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.Sent
import nl.hnogames.domoticz.sensors.SensorPrefs
import nl.hnogames.domoticz.sensors.SensorResult
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.sensors.SensorValue
import nl.hnogames.domoticz.sensors.ServerRecord
import nl.hnogames.domoticz.sensors.StoredDevice
import androidx.work.WorkInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorsModelTest {
    private var stored: String? = null
    private val store = SensorStore(object : SensorPrefs {
        override fun get(key: String) = stored
        override fun put(key: String, value: String): Boolean {
            stored = value
            return true
        }
    })

    private fun rows(
        record: ServerRecord = ServerRecord(),
        serverGone: Boolean = false,
        paused: Boolean = false,
        busy: SensorsBusy = SensorsBusy.NO,
        servers: Int = 1,
        codeAwaited: Boolean = false,
    ) = SensorsModel.rows(
        store.state(), record, "Home", serverGone, servers, paused, busy, "Model",
        { if (it == PhoneSensor.FREE_STORAGE) null else SensorValue(0, "1") }, codeAwaited,
    )

    private fun List<SensorsRow>.master() = filterIsInstance<SensorsRow.Master>().single()
    private fun List<SensorsRow>.banner() = filterIsInstance<SensorsRow.Banner>().singleOrNull()?.banner
    private fun List<SensorsRow>.sensor(sensor: PhoneSensor) =
        filterIsInstance<SensorsRow.Sensor>().single { it.sensor == sensor }

    private fun List<SensorsRow>.setting(setting: SensorsSetting) =
        filterIsInstance<SensorsRow.Setting>().single { it.setting == setting }

    private fun device(sent: Long = 0, problem: DeviceProblem? = null) = StoredDevice(
        "name", DeviceRef(1, 2, "t", "s"), if (sent > 0) Sent(0, "1", sent) else null, problem,
    )

    @Test
    fun offShowsEverySensorAndItsReadingWithoutABanner() {
        store.setResult(SensorResult.SIGN_IN, 1)
        val rows = rows()
        assertEquals(MasterStatus.OFF, rows.master().status)
        assertFalse(rows.master().devicesStay)
        assertNull(rows.banner())
        assertEquals(PhoneSensor.values().toList(), rows.filterIsInstance<SensorsRow.Sensor>().map { it.sensor })
        assertTrue(rows.sensor(PhoneSensor.BATTERY_LEVEL).on)
        assertFalse(rows.sensor(PhoneSensor.CHARGER).on)
        assertEquals("1", rows.sensor(PhoneSensor.CHARGER).value?.svalue)
        assertEquals(SensorStatus.UNREADABLE, rows.sensor(PhoneSensor.FREE_STORAGE).status)
        assertFalse(rows.setting(SensorsSetting.SEND_NOW).enabled)
        assertEquals("Model", rows.setting(SensorsSetting.PHONE_NAME).value)
        assertTrue(rows(ServerRecord(devices = mapOf(PhoneSensor.CHARGING to device()))).master().devicesStay)
    }

    @Test
    fun theMasterLineSaysWhatIsGoingOn() {
        store.setOn(true)
        assertEquals(MasterStatus.ON, rows().master().status)
        val sent = ServerRecord(devices = mapOf(PhoneSensor.CHARGING to device(sent = 50)))
        assertEquals(MasterStatus.SENT, rows(sent).master().status)
        assertEquals(50L, rows(sent).master().sentAt)
        assertEquals(SensorStatus.SENT, rows(sent).sensor(PhoneSensor.CHARGING).status)
        assertEquals(MasterStatus.SENDING, rows(sent, busy = SensorsBusy.RUNNING).master().status)
        assertEquals(MasterStatus.WAITING, rows(sent, busy = SensorsBusy.WAITING).master().status)
    }

    @Test
    fun eachResultHasItsBanner() {
        store.setOn(true)
        val expected = mapOf(
            SensorResult.OK to null,
            SensorResult.DEVICES_MISSING to null,
            SensorResult.SIGN_IN to SensorsBanner.SIGN_IN,
            SensorResult.NO_RIGHTS to SensorsBanner.NO_RIGHTS,
            SensorResult.NO_CONNECTION to SensorsBanner.NO_CONNECTION,
            SensorResult.NO_SWITCH_RIGHTS to SensorsBanner.NO_SWITCH_RIGHTS,
            SensorResult.LOCAL_NETWORK to SensorsBanner.LOCAL_NETWORK,
            SensorResult.REFUSED to SensorsBanner.REFUSED,
            SensorResult.FAILED to SensorsBanner.FAILED,
        )
        for ((result, banner) in expected) {
            store.setResult(result, 1)
            assertEquals(result.name, banner, rows().banner())
        }
        store.setResult(SensorResult.HARDWARE_UNKNOWN, 1)
        assertEquals(SensorsBanner.HARDWARE_UNKNOWN, rows(ServerRecord(hardwareIdx = 3)).banner())
        assertNull(rows().banner())
    }

    @Test
    fun theMostUrgentBannerShows() {
        store.setOn(true)
        store.setResult(SensorResult.NO_CONNECTION, 1)
        assertEquals(SensorsBanner.SERVER_GONE, rows(serverGone = true).banner())
        val found = ServerRecord(found = listOf(FoundPhone(1, "Old")))
        assertEquals(SensorsBanner.EXISTING_PHONE, rows(found, serverGone = true).banner())
        assertEquals(SensorsBanner.NO_RIGHTS, rows(found.copy(creationRefused = true)).banner())
    }

    @Test
    fun pausedPremiumSensorsSayAndKeepTheirChoice() {
        store.setOn(true)
        assertNull(rows(paused = true).banner())
        store.setChoice(PhoneSensor.CHARGER, true)
        val rows = rows(paused = true)
        assertEquals(SensorsBanner.PAUSED, rows.banner())
        assertTrue(rows.sensor(PhoneSensor.CHARGER).on)
        assertEquals(SensorStatus.PAUSED, rows.sensor(PhoneSensor.CHARGER).status)
        assertEquals(SensorStatus.NONE, rows.sensor(PhoneSensor.BATTERY_LEVEL).status)
        // unknown premium is not paused
        assertNull(rows().banner())
    }

    @Test
    fun aDeviceProblemShowsOnItsRow() {
        store.setOn(true)
        for ((problem, status) in listOf(
            DeviceProblem.MISSING to SensorStatus.MISSING,
            DeviceProblem.DIFFERENT to SensorStatus.DIFFERENT,
            DeviceProblem.FORBIDDEN to SensorStatus.FORBIDDEN,
        )) {
            val record = ServerRecord(devices = mapOf(PhoneSensor.CHARGING to device(5, problem)))
            assertEquals(status, rows(record).sensor(PhoneSensor.CHARGING).status)
        }
    }

    @Test
    fun theNameIsFixedOnceTheHardwareWasAskedFor() {
        assertTrue(rows().setting(SensorsSetting.PHONE_NAME).enabled)
        assertFalse(rows(ServerRecord(hardwareName = "x")).setting(SensorsSetting.PHONE_NAME).enabled)
    }

    @Test
    fun damagedDataShowsOnlyThat() {
        stored = "{"
        assertEquals(listOf<SensorsRow>(SensorsRow.Unreadable), rows())
    }

    @Test
    fun withoutAConfiguredServerThePagePointsToAddingOne() {
        assertEquals(SensorsBanner.NO_SERVER, rows(servers = 0).banner())
        assertFalse(SensorsModel.isConfigured(ServerInfo().apply { setRemoteServerUrl(""); setLocalServerUrl("") }))
        assertTrue(SensorsModel.isConfigured(ServerInfo().apply { setRemoteServerUrl("host") }))
    }

    @Test
    fun anAwaitedCodeAsksToSignIn() {
        store.setOn(true)
        store.setResult(SensorResult.SIGN_IN, 1)
        val signIn = { rows: List<SensorsRow> -> rows.filterIsInstance<SensorsRow.Banner>().single().signIn }
        assertTrue(signIn(rows(codeAwaited = true)))
        assertFalse(signIn(rows()))
    }

    @Test
    fun queuedWorkOnlyWaitsForAConnectionWithoutOne() {
        val queued = listOf(WorkInfo.State.SUCCEEDED, WorkInfo.State.ENQUEUED)
        assertEquals(SensorsBusy.RUNNING, SensorsModel.busy(queued, true))
        assertEquals(SensorsBusy.WAITING, SensorsModel.busy(queued, false))
        assertEquals(SensorsBusy.NO, SensorsModel.busy(listOf(WorkInfo.State.SUCCEEDED), false))
    }

    @Test
    fun rowsKeepTheirKeyWhenABannerComes() {
        store.setOn(true)
        val before = rows().map { it.key }
        store.setResult(SensorResult.NO_CONNECTION, 1)
        val after = rows().map { it.key }
        assertEquals(after.size, after.toSet().size)
        assertEquals(before, after - "banner")
    }
}
