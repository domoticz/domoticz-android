package nl.hnogames.domoticz.ui.device

import nl.hnogames.domoticz.ui.device.DeviceControl.Selector
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.DomoticzIcons
import nl.hnogames.domoticzapi.DomoticzValues

/**
 * Settings the mapper needs from the server config and the preferences.
 * [tempSign] and [windSign] are the units from the Domoticz config ("C", "F", "m/s", ...), empty when unknown.
 */
data class MapperConfig(
    val tempSign: String = "",
    val windSign: String = "",
    val degreeDaysBase: Double = 0.0,
    val showCameras: Boolean = false
)

/**
 * Turns [DevicesInfo] and [SceneInfo] into [DeviceUiModel]s. Pure Kotlin: no Context, Html or Base64, so it runs
 * as a plain JVM test. The dispatch follows SwitchesAdapter/DashboardAdapter.setSwitchRowData; where the two differ the
 * Dashboard behaviour is used (it knows more devices).
 */
class DeviceUiMapper(
    private val config: MapperConfig,
    private val labels: LabelSource = AndroidLabelSource
) {
    /** The family-specific part of a model; everything else is the same for all devices. */
    private class Core(
        val family: DeviceFamily,
        val tap: TapAction,
        val status: UiText,
        val icon: DomoticzIcons.DeviceIcon,
        val cell: CellState,
        val category: DeviceCategory = DeviceCategory.NEUTRAL,
        val controls: List<DeviceControl> = emptyList(),
        val span: Int = 1,
        val secondary: List<UiText> = emptyList(),
        val level: Level? = null,
        val lampColor: Int? = null,
        val spark: SparkKey? = null,
        val evohomeZoneState: String? = null
    )

    fun fromDevice(d: DevicesInfo): DeviceUiModel {
        val json = DeviceJson.parse(d.jsonObject)
        val core = classify(d, json)
        val isSceneRow = d.type == DomoticzValues.Scene.Type.SCENE || d.type == DomoticzValues.Scene.Type.GROUP
        val badges = buildSet {
            if (d.isProtected) add(Badge.PROTECTED)
            if (DeviceJson.haveTimeout(json)) add(Badge.UNREACHABLE)
            val battery = DeviceJson.battery(json)
            if (battery != null && battery <= LOW_BATTERY) add(Badge.LOW_BATTERY)
        }
        return DeviceUiModel(
            key = DeviceKey(if (isSceneRow) KeySource.SCENE else KeySource.DEVICE, d.idx),
            name = d.name.orEmpty(),
            status = core.status,
            secondary = core.secondary,
            icon = intern(core.icon),
            cellState = core.cell,
            category = core.category,
            lampColor = core.lampColor,
            family = core.family,
            level = core.level,
            tap = core.tap,
            controls = core.controls,
            tileSpan = core.span,
            spark = core.spark,
            badges = badges,
            isFavorite = d.favoriteBoolean,
            isProtected = d.isProtected,
            meta = Meta(
                lastUpdateMillis = DeviceJson.lastUpdateMillis(d.lastUpdate),
                battery = DeviceJson.battery(json),
                signal = DeviceJson.signal(json),
                hardwareName = d.hardwareName.orEmpty()
            ),
            hasTimers = hasTimers(d.timers),
            hasNotifications = d.hasNotifications(),
            cameraIdx = if (config.showCameras && d.usedByCamera && d.cameraIdx >= 0) d.cameraIdx else null,
            evohomeZoneState = core.evohomeZoneState
        )
    }

    fun fromScene(s: SceneInfo): DeviceUiModel {
        val isGroup = DomoticzValues.Scene.Type.GROUP.equals(s.type, ignoreCase = true)
        val status = s.statusInString.orEmpty()
        val on = isGroup && status.equals("on", ignoreCase = true)
        val timers = try {
            s.hasTimers()
        } catch (e: NullPointerException) {
            false
        }
        return DeviceUiModel(
            key = DeviceKey(KeySource.SCENE, s.idx),
            name = s.name.orEmpty(),
            status = UiText.Raw(if (isGroup) DomoticzValues.Scene.Type.GROUP else DomoticzValues.Scene.Type.SCENE),
            secondary = emptyList(),
            icon = intern(sceneIcon(isGroup)),
            cellState = if (isGroup) (if (on) CellState.ON else CellState.OFF) else CellState.STATELESS,
            category = DeviceCategory.NEUTRAL,
            lampColor = null,
            family = if (isGroup) DeviceFamily.GROUP else DeviceFamily.SCENE,
            level = null,
            tap = if (isGroup) TapAction.OPEN_SHEET else TapAction.PRESS_ON,
            controls = listOf(if (isGroup) DeviceControl.OnOff else DeviceControl.Activate),
            tileSpan = 1,
            spark = null,
            badges = if (s.isProtected) setOf(Badge.PROTECTED) else emptySet(),
            isFavorite = s.favoriteBoolean,
            isProtected = s.isProtected,
            meta = Meta(DeviceJson.lastUpdateMillis(s.lastUpdate), null, null, ""),
            hasTimers = timers,
            hasNotifications = false,
            cameraIdx = null,
            evohomeZoneState = null
        )
    }

    // region dispatch

    private fun classify(d: DevicesInfo, json: org.json.JSONObject): Core {
        val switchType = d.switchType
        if (d.switchTypeVal == 0 && switchType == null) return classifyByType(d)
        if (switchType == null) return unmapped(d)
        return when (d.switchTypeVal) {
            DomoticzValues.Device.Type.Value.ON_OFF,
            DomoticzValues.Device.Type.Value.MEDIAPLAYER,
            DomoticzValues.Device.Type.Value.DOORLOCK,
            DomoticzValues.Device.Type.Value.DOORLOCKINVERTED -> when (switchType) {
                DomoticzValues.Device.Type.Name.SECURITY,
                DomoticzValues.Device.Type.Name.EVOHOME -> unmapped(d)
                else -> toggle(d)
            }
            DomoticzValues.Device.Type.Value.X10SIREN -> x10Siren(d)
            DomoticzValues.Device.Type.Value.MOTION,
            DomoticzValues.Device.Type.Value.CONTACT,
            DomoticzValues.Device.Type.Value.DUSKSENSOR,
            DomoticzValues.Device.Type.Value.SMOKE_DETECTOR,
            DomoticzValues.Device.Type.Value.DOORBELL,
            DomoticzValues.Device.Type.Value.DOORCONTACT -> binarySensor(d)
            DomoticzValues.Device.Type.Value.PUSH_ON_BUTTON -> push(d, true)
            DomoticzValues.Device.Type.Value.PUSH_OFF_BUTTON -> push(d, false)
            DomoticzValues.Device.Type.Value.DIMMER -> dimmer(d, json)
            DomoticzValues.Device.Type.Value.BLINDPERCENTAGE,
            DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP -> blindsPercent(d)
            DomoticzValues.Device.Type.Value.BLINDS,
            DomoticzValues.Device.Type.Value.BLINDSTOP -> blinds(d, hasStop = canStop(d) || d.switchTypeVal == DomoticzValues.Device.Type.Value.BLINDSTOP)
            DomoticzValues.Device.Type.Value.BLINDVENETIAN,
            DomoticzValues.Device.Type.Value.BLINDVENETIANUS -> blinds(d, hasStop = true)
            DomoticzValues.Device.Type.Value.SELECTOR -> selector(d, json)
            else -> unmapped(d) // e.g. inverted blinds (6, 16): unknown to the app, shown read-only
        }
    }

    private fun classifyByType(d: DevicesInfo): Core = when (d.type) {
        DomoticzValues.Scene.Type.GROUP -> group(d)
        DomoticzValues.Scene.Type.SCENE -> scene(d)
        else -> unmapped(d)
    }

    // endregion

    // region switch families

    private fun toggle(d: DevicesInfo): Core {
        val on = d.statusBoolean
        return Core(
            family = DeviceFamily.TOGGLE, tap = TapAction.TOGGLE, status = data(d), icon = DomoticzIcons.getDeviceIcon(d),
            cell = cell(on), category = toggleCategory(d), controls = listOf(DeviceControl.Switch(on))
        )
    }

    /** Kept non-toggling as it is today: the siren shows its state and opens the sheet. */
    private fun x10Siren(d: DevicesInfo) = Core(
        family = DeviceFamily.TOGGLE, tap = TapAction.OPEN_SHEET, status = data(d), icon = DomoticzIcons.getDeviceIcon(d),
        cell = cell(d.statusBoolean), category = DeviceCategory.ALERT
    )

    private fun binarySensor(d: DevicesInfo) = Core(
        family = DeviceFamily.BINARY_SENSOR, tap = TapAction.OPEN_SHEET, status = data(d), icon = DomoticzIcons.getDeviceIcon(d),
        cell = cell(d.statusBoolean),
        category = if (d.switchTypeVal == DomoticzValues.Device.Type.Value.DUSKSENSOR) DeviceCategory.LIGHT else DeviceCategory.ALERT
    )

    private fun push(d: DevicesInfo, on: Boolean) = Core(
        family = DeviceFamily.PUSH, tap = if (on) TapAction.PRESS_ON else TapAction.PRESS_OFF, status = data(d),
        icon = DomoticzIcons.getDeviceIcon(d), cell = cell(d.statusBoolean), controls = listOf(DeviceControl.Push(on))
    )

    private fun dimmer(d: DevicesInfo, json: org.json.JSONObject): Core {
        val on = d.statusBoolean
        val sub = d.subType.orEmpty()
        val colour = sub.startsWith(DomoticzValues.Device.SubType.Name.RGB) || sub.startsWith(DomoticzValues.Device.SubType.Name.WW)
        val lamp = if (colour) DeviceJson.lampColor(json) else null
        return Core(
            family = if (colour) DeviceFamily.COLOR_LIGHT else DeviceFamily.DIMMER, tap = TapAction.TOGGLE,
            status = status(d), icon = DomoticzIcons.getDeviceIcon(d), cell = cell(on), category = DeviceCategory.LIGHT,
            controls = if (colour) listOf(DeviceControl.Switch(on), DeviceControl.ColorSwatch(lamp)) else listOf(DeviceControl.Switch(on)),
            level = levelOf(d), lampColor = lamp
        )
    }

    private fun blindsPercent(d: DevicesInfo): Core {
        val hasStop = canStop(d) || d.switchTypeVal == DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP
        return Core(
            family = DeviceFamily.BLINDS_PERCENT, tap = TapAction.TOGGLE, status = data(d), icon = DomoticzIcons.getDeviceIcon(d),
            cell = cell(d.statusBoolean), controls = listOf(DeviceControl.Blinds(hasStop)), span = 2, level = levelOf(d)
        )
    }

    private fun blinds(d: DevicesInfo, hasStop: Boolean) = Core(
        family = DeviceFamily.BLINDS, tap = TapAction.OPEN_SHEET, status = data(d), icon = DomoticzIcons.getDeviceIcon(d),
        cell = cell(d.statusBoolean), controls = listOf(DeviceControl.Blinds(hasStop)), span = 2
    )

    private fun selector(d: DevicesInfo, json: org.json.JSONObject): Core {
        val hidden = d.isLevelOffHidden
        val all = labels.levelNames(d).orEmpty()
        // Real Domoticz levels: position in the full list times 10, so hiding Off does not shift them.
        val options = all.mapIndexed { i, label -> Selector.Option(label, i * 10) }.let { if (hidden) it.drop(1) else it }
        val selected = (if (hidden) (if (d.level > 0) (d.level - 1) / 10 else -1) else d.level / 10)
            .takeIf { it in options.indices }
        val style = if (DeviceJson.selectorStyle(json) == 1 || options.size > SEGMENTED_MAX) Selector.Style.DROPDOWN else Selector.Style.SEGMENTED
        return Core(
            family = DeviceFamily.SELECTOR, tap = TapAction.OPEN_SHEET,
            status = if (selected != null) UiText.Raw(options[selected].label) else status(d),
            icon = DomoticzIcons.getDeviceIcon(d), cell = cell(d.statusBoolean),
            controls = listOf(Selector(options, selected, style)),
            span = if (style == Selector.Style.SEGMENTED) 2 else 1
        )
    }

    private fun group(d: DevicesInfo): Core {
        val text = d.data?.takeIf { it.isNotEmpty() } ?: d.status.orEmpty()
        val mixed = text.equals(MIXED, ignoreCase = true) || d.status.equals(MIXED, ignoreCase = true)
        return Core(
            family = DeviceFamily.GROUP, tap = TapAction.OPEN_SHEET, status = UiText.Raw(text), icon = sceneIcon(true),
            cell = cell(!mixed && d.statusBoolean), controls = listOf(DeviceControl.OnOff)
        )
    }

    private fun scene(d: DevicesInfo) = Core(
        family = DeviceFamily.SCENE, tap = TapAction.PRESS_ON,
        status = UiText.Raw(d.data?.takeIf { it.isNotEmpty() } ?: DomoticzValues.Scene.Type.SCENE),
        icon = sceneIcon(false), cell = CellState.STATELESS, controls = listOf(DeviceControl.Activate)
    )

    /** Not mapped (yet) or not supported: read-only, no tap. */
    private fun unmapped(d: DevicesInfo) = Core(
        family = DeviceFamily.UNKNOWN, tap = TapAction.NONE, status = data(d), icon = DomoticzIcons.getDeviceIcon(d),
        cell = cell(d.statusBoolean)
    )

    // endregion

    // region helpers

    private fun cell(on: Boolean) = if (on) CellState.ON else CellState.OFF

    private fun data(d: DevicesInfo) = UiText.Raw(d.data.orEmpty())

    /** The status text (dimmers show "Set Level: 50 %"); falls back to Data. */
    private fun status(d: DevicesInfo) = UiText.Raw(d.status?.takeIf { it.isNotEmpty() } ?: d.data.orEmpty())

    private fun sceneIcon(group: Boolean): DomoticzIcons.DeviceIcon {
        val img = (if (group) DomoticzValues.Scene.Type.GROUP else DomoticzValues.Scene.Type.SCENE).lowercase()
        return DomoticzIcons.getDeviceIcon(img, null, null, null, false, false, null)
    }

    /** MaxDimLevel 0 or absent means a 0..100 scale. Ported from SwitchesAdapter.configureDimmerSlider. */
    private fun levelOf(d: DevicesInfo): Level {
        val max = if (d.maxDimLevel <= 0) 100 else d.maxDimLevel
        val raw = d.level.coerceIn(0, max)
        return Level(raw, max, raw.toFloat() / max)
    }

    private fun canStop(d: DevicesInfo) = d.subType != null && DomoticzValues.canHandleStopButton(d)

    /** The Timers field is "true"/"false"; only an explicit "false" hides the timers chip (SwitchesAdapter:270). */
    private fun hasTimers(timers: String?) = timers.isNullOrEmpty() || !timers.equals("false", ignoreCase = true)

    /** Category of a plain switch from its custom image name, or from its TypeImg when it has no custom image. */
    private fun toggleCategory(d: DevicesInfo): DeviceCategory {
        val fromImage = if (d.useCustomImage) categoryOf(d.image) else null
        return fromImage ?: categoryOf(d.typeImg) ?: DeviceCategory.SWITCH
    }

    private fun categoryOf(name: String?): DeviceCategory? = when (name?.lowercase()) {
        "light", "lightbulb", "dimmer" -> DeviceCategory.LIGHT
        "heating", "fireplace" -> DeviceCategory.HEAT
        "fan", "cooling", "freezing" -> DeviceCategory.COOL
        "water", "irrigation" -> DeviceCategory.WATER
        "media", "tv", "speaker", "amplifier" -> DeviceCategory.MEDIA
        "alarm", "siren", "alert" -> DeviceCategory.ALERT
        else -> null
    }

    // endregion

    private companion object {
        /**
         * DomoticzIcons.DeviceIcon has no equals, and the data class equality DiffUtil relies on would then treat every
         * rebuilt model as changed. Handing out one instance per resource pair makes reference equality work.
         */
        private val icons = java.util.concurrent.ConcurrentHashMap<Long, DomoticzIcons.DeviceIcon>()

        fun intern(icon: DomoticzIcons.DeviceIcon): DomoticzIcons.DeviceIcon =
            icons.getOrPut((icon.onRes.toLong() shl 32) or (icon.offRes.toLong() and 0xFFFFFFFFL)) { icon }

        const val MIXED = "Mixed"
        const val SEGMENTED_MAX = 4
        const val LOW_BATTERY = 10
    }
}
