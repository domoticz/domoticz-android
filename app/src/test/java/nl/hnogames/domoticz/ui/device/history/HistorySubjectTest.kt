package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceFixtures.scene
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticz.ui.device.SensorLogRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistorySubjectTest {
    private val m = mapper()

    private fun model(family: DeviceFamily, source: KeySource = KeySource.DEVICE, timers: Boolean = true, notifications: Boolean = true): DeviceUiModel =
        m.fromDevice(device()).copy(key = DeviceKey(source, 7), family = family, hasTimers = timers, hasNotifications = notifications)

    @Test
    fun aSwitchHasLogTimersAndNotifications() {
        val s = HistorySubject.of(model(DeviceFamily.DIMMER))
        assertEquals(LogSource.SWITCH, s.log)
        assertEquals(listOf(HistoryTab.LOG, HistoryTab.TIMERS, HistoryTab.NOTIFICATIONS), s.tabs)
        assertEquals(7, s.idx)
        assertFalse(s.timersAreScene)
        assertTrue(s.dimmer)
        assertFalse(HistorySubject.of(model(DeviceFamily.TOGGLE)).dimmer)
        assertTrue(HistorySubject.of(model(DeviceFamily.BLINDS_PERCENT)).dimmer)
        assertFalse(HistorySubject.of(model(DeviceFamily.SELECTOR)).dimmer)
    }

    @Test
    fun defaultLogPerFamily() {
        assertEquals(LogSource.TEXT, HistorySubject.defaultLog(model(DeviceFamily.TEXT)))
        assertNull(HistorySubject.defaultLog(model(DeviceFamily.SENSOR)))
        assertNull(HistorySubject.defaultLog(model(DeviceFamily.THERMOSTAT)))
        assertNull(HistorySubject.defaultLog(model(DeviceFamily.THERMOSTAT_MODE)))
        for (f in listOf(DeviceFamily.TOGGLE, DeviceFamily.SELECTOR, DeviceFamily.BLINDS, DeviceFamily.COLOR_LIGHT, DeviceFamily.SECURITY)) {
            assertEquals(LogSource.SWITCH, HistorySubject.defaultLog(model(f)))
        }
    }

    @Test
    fun aSceneHasTheSceneLogSceneTimersAndNoNotifications() {
        val s = HistorySubject.of(m.fromScene(scene(timers = true)))
        assertEquals(KeySource.SCENE, s.source)
        assertEquals(LogSource.SCENE, s.log)
        assertTrue(s.timersAreScene)
        assertEquals(listOf(HistoryTab.LOG, HistoryTab.TIMERS), s.tabs)
        val forced = HistorySubject.of(model(DeviceFamily.SCENE, KeySource.SCENE, notifications = true))
        assertFalse(HistoryTab.NOTIFICATIONS in forced.tabs)
    }

    @Test
    fun aGraphSensorHasNoLogTab() {
        val s = HistorySubject.of(model(DeviceFamily.SENSOR))
        assertFalse(HistoryTab.LOG in s.tabs)
        assertEquals(listOf(HistoryTab.TIMERS, HistoryTab.NOTIFICATIONS), s.tabs)
    }

    @Test
    fun logSourceOfRoutes() {
        assertEquals(LogSource.TEXT, HistorySubject.logSourceOf(SensorLogRoute.TextLog))
        assertEquals(LogSource.SWITCH, HistorySubject.logSourceOf(SensorLogRoute.SwitchLog))
        assertNull(HistorySubject.logSourceOf(SensorLogRoute.Graph("temp", 3, "t")))
        val s = HistorySubject.of(model(DeviceFamily.SENSOR), HistorySubject.logSourceOf(SensorLogRoute.TextLog))
        assertEquals(HistoryTab.LOG, s.tabs.first())
    }

    @Test
    fun initialTabFallsBack() {
        val s = HistorySubject.of(model(DeviceFamily.SENSOR, timers = false))
        assertEquals(HistoryTab.NOTIFICATIONS, s.initialTab(HistoryTab.NOTIFICATIONS))
        assertEquals(HistoryTab.NOTIFICATIONS, s.initialTab(HistoryTab.LOG))
        val none = HistorySubject.of(model(DeviceFamily.SENSOR, timers = false, notifications = false))
        assertNull(none.initialTab(HistoryTab.LOG))
        val all = HistorySubject.of(model(DeviceFamily.TOGGLE))
        assertEquals(HistoryTab.TIMERS, all.initialTab(HistoryTab.TIMERS))
    }
}
