package nl.hnogames.domoticz.ui.sensors

import nl.hnogames.domoticz.sensors.DeviceProblem
import nl.hnogames.domoticz.sensors.DeviceRef
import nl.hnogames.domoticz.sensors.FoundPhone
import nl.hnogames.domoticz.sensors.HealthConsent
import nl.hnogames.domoticz.sensors.HealthGroup
import nl.hnogames.domoticz.sensors.SensorGate
import nl.hnogames.domoticz.sensors.Moment
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.Sent
import nl.hnogames.domoticz.sensors.SensorBlock
import nl.hnogames.domoticz.sensors.SensorNeeds
import nl.hnogames.domoticz.sensors.needs
import nl.hnogames.domoticz.sensors.SensorCategory
import nl.hnogames.domoticz.sensors.SensorPrefs
import nl.hnogames.domoticz.sensors.SensorOptions
import nl.hnogames.domoticz.sensors.SensorResult
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.sensors.SensorValue
import nl.hnogames.domoticz.sensors.ServerRecord
import nl.hnogames.domoticz.sensors.StoredDevice
import nl.hnogames.domoticz.sensors.source.WatchStatus
import androidx.work.WorkInfo
import nl.hnogames.domoticz.R
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorsModelTest {
    @Test
    fun watchesAreOnlyLookedForWhenAWatchValueCanBeSent() {
        var stored: String? = null
        val store = SensorStore(object : SensorPrefs {
            override fun get(key: String) = stored
            override fun put(key: String, value: String): Boolean {
                stored = value
                return true
            }
        })
        val watch = PhoneSensor.values().first { it.watch }
        store.setOn(true)
        assertFalse(SensorsModel.looksForWatches(store.state(), true) { true })
        store.setChoice(watch, true)
        assertTrue(SensorsModel.looksForWatches(store.state(), true) { true })
        assertFalse(SensorsModel.looksForWatches(store.state(), false) { true })
        assertFalse(SensorsModel.looksForWatches(store.state(), true) { false })
        store.setOn(false)
        assertFalse(SensorsModel.looksForWatches(store.state(), true) { true })
    }

    private var stored: String? = null
    private var moment = Moment(0)
    private val store = SensorStore(moment = { moment }, prefs = object : SensorPrefs {
        override fun get(key: String) = stored
        override fun put(key: String, value: String): Boolean {
            stored = value
            return true
        }
    })

    @Test
    fun aLocationSensorShowsWhatWasLastSentWhenNoRunHasAPosition() {
        val sent = Sent(0, "10.00000, 20.00000", 1)
        assertTrue(SensorsModel.shown(PhoneSensor.COORDINATES, null, sent)?.svalue == sent.svalue)
        assertTrue(SensorsModel.shown(PhoneSensor.COORDINATES, SensorValue(0, "a"), sent)?.svalue == "a")
        assertNull(SensorsModel.shown(PhoneSensor.COORDINATES, null, null))
        assertNull(SensorsModel.shown(PhoneSensor.BATTERY_LEVEL, null, Sent(0, "5", 1)))
        store.setOn(true)
        store.setChoice(PhoneSensor.COORDINATES, true)
        val row = rows(read = { Seen(null) }).filterIsInstance<SensorsRow.Sensor>()
            .first { it.sensor == PhoneSensor.COORDINATES }
        assertTrue(row.status == SensorStatus.NONE && !row.asked)
    }

    @Test
    fun aSensorWhichThePhoneCannotGivePermissionForSaysSo() {
        store.setOn(true)
        store.setChoice(PhoneSensor.CAR_ODOMETER, true)
        val row = rows(available = { it != PhoneSensor.CAR_ODOMETER }, blocked = { SensorBlock.PERMISSION })
            .sensor(PhoneSensor.CAR_ODOMETER)
        assertEquals(SensorStatus.UNAVAILABLE, row.status)
    }

    @Test
    fun aWatchSensorSaysWhyTheWatchGaveNothing() {
        store.setOn(true)
        store.setChoice(PhoneSensor.WATCH_BATTERY_LEVEL, true)
        store.setChoice(PhoneSensor.WATCH_CONNECTED, true)
        fun status(sensor: PhoneSensor) = rows(read = { Seen(null) }).sensor(sensor).status
        assertEquals(SensorStatus.NONE, status(PhoneSensor.WATCH_BATTERY_LEVEL))
        val expected = mapOf(
            WatchStatus.NO_WATCH to SensorStatus.NO_WATCH,
            WatchStatus.NO_APP to SensorStatus.WATCH_APP,
            WatchStatus.NO_REPLY to SensorStatus.WATCH_UNREACHABLE,
            WatchStatus.PHONE_OLD to SensorStatus.PHONE_APP,
            WatchStatus.CHOSEN_AWAY to SensorStatus.WATCH_AWAY,
        )
        for ((watch, shown) in expected) {
            store.watch(watch)
            assertEquals(shown, status(PhoneSensor.WATCH_BATTERY_LEVEL))
            assertEquals(SensorStatus.NONE, status(PhoneSensor.WATCH_CONNECTED))
        }
        // only whether it is worn is missing
        store.setChoice(PhoneSensor.WATCH_ON_WRIST, true)
        store.watch(WatchStatus.NO_WRIST)
        assertEquals(SensorStatus.NONE, status(PhoneSensor.WATCH_BATTERY_LEVEL))
        assertEquals(SensorStatus.NO_WRIST, status(PhoneSensor.WATCH_ON_WRIST))
        store.setChoice(PhoneSensor.WATCH_ON_WRIST, false)
        store.watch(WatchStatus.NO_REPLY)
        // not kept once no watch sensor is on
        store.setChoice(PhoneSensor.WATCH_BATTERY_LEVEL, false)
        assertEquals(WatchStatus.NO_REPLY, store.state()!!.watch)
        store.setChoice(PhoneSensor.WATCH_CONNECTED, false)
        assertNull(store.state()!!.watch)
    }

    @Test
    fun theRowOfTheWatchIsThereOnlyWhenThereIsAChoice() {
        fun settings(watch: String?) = rows(watch = watch).filterIsInstance<SensorsRow.Setting>()
        assertTrue(settings(null).none { it.setting == SensorsSetting.WATCH })
        assertEquals("Pixel", settings("Pixel").single { it.setting == SensorsSetting.WATCH }.value)
    }

    @Test
    fun aCarSensorWithoutAValueIsNotCalledUnreadable() {
        store.setOn(true)
        store.setChoice(PhoneSensor.CAR_ODOMETER, true)
        assertEquals(SensorStatus.NONE, rows(read = { Seen(null) }).sensor(PhoneSensor.CAR_ODOMETER).status)
    }

    private fun rows(
        record: ServerRecord = ServerRecord(),
        serverGone: Boolean = false,
        paused: Boolean = false,
        busy: SensorsBusy = SensorsBusy.NO,
        servers: Int = 1,
        codeAwaited: Boolean = false,
        open: Set<String> = SensorCategory.values().map { it.name }.toSet() + SensorsRow.GROUP_ON,
        query: String = "",
        supported: (PhoneSensor) -> Boolean = { true },
        now: Long = 0,
        onWifi: Boolean = true,
        read: (PhoneSensor) -> Seen? = { Seen(if (it == PhoneSensor.FREE_STORAGE) null else SensorValue(0, "1")) },
        blocked: (PhoneSensor) -> SensorBlock? = { null },
        consented: Boolean = true,
        needs: (PhoneSensor) -> SensorNeeds = { it.needs },
        available: (PhoneSensor) -> Boolean = { true },
        unrestricted: Boolean = false,
        watch: String? = null,
    ) = SensorsModel.rows(
        store.state(), record, "Home", serverGone, servers, paused, busy, "Model", read, codeAwaited, open, query,
        { if (it == PhoneSensor.CHARGER) "Chárger type" else it.deviceLabel }, supported, now, onWifi = onWifi,
        blocked = blocked, consented = consented, needs = needs,
        available = available, unrestricted = unrestricted, watch = watch,
    )

    /** The battery level stands for a location sensor. */
    private val locationNeeds: (PhoneSensor) -> SensorNeeds = {
        if (it == PhoneSensor.BATTERY_LEVEL) SensorAccess.LOCATION else SensorNeeds()
    }

    private fun List<SensorsRow>.sensors() = filterIsInstance<SensorsRow.Sensor>().map { it.sensor }
    private fun List<SensorsRow>.headers() = filterIsInstance<SensorsRow.Header>()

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
    fun aBlockedSensorSaysWhatItWaitsFor() {
        store.setOn(true)
        store.setChoice(PhoneSensor.BATTERY_LEVEL, true)
        val expected = mapOf(
            SensorBlock.CONSENT to SensorStatus.CONFIRM,
            SensorBlock.PERMISSION to SensorStatus.NEEDS_PERMISSION,
            SensorBlock.PRECISE to SensorStatus.NEEDS_PRECISE,
            SensorBlock.BACKGROUND to SensorStatus.NEEDS_BACKGROUND,
            SensorBlock.LOCATION_OFF to SensorStatus.LOCATION_OFF,
            SensorBlock.NOT_SECURE to SensorStatus.NOT_SECURE,
            // nothing to tell: the next run looks the name up again
            SensorBlock.ADDRESS_UNKNOWN to SensorStatus.NONE,
            SensorBlock.NOT_HOME to SensorStatus.NOT_HOME,
            SensorBlock.NO_HOME_WIFI to SensorStatus.NO_HOME_WIFI,
            SensorBlock.VPN to SensorStatus.VPN,
            SensorBlock.HEALTH_APP to SensorStatus.HEALTH_APP,
            SensorBlock.HEALTH_CONSENT to SensorStatus.HEALTH_CONFIRM,
            SensorBlock.HEALTH_PERMISSION to SensorStatus.HEALTH_PERMISSION,
            SensorBlock.HEALTH_BACKGROUND to SensorStatus.HEALTH_BACKGROUND,
        )
        assertEquals(SensorBlock.values().toSet(), expected.keys)
        expected.forEach { (block, status) ->
            val row = rows(blocked = { block }).sensor(PhoneSensor.BATTERY_LEVEL)
            assertEquals(block.name, status, row.status)
        }
        // a sensor which is off asks for nothing
        store.setChoice(PhoneSensor.BATTERY_LEVEL, false)
        val off = rows(blocked = { SensorBlock.PERMISSION }).sensor(PhoneSensor.BATTERY_LEVEL)
        assertEquals(SensorStatus.NONE, off.status)
    }

    @Test
    fun aRefusedListeningShowsOnTheSensorWhichIsSent() {
        val activity = PhoneSensor.ACTIVITY
        store.setOn(true)
        store.setChoice(activity, true)
        store.setNotListening(listOf(activity, PhoneSensor.SLEEP_DURATION), true)
        val page = rows()
        assertEquals(SensorStatus.NOT_LISTENING, page.sensor(activity).status)
        assertEquals(SensorStatus.NONE, page.sensor(PhoneSensor.SLEEP_DURATION).status)
        store.setNotListening(listOf(activity), false)
        assertEquals(SensorStatus.NONE, rows().sensor(activity).status)
    }

    @Test
    fun turningAGroupOnLeavesOutWhatIsToBeAsked() {
        val sensors = listOf(PhoneSensor.BATTERY_LEVEL, PhoneSensor.CHARGING)
        fun split(consented: Boolean, usable: Boolean) =
            SensorsModel.withoutQuestions(sensors, consented, locationNeeds) { usable }
        val ready = listOf(PhoneSensor.CHARGING) to listOf(PhoneSensor.BATTERY_LEVEL)
        assertEquals(ready, split(consented = false, usable = true))
        assertEquals(ready, split(consented = true, usable = false))
        assertEquals(sensors to emptyList<PhoneSensor>(), split(consented = true, usable = true))
    }

    @Test
    fun theWarningComesBeforeThePermission() {
        val needs = SensorAccess.LOCATION
        assertEquals(AskStep.WARNING, askStep(needs, false) { true })
        assertEquals(AskStep.PERMISSION, askStep(needs, true) { false })
        assertEquals(AskStep.NONE, askStep(needs, true) { true })
        assertEquals(AskStep.NONE, askStep(SensorNeeds(), false) { false })
    }

    @Test
    fun anotherServerAsksToConfirmLocationAgain() {
        store.setOn(true)
        store.setServer("o", "Other")
        store.setChoice(PhoneSensor.BATTERY_LEVEL, true)
        assertEquals(SensorsBanner.CONFIRM_LOCATION, rows(consented = false, needs = locationNeeds).banner())
        assertNull(rows(consented = true, needs = locationNeeds).banner())
        // without a location sensor there is nothing to confirm
        assertNull(rows(consented = false).banner())
    }

    @Test
    fun aSensorWhoseRunGotNoPositionSaysSo() {
        store.setOn(true)
        store.setServer("h", "Home")
        store.setChoice(PhoneSensor.COORDINATES, true)
        fun status() = rows().sensor(PhoneSensor.COORDINATES).status
        assertEquals(SensorStatus.NONE, status())
        store.positions(mapOf(PhoneSensor.COORDINATES to false))
        assertEquals(SensorStatus.NO_POSITION, status())
        store.positions(mapOf(PhoneSensor.COORDINATES to true))
        assertEquals(SensorStatus.NONE, status())
    }

    @Test
    fun nothingIsToBeFixedWhileTheSensorRestsWithPremium() {
        val coordinates = PhoneSensor.COORDINATES
        assertTrue(SensorsModel.fixable(coordinates, chosen = true, paused = false))
        assertFalse(SensorsModel.fixable(coordinates, chosen = true, paused = true))
        assertFalse(SensorsModel.fixable(coordinates, chosen = false, paused = false))
        assertFalse(SensorsModel.fixable(PhoneSensor.BATTERY_LEVEL, chosen = true, paused = false))
    }

    @Test
    fun runsSpacedOutAfterFailuresSayUntilWhen() {
        store.setOn(true)
        store.setServer("h", "Home")
        store.setResult(SensorResult.FAILED, 0)
        val banner = rows(record = ServerRecord(failedRuns = 3, failedRunAt = 1_000), now = 2_000)
            .filterIsInstance<SensorsRow.Banner>().single()
        assertEquals(SensorsBanner.FAILED, banner.banner)
        assertEquals(1_000 + 30 * 60_000L, banner.pausedUntil)
    }

    @Test
    fun aValueHeldForWiFiSaysSo() {
        store.setOn(true)
        store.setServer("h", "Home")
        store.setOptions(PhoneSensor.BATTERY_LEVEL, SensorOptions(wifiOnly = true))
        store.setOptions(PhoneSensor.CONNECTION, SensorOptions(wifiOnly = true))
        val record = ServerRecord(
            devices = mapOf(PhoneSensor.BATTERY_LEVEL to device(), PhoneSensor.CONNECTION to device()),
        )
        fun status(sensor: PhoneSensor, onWifi: Boolean) = rows(record, onWifi = onWifi).sensor(sensor).status
        assertEquals(SensorStatus.WAITING_WIFI, status(PhoneSensor.BATTERY_LEVEL, false))
        assertEquals(SensorStatus.NONE, status(PhoneSensor.BATTERY_LEVEL, true))
        assertEquals(SensorStatus.NONE, status(PhoneSensor.CONNECTION, false))
        // no device yet: none is made before the Wi-Fi is there
        store.setChoice(PhoneSensor.CHARGER, true)
        store.setOptions(PhoneSensor.CHARGER, SensorOptions(wifiOnly = true))
        assertEquals(SensorStatus.WAITING_WIFI, status(PhoneSensor.CHARGER, false))
    }

    @Test
    fun missingRunsAreSaidOnceTheyAreLongOverdue() {
        store.setOn(true)
        store.setServer("h", "Home")
        store.setResult(SensorResult.OK, 1_000)
        val interval = store.state()!!.intervalMinutes
        val limit = 1_000 + maxOf(3L * interval, 60L) * 60_000
        assertNull(rows(now = limit).banner())
        assertEquals(SensorsBanner.OVERDUE, rows(now = limit + 1).banner())
        assertEquals(1_000L, rows(now = limit + 1).master().sentAt)
        // not while a run is under way
        assertNull(rows(now = limit + 1, busy = SensorsBusy.RUNNING).banner())
        store.setOn(false)
        assertNull(rows(now = limit + 1).banner())
    }

    @Test
    fun removingIsOfferedOnceThereIsADevice() {
        fun offered(rows: List<SensorsRow>) =
            rows.filterIsInstance<SensorsRow.Setting>().any { it.setting == SensorsSetting.REMOVE }
        val record = ServerRecord(devices = mapOf(PhoneSensor.CHARGING to device()))
        assertTrue(offered(rows(record)))
        assertFalse(offered(rows()))
        assertFalse(offered(rows(record, serverGone = true)))
        assertFalse(offered(rows(ServerRecord(devices = mapOf(PhoneSensor.CHARGING to StoredDevice("asked"))))))
        // hardware left behind without devices, and not one which was only continued with
        assertTrue(offered(rows(ServerRecord(hardwareName = "n", hardwareIdx = 1))))
        assertFalse(offered(rows(ServerRecord(hardwareName = "n", hardwareIdx = 1, code = "other1"))))
    }

    @Test
    fun aSensorWithAPermissionIsOnlyUnreadableWhenItIsOn() {
        store.setOn(true)
        val sensor = PhoneSensor.CALL_STATE
        fun status() = rows(read = { Seen(null) }).sensor(sensor).status
        // one which is off may only lack its permission
        assertEquals(SensorStatus.NONE, status())
        store.setChoice(sensor, true)
        assertEquals(SensorStatus.UNREADABLE, status())
    }

    @Test
    fun aSensorWhichHasHadNoEventYetIsNotUnreadable() {
        store.setOn(true)
        val sensor = PhoneSensor.SLEEP_DURATION
        store.setChoice(sensor, true)
        assertEquals(SensorStatus.NONE, rows(read = { Seen(null) }).sensor(sensor).status)
    }

    @Test
    fun offShowsEverySensorAndItsReadingWithoutABanner() {
        store.setResult(SensorResult.SIGN_IN, 1)
        val rows = rows()
        assertEquals(MasterStatus.OFF, rows.master().status)
        assertFalse(rows.master().devicesStay)
        assertNull(rows.banner())
        assertEquals(PhoneSensor.values().toSet(), rows.sensors().toSet())
        assertEquals(PhoneSensor.values().size, rows.sensors().size)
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
    fun aDeviceWhichWasNeverListedSaysSoAtItsSensor() {
        store.setOn(true)
        val record = ServerRecord(
            devices = mapOf(PhoneSensor.BATTERY_LEVEL to StoredDevice("Model Battery level", createdIdx = 5)),
        )
        assertEquals(SensorStatus.UNSEEN, rows(record).sensor(PhoneSensor.BATTERY_LEVEL).status)
    }

    @Test
    fun aPauseIsToldWithItsEnd() {
        store.setOn(true)
        val refused = ServerRecord(authFailures = 1, failedAt = 1_000)
        val hour = 60 * 60_000L
        fun banners(now: Long) = rows(refused, now = now).filterIsInstance<SensorsRow.Banner>()
        store.setResult(SensorResult.SIGN_IN, 1_000)
        assertEquals(SensorsBanner.SIGN_IN, banners(2_000).single().banner)
        assertEquals(1_000 + hour, banners(2_000).single().pausedUntil)
        assertEquals(0L, banners(1_000 + hour).single().pausedUntil)
        // a result which has no banner of its own, as after picking another server and back
        store.setResult(SensorResult.OK, 1_000)
        assertEquals(SensorsBanner.HELD, banners(2_000).single().banner)
        assertEquals(1_000 + hour, banners(2_000).single().pausedUntil)
        assertTrue(banners(1_000 + hour).isEmpty())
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
    fun aPauseShowsAboveALateOrHeldRunAndOnTheMasterLine() {
        store.setOn(true)
        store.setServer("h", "Home")
        store.setResult(SensorResult.OK, 1_000)
        store.setChoice(PhoneSensor.CHARGER, true)
        val late = 1_000 + 24 * 60 * 60_000L
        assertEquals(SensorsBanner.OVERDUE, rows(now = late).banner())
        assertFalse(rows(now = late).master().freeOnly)
        assertEquals(SensorsBanner.PAUSED, rows(now = late, paused = true).banner())
        assertEquals(SensorsBanner.PAUSED, rows(ServerRecord(authFailures = 1, failedAt = late), now = late, paused = true).banner())
        assertEquals(SensorsBanner.PAUSED, rows(paused = true, consented = false, needs = { SensorAccess.LOCATION }).banner())
        assertTrue(rows(paused = true).master().freeOnly)
    }

    @Test
    fun aLostConnectionStaysTheBannerAndTheMasterLineStillSaysThatOnlyFreeSensorsGo() {
        store.setOn(true)
        store.setResult(SensorResult.NO_CONNECTION, 1)
        store.setChoice(PhoneSensor.CHARGER, true)
        val rows = rows(paused = true)
        assertEquals(SensorsBanner.NO_CONNECTION, rows.banner())
        assertTrue(rows.master().freeOnly)
    }

    @Test
    fun withOnlyPremiumSensorsChosenNoFreeOnesAreSaidToBeSent() {
        store.setOn(true)
        PhoneSensor.values().forEach { store.setChoice(it, it == PhoneSensor.CHARGER) }
        val master = rows(paused = true).master()
        assertFalse(master.freeOnly)
        assertTrue(master.premiumOnly)
        assertFalse(rows().master().premiumOnly)
    }

    @Test
    fun noBatteryAdviceNextToAnotherReason() {
        val hour = 3_600_000L
        silent(Moment(5 * hour, 5 * hour, 1))
        for (result in listOf(SensorResult.NO_CONNECTION, SensorResult.SIGN_IN)) {
            store.setResult(result, moment.wall)
            assertNull(stopped(rows(now = moment.wall)))
        }
        store.setResult(SensorResult.OK, moment.wall)
        assertEquals(4, stopped(rows(now = moment.wall)))
    }

    @Test
    fun nothingIsSaidAboutAPauseWithoutAPremiumSensorOrWhileOff() {
        store.setOn(true)
        assertFalse(rows(paused = true).master().freeOnly)
        assertNull(rows(paused = true).banner())
        store.setChoice(PhoneSensor.CHARGER, true)
        store.setOn(false)
        assertFalse(rows(paused = true).master().freeOnly)
    }

    private fun stopped(rows: List<SensorsRow>) = rows.filterIsInstance<SensorsRow.Stopped>().singleOrNull()?.hours

    /** A last good run at [at], and a run which starts at [now]. */
    private fun silent(now: Moment, at: Moment = Moment(1_000, 1_000, 1)) {
        store.setOn(true)
        moment = at
        store.setResult(SensorResult.OK, at.wall)
        moment = now
        store.noteSilence(false)
    }

    @Test
    fun updatesWhichStoppedAreToldAfterTheyGoAgainUntilDismissed() {
        val hour = 3_600_000L
        silent(Moment(5 * hour + 1_000, 5 * hour + 1_000, 1))
        store.setResult(SensorResult.OK, moment.wall)
        assertEquals(5, stopped(rows(now = moment.wall)))
        assertNull(stopped(rows(now = moment.wall, unrestricted = true)))
        // a run which was in time keeps it
        store.noteSilence(false)
        assertEquals(5, stopped(rows(now = moment.wall)))
        store.dismissSilence()
        assertNull(stopped(rows(now = moment.wall)))
    }

    @Test
    fun aDismissedSilenceStaysSoWhileItLasts() {
        val hour = 3_600_000L
        silent(Moment(5 * hour, 5 * hour, 1))
        store.dismissSilence()
        moment = Moment(8 * hour, 8 * hour, 1)
        store.noteSilence(false)
        assertEquals(0L, store.state()!!.stopped)
    }

    @Test
    fun theSilenceIsCountedOverARestartAndAClockWhichWasSetBack() {
        val hour = 3_600_000L
        silent(Moment(10 * hour, 12 * hour, 2), Moment(hour, hour, 1))
        assertEquals(9 * hour, store.state()!!.stopped)
        store.setOn(false)
        assertEquals(0L, store.state()!!.stopped)
        silent(Moment(hour, 3 * hour, 2), Moment(3 * hour, hour, 1))
        assertEquals(2 * hour, store.state()!!.stopped)
        // the time the phone was off is not counted
        store.setOn(false)
        silent(Moment(12 * hour, 2 * hour, 2), Moment(hour, hour, 1))
        assertEquals(2 * hour, store.state()!!.stopped)
        store.setOn(false)
        silent(Moment(12 * hour, 60_000, 2), Moment(hour, hour, 1))
        assertEquals(0L, store.state()!!.stopped)
    }

    @Test
    fun nothingIsNotedWhileSensorsAreOffOrOnTime() {
        store.noteSilence(false)
        assertEquals(0L, store.state()!!.stopped)
        silent(Moment(60_000, 60_000, 1))
        assertEquals(0L, store.state()!!.stopped)
    }

    @Test
    fun theBatteryUseHasARowAndItsHintIsSaidOnce() {
        assertFalse(rows().setting(SensorsSetting.BATTERY).checked)
        assertTrue(rows(unrestricted = true).setting(SensorsSetting.BATTERY).checked)
        assertTrue(store.takeBatteryHint())
        assertFalse(store.takeBatteryHint())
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
    fun whatIsOnStandsFirstAndOnlyThereAndTheOtherGroupsAreClosed() {
        store.setChoice(PhoneSensor.CHARGER, true)
        val asked = ArrayList<PhoneSensor>()
        val rows = rows(open = setOf(SensorsRow.GROUP_ON), read = { asked += it; null })
        val on = listOf(PhoneSensor.BATTERY_LEVEL, PhoneSensor.CHARGING, PhoneSensor.CONNECTION, PhoneSensor.CHARGER)
        assertEquals(on, rows.sensors())
        assertEquals(on, asked)
        assertNull(rows.headers().first().group)
        val battery = rows.headers().single { it.group == SensorCategory.BATTERY }
        assertEquals(3, battery.on)
        assertEquals(11, battery.of)
        assertFalse(battery.open)
        assertEquals(6, rows.headers().single { it.group == SensorCategory.CAR }.of)
        // not asked yet is not the same as no reading
        assertEquals(SensorStatus.NONE, rows.sensor(PhoneSensor.CHARGER).status)
    }

    @Test
    fun whatThePhoneCannotHaveIsNotListed() {
        val rows = rows(supported = { it != PhoneSensor.BATTERY_LEVEL && it.group != SensorCategory.SOUND })
        assertFalse(PhoneSensor.BATTERY_LEVEL in rows.sensors())
        assertTrue(rows.headers().none { it.group == SensorCategory.SOUND })
    }

    @Test
    fun aSearchOpensTheGroupsWithAMatchAndMindsNoCaseOrAccent() {
        val rows = rows(open = emptySet(), query = " CHARGER TY")
        assertEquals(listOf(PhoneSensor.CHARGER), rows.sensors())
        assertEquals(listOf("header:BATTERY", "sensor:CHARGER"), rows.map { it.key })
        assertFalse(rows.headers().single().collapsible)
        assertEquals(listOf<SensorsRow>(SensorsRow.NoMatch), rows(query = "zzz"))
    }

    @Test
    fun readingsAreKeptForAMinute() {
        var now = 0L
        val cache = ReadingCache { now }
        val asked = listOf(PhoneSensor.CHARGER)
        assertNull(cache.get(PhoneSensor.CHARGER))
        assertEquals(asked, cache.stale(asked))
        cache.put(PhoneSensor.CHARGER, null)
        now = ReadingCache.KEEP_MS - 1
        assertTrue(cache.stale(asked).isEmpty())
        assertNull(cache.get(PhoneSensor.CHARGER)!!.value)
        now++
        assertEquals(asked, cache.stale(asked))
    }

    @Test
    fun anExpiredReadingStaysShownAndIsAskedAgain() {
        val cache = ReadingCache { 0L }
        val asked = listOf(PhoneSensor.CHARGER)
        assertEquals(0L, cache.delay(asked))
        cache.put(PhoneSensor.CHARGER, null)
        assertEquals(ReadingCache.COMBINE_MS, cache.delay(asked))
        cache.expire()
        assertEquals(asked, cache.stale(asked))
        assertNotNull(cache.get(PhoneSensor.CHARGER))
        cache.put(PhoneSensor.CHARGER, null)
        assertTrue(cache.stale(asked).isEmpty())
    }

    @Test
    fun aSecondTapOnTheSameSensorIsDroppedForHalfASecond() {
        var now = 0L
        val taps = TapGuard<PhoneSensor> { now }
        assertTrue(taps.accept(PhoneSensor.CHARGER))
        now = TapGuard.WINDOW_MS - 1
        assertFalse(taps.accept(PhoneSensor.CHARGER))
        assertTrue(taps.accept(PhoneSensor.HEADPHONES))
        now++
        assertTrue(taps.accept(PhoneSensor.CHARGER))
    }

    @Test
    fun aWholeGroupTakesTheSupportedSensorsWhichWouldChange() {
        val chosen = { sensor: PhoneSensor -> sensor == PhoneSensor.CHARGING }
        val supported = { sensor: PhoneSensor -> sensor != PhoneSensor.CHARGER }
        val battery = PhoneSensor.values().filter { it.group == SensorCategory.BATTERY }
        assertEquals(
            battery - PhoneSensor.CHARGING - PhoneSensor.CHARGER,
            SensorsModel.groupChange(SensorCategory.BATTERY, true, chosen, supported),
        )
        assertEquals(
            listOf(PhoneSensor.CHARGING), SensorsModel.groupChange(SensorCategory.BATTERY, false, chosen, supported),
        )
        assertEquals(listOf(PhoneSensor.CHARGING), SensorsModel.groupChange(null, false, chosen, supported))
    }

    @Test
    fun aWholeGroupWithAPremiumSensorNeedsPremiumToBeTurnedOn() {
        val group = listOf(PhoneSensor.BATTERY_LEVEL, PhoneSensor.CHARGER)
        assertFalse(SensorsModel.mayChangeAll(group, premium = false, on = true))
        assertTrue(SensorsModel.mayChangeAll(group, premium = true, on = true))
        assertTrue(SensorsModel.mayChangeAll(group, premium = false, on = false))
    }

    @Test
    fun aGroupWithEverythingOnStaysSoThatItCanBeTurnedOff() {
        store.setChoices(PhoneSensor.values().filter { it.group == SensorCategory.CAR }, true)
        val car = rows().headers().single { it.group == SensorCategory.CAR }
        assertFalse(car.turnOn)
        assertTrue(car.turnOff)
        assertTrue(rows(query = "a").headers().none { it.turnOn || it.turnOff })
    }

    @Test
    fun aPageReadsHealthOnlyForASensorWhichIsOnWithItsGroupsConsent() {
        val servers = loaded()
        val home = servers[0]
        fun open(server: ServerInfo? = home) = SensorsModel.openHealth(store.state(), server, servers)
        store.setOn(true)
        store.setHealthConsent(HealthGroup.ACTIVITY, HealthConsent(HealthConsent.VERSION, "h", "Home", 5, SensorGate.hosts(home)))
        assertEquals(emptySet<PhoneSensor>(), open())
        store.setChoice(PhoneSensor.STEPS_TODAY, true)
        assertEquals(setOf(PhoneSensor.STEPS_TODAY), open())
        // another server, or none, has no consent
        assertEquals(emptySet<PhoneSensor>(), open(servers[1]))
        assertEquals(emptySet<PhoneSensor>(), open(null))
        store.setOn(false)
        assertEquals(emptySet<PhoneSensor>(), open())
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

    /** As ServerUtil gives them: new objects with every load. */
    private fun loaded() = listOf("Home" to "h", "Office" to "o").map { (name, id) ->
        ServerInfo().apply {
            serverName = name
            setServerUniqueId(id)
            remoteServerUrl = "$name.example"
        }
    }

    @Test
    fun theSetupQuestionIsOnlyForAnotherServerWithoutOurDevices() {
        store.setServer("h", "Home")
        store.setOn(true)
        val state = store.state()!!
        val servers = loaded()
        fun asks(picked: Int, made: String? = null) = SensorsModel.asksSetup(state, loaded()[picked], servers) { asked ->
            assertTrue(servers.any { it === asked })
            ServerRecord(hardwareName = made)
        }
        assertFalse(asks(0))
        assertTrue(asks(1))
        assertFalse(asks(1, "Phone sensors: Pixel [abcdef]"))
    }

    @Test
    fun turningOnKeepsTheChosenOneOfTwoServers() {
        store.setServer("o", "Office")
        val servers = loaded()
        assertEquals("Office", SensorsModel.serverToUse(store.state()!!.server, servers)?.serverName)
        assertNull(SensorsModel.serverToUse(null, servers))
        assertEquals("Home", SensorsModel.serverToUse(null, servers.take(1))?.serverName)
    }

    @Test
    fun aPermissionWhichThePhoneCannotGiveOffersNoFix() {
        assertEquals(
            SensorsModel.BlockedCard(R.string.sensors_status_permission, R.string.perm_fix),
            SensorsModel.blockedCard(SensorBlock.PERMISSION, available = true),
        )
        assertEquals(
            SensorsModel.BlockedCard(R.string.sensors_status_unavailable),
            SensorsModel.blockedCard(SensorBlock.PERMISSION, available = false),
        )
        assertNull(SensorsModel.blockedCard(SensorBlock.ADDRESS_UNKNOWN, available = true))
    }

    @Test
    fun thePhoneNameShownIsTheOneOfTheHardware() {
        store.setPhoneName("Typed")
        fun shown(record: ServerRecord) = rows(record).filterIsInstance<SensorsRow.Setting>()
            .single { it.setting == SensorsSetting.PHONE_NAME }.value
        assertEquals("Typed", shown(ServerRecord()))
        assertEquals("Pixel", shown(ServerRecord(hardwareName = "Phone sensors: Pixel [abcdef]")))
    }
}
