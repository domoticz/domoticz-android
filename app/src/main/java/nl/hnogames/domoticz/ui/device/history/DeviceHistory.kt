package nl.hnogames.domoticz.ui.device.history

import androidx.fragment.app.Fragment
import nl.hnogames.domoticz.ui.SensorLogs
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.device.SensorLogRoute
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo

/**
 * The entry points of the pages (and of the sensor cards) to the history sheet: the subject is built from the model of
 * the device or scene, the sheet opens on the tab that was asked for.
 */
object DeviceHistory {
    private val mapper = DeviceUiMapper(MapperConfig(), AndroidLabelSource)

    /**
     * The log of [device]: a sensor that [SensorLogs] routes to a graph opens that graph as before; anything else opens
     * the sheet on its log (switch log, text log, or the scene log for a scene or group row).
     */
    @JvmStatic
    fun showLog(page: Fragment, device: DevicesInfo) {
        val kind = SensorLogs.kindOf(device)
        if (kind != null) SensorLogs.show(page, device, kind)
        else DeviceHistorySheet.show(page, subjectOf(mapper.fromDevice(device), null, device.levelNames), HistoryTab.LOG)
    }

    /** The log of a sensor [device] whose [route] is a text or switch log. */
    internal fun showSensorLog(page: Fragment, device: DevicesInfo, route: SensorLogRoute) {
        DeviceHistorySheet.show(page, subjectOf(mapper.fromDevice(device), route, device.levelNames), HistoryTab.LOG)
    }

    @JvmStatic
    fun showTimers(page: Fragment, device: DevicesInfo) {
        DeviceHistorySheet.show(page, subjectOf(mapper.fromDevice(device), null, device.levelNames), HistoryTab.TIMERS)
    }

    @JvmStatic
    fun showNotifications(page: Fragment, device: DevicesInfo) {
        DeviceHistorySheet.show(page, subjectOf(mapper.fromDevice(device), null, device.levelNames), HistoryTab.NOTIFICATIONS)
    }

    @JvmStatic
    fun showSceneLog(page: Fragment, scene: SceneInfo) {
        DeviceHistorySheet.show(page, subjectOf(mapper.fromScene(scene), null, null), HistoryTab.LOG)
    }

    @JvmStatic
    fun showSceneTimers(page: Fragment, scene: SceneInfo) {
        DeviceHistorySheet.show(page, subjectOf(mapper.fromScene(scene), null, null), HistoryTab.TIMERS)
    }

    /**
     * The subject of [model]. A scene or group has the scene log; for a sensor the [route] picks the text or switch log
     * (a graph is no log, the sensor then has no log tab); anything else the log its family has by default.
     */
    internal fun subjectOf(model: DeviceUiModel, route: SensorLogRoute?, levelNames: List<String>?): HistorySubject {
        val log = if (route != null && model.key.source != KeySource.SCENE) {
            HistorySubject.logSourceOf(route)
        } else {
            HistorySubject.defaultLog(model)
        }
        return HistorySubject.of(model, log, levelNames.takeIf { model.family == DeviceFamily.SELECTOR })
    }
}
