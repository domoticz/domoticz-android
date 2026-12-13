package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceFixtures.scene
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticz.ui.device.SensorLogRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceHistoryTest {
    private val m = mapper()

    private fun model(family: DeviceFamily) = m.fromDevice(device()).copy(key = DeviceKey(KeySource.DEVICE, 7), family = family)

    @Test
    fun aSwitchOpensTheSwitchLogWithItsLevelNames() {
        val s = DeviceHistory.subjectOf(model(DeviceFamily.SELECTOR), null, listOf("Off", "A"))
        assertEquals(LogSource.SWITCH, s.log)
        assertEquals(listOf("Off", "A"), s.levelNames)
    }

    @Test
    fun aSceneRowOfADeviceListOpensTheSceneLog() {
        val s = DeviceHistory.subjectOf(model(DeviceFamily.SCENE).copy(key = DeviceKey(KeySource.SCENE, 3)), null, null)
        assertEquals(LogSource.SCENE, s.log)
        assertEquals(true, s.timersAreScene)
        val fromScene = DeviceHistory.subjectOf(m.fromScene(scene(timers = true)), null, null)
        assertEquals(LogSource.SCENE, fromScene.log)
    }

    @Test
    fun aSensorRouteDecidesTheLog() {
        assertEquals(LogSource.TEXT, DeviceHistory.subjectOf(model(DeviceFamily.TEXT), SensorLogRoute.TextLog, null).log)
        assertEquals(LogSource.SWITCH, DeviceHistory.subjectOf(model(DeviceFamily.SENSOR), SensorLogRoute.SwitchLog, null).log)
    }

    @Test
    fun aGraphSensorHasNoLogTab() {
        val s = DeviceHistory.subjectOf(model(DeviceFamily.SENSOR), SensorLogRoute.Graph("temp", 1, "Temperature"), null)
        assertNull(s.log)
    }

    @Test
    fun aSceneKeyKeepsTheSceneLogEvenWithARoute() {
        val scene = model(DeviceFamily.SCENE).copy(key = DeviceKey(KeySource.SCENE, 3))
        assertEquals(LogSource.SCENE, DeviceHistory.subjectOf(scene, SensorLogRoute.TextLog, null).log)
    }

    @Test
    fun aSensorWithoutARouteHasNoLogTab() {
        val s = DeviceHistory.subjectOf(model(DeviceFamily.SENSOR), null, null)
        assertNull(s.log)
        assertEquals(false, HistoryTab.LOG in s.tabs)
    }

    @Test
    fun noTimersRemovesTheTimersTab() {
        val withTimers = model(DeviceFamily.TOGGLE).copy(hasTimers = true)
        assertEquals(true, HistoryTab.TIMERS in DeviceHistory.subjectOf(withTimers, null, null).tabs)
        assertEquals(false, HistoryTab.TIMERS in DeviceHistory.subjectOf(withTimers.copy(hasTimers = false), null, null).tabs)
    }

    @Test
    fun aDimmerDoesNotPassItsLevelNames() {
        val s = DeviceHistory.subjectOf(model(DeviceFamily.DIMMER), null, listOf("Off", "A"))
        assertNull(s.levelNames)
    }
}
