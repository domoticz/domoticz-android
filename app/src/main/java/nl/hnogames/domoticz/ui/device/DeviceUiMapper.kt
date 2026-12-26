package nl.hnogames.domoticz.ui.device

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.SensorIdentity
import nl.hnogames.domoticz.ui.device.DeviceControl.Selector
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.DomoticzIcons
import nl.hnogames.domoticzapi.DomoticzValues

/**
 * Settings the mapper needs from the server config and the preferences.
 * [tempSign] and [windSign] are the units from the Domoticz config ("C", "F", "m/s", ...), empty when unknown.
 */
data class MapperConfig @JvmOverloads constructor(
    val tempSign: String = "",
    val windSign: String = "",
    val showCameras: Boolean = false
)

/**
 * Turns [DevicesInfo] and [SceneInfo] into [DeviceUiModel]s. Pure Kotlin: no Context, Html or Base64, so it runs
 * as a plain JVM test. The dispatch follows SwitchesAdapter/DashboardAdapter.setSwitchRowData; where the two differ the
 * Dashboard behaviour is used (it knows more devices).
 */
class DeviceUiMapper @JvmOverloads constructor(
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
        val secondary: List<UiText> = emptyList(),
        val level: Level? = null,
        val lampColor: Int? = null,
        val spark: SparkKey? = null,
        val evohomeZoneState: String? = null,
        val isEvohomeZone: Boolean = false,
        val isMixed: Boolean = false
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
            icon = core.icon,
            cellState = core.cell,
            category = core.category,
            lampColor = core.lampColor,
            family = core.family,
            level = core.level,
            tap = core.tap,
            controls = core.controls,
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
            hasTimers = core.family in TIMER_FAMILIES && hasTimers(d.timers),
            hasNotifications = d.hasNotifications(),
            cameraIdx = if (config.showCameras && d.usedByCamera && d.cameraIdx >= 0) d.cameraIdx else null,
            evohomeZoneState = core.evohomeZoneState,
            isEvohomeZone = core.isEvohomeZone,
            isMixed = core.isMixed,
            rangeBar = nl.hnogames.domoticz.ui.device.range.RangeBars.of(core.family, json),
            rangeFormat = nl.hnogames.domoticz.ui.device.range.RangeBars.editFormat(core.family, json)
        )
    }

    fun fromScene(s: SceneInfo): DeviceUiModel {
        val isGroup = DomoticzValues.Scene.Type.GROUP.equals(s.type, ignoreCase = true)
        val status = s.statusInString.orEmpty()
        val on = isGroup && status.equals("on", ignoreCase = true)
        return DeviceUiModel(
            key = DeviceKey(KeySource.SCENE, s.idx),
            name = s.name.orEmpty(),
            status = if (isGroup) groupStatus(status) else UiText.Raw(DomoticzValues.Scene.Type.SCENE),
            secondary = emptyList(),
            icon = sceneIcon(isGroup),
            cellState = if (isGroup) (if (on) CellState.ON else CellState.OFF) else CellState.STATELESS,
            category = DeviceCategory.NEUTRAL,
            lampColor = null,
            family = if (isGroup) DeviceFamily.GROUP else DeviceFamily.SCENE,
            level = null,
            tap = if (isGroup) TapAction.OPEN_SHEET else TapAction.PRESS_ON,
            controls = listOf(if (isGroup) DeviceControl.OnOff else DeviceControl.Activate),
            spark = null,
            badges = if (s.isProtected) setOf(Badge.PROTECTED) else emptySet(),
            isFavorite = s.favoriteBoolean,
            isProtected = s.isProtected,
            meta = Meta(DeviceJson.lastUpdateMillis(s.lastUpdate), null, null, ""),
            hasTimers = s.hasTimers(),
            hasNotifications = false,
            cameraIdx = null,
            evohomeZoneState = null,
            isMixed = isGroup && status.equals(MIXED, ignoreCase = true)
        )
    }

    /** "On", "Off" and "Mixed" are shown translated; anything else as the server reported it, "Group" when empty. */
    private fun groupStatus(status: String): UiText = when {
        status.equals("on", ignoreCase = true) -> UiText.Res(R.string.button_state_on)
        status.equals("off", ignoreCase = true) -> UiText.Res(R.string.button_state_off)
        status.equals("mixed", ignoreCase = true) -> UiText.Res(R.string.group_mixed)
        status.isEmpty() -> UiText.Raw(DomoticzValues.Scene.Type.GROUP)
        else -> UiText.Raw(status)
    }

    // region dispatch

    private fun classify(d: DevicesInfo, json: org.json.JSONObject): Core {
        val switchType = d.switchType
        // a scene or group row is never a device switch, whatever SwitchType the server sent with it
        when (d.type) {
            DomoticzValues.Scene.Type.GROUP -> return group(d)
            DomoticzValues.Scene.Type.SCENE -> return scene(d)
        }
        if (d.switchTypeVal == 0 && switchType == null) return classifyByType(d)
        if (switchType == null) return defaultSensor(d)
        return when (d.switchTypeVal) {
            DomoticzValues.Device.Type.Value.ON_OFF,
            DomoticzValues.Device.Type.Value.MEDIAPLAYER,
            DomoticzValues.Device.Type.Value.DOORLOCK,
            DomoticzValues.Device.Type.Value.DOORLOCKINVERTED -> when (switchType) {
                DomoticzValues.Device.Type.Name.SECURITY ->
                    if (d.subType == DomoticzValues.Device.SubType.Name.SECURITYPANEL) securityPanel(d) else defaultSensor(d)
                DomoticzValues.Device.Type.Name.EVOHOME ->
                    if (d.subType == DomoticzValues.Device.SubType.Name.EVOHOME) evohomeController(d) else defaultSensor(d)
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

    /** Devices without a switch type: scenes, groups, thermostats, heating and the sensors (the Dashboard order). */
    private fun classifyByType(d: DevicesInfo): Core {
        val type = d.type.orEmpty()
        val sub = d.subType.orEmpty()
        val utility = DomoticzValues.Device.Utility.Type.THERMOSTAT.equals(type, ignoreCase = true) ||
            DomoticzValues.Device.Utility.SubType.SETPOINT.equals(sub, ignoreCase = true) ||
            DomoticzValues.Device.Utility.SubType.SMARTWARES.equals(sub, ignoreCase = true)
        if (utility) return thermostat(d)
        if (DomoticzValues.Device.Utility.Type.GENERAL.equals(type, ignoreCase = true) &&
            DomoticzValues.Device.Utility.SubType.THERMOSTAT_MODE.equals(sub, ignoreCase = true)
        ) return thermostatMode(d)
        return when (type) {
            DomoticzValues.Scene.Type.GROUP -> group(d)
            DomoticzValues.Scene.Type.SCENE -> scene(d)
            DomoticzValues.Device.Utility.Type.HEATING -> heating(d)
            else -> defaultSensor(d)
        }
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

    /** Read-only as it is today: the siren shows its state and opens the sheet. */
    private fun x10Siren(d: DevicesInfo) = Core(
        family = DeviceFamily.BINARY_SENSOR, tap = TapAction.OPEN_SHEET, status = data(d), icon = DomoticzIcons.getDeviceIcon(d),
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
        val kelvin = if (colour && lamp == null) DeviceJson.lampKelvin(json) else null
        return Core(
            family = if (colour) DeviceFamily.COLOR_LIGHT else DeviceFamily.DIMMER, tap = TapAction.TOGGLE,
            status = status(d), icon = DomoticzIcons.getDeviceIcon(d), cell = cell(on), category = DeviceCategory.LIGHT,
            controls = if (colour) listOf(DeviceControl.Switch(on), DeviceControl.ColorSwatch(lamp, nl.hnogames.domoticz.ui.device.color.ColorLightMode.of(d.subType), kelvin)) else listOf(DeviceControl.Switch(on)),
            level = levelOf(d), lampColor = lamp
        )
    }

    private fun blindsPercent(d: DevicesInfo): Core {
        val hasStop = canStop(d) || d.switchTypeVal == DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP
        return Core(
            family = DeviceFamily.BLINDS_PERCENT, tap = TapAction.TOGGLE, status = data(d), icon = DomoticzIcons.getDeviceIcon(d),
            cell = cell(d.statusBoolean), controls = listOf(DeviceControl.Blinds(hasStop)), level = levelOf(d)
        )
    }

    private fun blinds(d: DevicesInfo, hasStop: Boolean) = Core(
        family = DeviceFamily.BLINDS, tap = TapAction.OPEN_SHEET, status = data(d), icon = DomoticzIcons.getDeviceIcon(d),
        cell = cell(d.statusBoolean), controls = listOf(DeviceControl.Blinds(hasStop))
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
            controls = listOf(Selector(options, selected, style))
        )
    }

    private fun group(d: DevicesInfo): Core {
        val text = d.data?.takeIf { it.isNotEmpty() } ?: d.status.orEmpty()
        val mixed = text.equals(MIXED, ignoreCase = true) || d.status.equals(MIXED, ignoreCase = true)
        return Core(
            family = DeviceFamily.GROUP, tap = TapAction.OPEN_SHEET, status = UiText.Raw(text), icon = sceneIcon(true),
            cell = cell(!mixed && d.statusBoolean), controls = listOf(DeviceControl.OnOff), isMixed = mixed
        )
    }

    private fun scene(d: DevicesInfo) = Core(
        family = DeviceFamily.SCENE, tap = TapAction.PRESS_ON,
        status = UiText.Raw(d.data?.takeIf { it.isNotEmpty() } ?: DomoticzValues.Scene.Type.SCENE),
        icon = sceneIcon(false), cell = CellState.STATELESS, controls = listOf(DeviceControl.Activate)
    )

    /** Not supported by the app (e.g. inverted blinds): read-only, no tap. */
    private fun unmapped(d: DevicesInfo) = Core(
        family = DeviceFamily.UNKNOWN, tap = TapAction.NONE, status = data(d), icon = DomoticzIcons.getDeviceIcon(d),
        cell = cell(d.statusBoolean)
    )

    // endregion

    // region security, evohome, thermostats, heating and sensors

    private fun securityPanel(d: DevicesInfo): Core {
        val armed = d.isSecurityArmed
        return Core(
            family = DeviceFamily.SECURITY, tap = TapAction.OPEN_SHEET, status = data(d), icon = DomoticzIcons.getDeviceIcon(d),
            cell = cell(armed), controls = listOf(DeviceControl.SecurityArm(armed))
        )
    }

    private fun evohomeController(d: DevicesInfo): Core {
        val raw = d.status.orEmpty()
        return Core(
            family = DeviceFamily.EVOHOME_CONTROLLER, tap = TapAction.OPEN_SHEET,
            status = UiText.ArrayMapped(R.array.evohome_states, R.array.evohome_state_names, raw),
            icon = DomoticzIcons.getDeviceIcon(d), cell = cell(d.statusBoolean), category = DeviceCategory.HEAT,
            controls = listOf(DeviceControl.EvohomeMode(raw))
        )
    }

    private fun setpoint(d: DevicesInfo) = DeviceControl.Setpoint(
        value = d.setPoint,
        step = if (d.hasStep()) d.step else DEFAULT_STEP,
        min = if (d.hasMin()) d.min else null,
        max = if (d.hasMax()) d.max else null,
        unit = d.vUnit
    )

    /** Thermostat, SetPoint and Smartwares devices; the Dashboard also shows their Modes (DashboardAdapter:782-847). */
    private fun thermostat(d: DevicesInfo): Core {
        val modes = labels.modes(d).orEmpty()
        val modeIndex = d.modeId.takeIf { it in modes.indices }
        val status: UiText = when {
            modeIndex != null -> UiText.Labeled(UiText.Res(R.string.set_mode), UiText.Raw(modes[modeIndex]))
            modes.isNotEmpty() -> data(d)
            d.setPoint.isNaN() -> data(d)
            else -> UiText.Labeled(UiText.Res(R.string.set_point), UiText.Raw(d.setPoint.toString()))
        }
        return Core(
            family = DeviceFamily.THERMOSTAT, tap = TapAction.OPEN_SHEET, status = status,
            icon = DomoticzIcons.getDeviceIcon(d, false), cell = CellState.ON, category = DeviceCategory.HEAT,
            controls = listOfNotNull(setpoint(d), if (modes.isNotEmpty()) DeviceControl.ModeSelector(modes, modeIndex) else null),
            spark = SparkKey(d.idx, "temp")
        )
    }

    private fun thermostatMode(d: DevicesInfo): Core {
        val modes = labels.modes(d).orEmpty()
        val modeIndex = d.modeId.takeIf { it in modes.indices }
        return Core(
            family = DeviceFamily.THERMOSTAT_MODE, tap = TapAction.OPEN_SHEET,
            status = if (modeIndex != null) UiText.Labeled(UiText.Res(R.string.set_mode), UiText.Raw(modes[modeIndex])) else data(d),
            icon = DomoticzIcons.getDeviceIcon(d, false), cell = CellState.ON,
            controls = listOf(DeviceControl.ModeSelector(modes, modeIndex))
        )
    }

    /** Type "Heating": an evohome zone is a thermostat, any other heating device is a read-only sensor. */
    private fun heating(d: DevicesInfo): Core {
        val sign = config.tempSign.ifEmpty { "C" }
        val t = d.temperature
        val sp = d.setPoint
        val known = !t.isNaN() && !sp.isNaN()
        val status = UiText.Labeled(UiText.Res(R.string.temperature), UiText.Raw(if (known) "$t $sign" else d.data.orEmpty()))
        val secondary = if (known) listOf(UiText.Labeled(UiText.Res(R.string.set_point), UiText.Raw("$sp $sign"))) else emptyList()
        if ("evohome" == d.hardwareName) {
            val evoFreezing = isFreezing(d, sign)
            return Core(
                family = DeviceFamily.THERMOSTAT, tap = TapAction.OPEN_SHEET, status = status, secondary = secondary,
                icon = temperatureIcon(d, evoFreezing), cell = CellState.ON,
                category = if (evoFreezing) DeviceCategory.COOL else DeviceCategory.HEAT,
                controls = listOf(setpoint(d)), evohomeZoneState = d.status, isEvohomeZone = true,
                spark = SparkKey(d.idx, "temp")
            )
        }
        val freezing = isFreezing(d, sign)
        return Core(
            family = DeviceFamily.SENSOR, tap = TapAction.OPEN_SHEET, status = status, secondary = secondary,
            icon = temperatureIcon(d, freezing), cell = CellState.ON,
            category = if (freezing) DeviceCategory.COOL else DeviceCategory.HEAT,
            spark = spark(d)
        )
    }

    /** Below 0 C or 30 F (DashboardAdapter:574-581). An unknown unit never counts as freezing. */
    private fun isFreezing(d: DevicesInfo, sign: String): Boolean =
        (sign == "C" && d.temperature < 0) || (sign == "F" && d.temperature < FREEZING_F)

    private fun temperatureIcon(d: DevicesInfo, freezing: Boolean): DomoticzIcons.DeviceIcon =
        DomoticzIcons.getDeviceIcon(
            d.typeImg, d.type, null, d.subType, false /* state: ignored */,
            freezing, if (freezing) "Freezing" else null
        )

    private fun spark(d: DevicesInfo): SparkKey? =
        GraphSensorResolver.forSparkline(d.type, d.subType)?.let { SparkKey(d.idx, it) }

    /** 4.0 as "4", 4.5 as "4.5". */
    private fun plainNumber(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()

    /** Every other device: sensors, meters, weather and text. The primary text is Data, the rest goes to [Core.secondary]. */
    private fun defaultSensor(d: DevicesInfo): Core {
        val isAlert = "alert".equals(d.typeImg, ignoreCase = true)
        val isText = "text".equals(d.typeImg, ignoreCase = true) || isAlert
        val rawData = d.data.orEmpty().replace(" Watt", "W")
        val multi = !isText && ';' in rawData
        val text = if (multi) sensorHeadline(d) else rawData
        val tempSign = config.tempSign
        val windSign = config.windSign
        val lines = ArrayList<UiText>()
        var informative = false // false: dim the icon when the status is "off"

        fun labeled(label: Int, value: String) = lines.add(UiText.Labeled(UiText.Res(label), UiText.Raw(value)))
        fun withUnit(value: Any?, unit: String) = "${value ?: ""} $unit".trim()

        if (!d.usage.isNullOrEmpty()) {
            informative = true
            lines.add(UiText.Labeled(UiText.Res(R.string.usage), UiText.Raw(netUsage(d))))
        }
        if (multi && d.type == "Wind") DeviceJson.gust(DeviceJson.parse(d.jsonObject))?.let { labeled(R.string.wind_gust, withUnit(it, windSign)) }
        if (!d.counterToday.isNullOrEmpty()) {
            informative = true
            labeled(R.string.today, d.counterToday)
        }
        if (!d.counterDelivToday.isNullOrEmpty()) {
            informative = true
            labeled(R.string.delivery, d.counterDelivToday)
        }
        if (!d.counter.isNullOrEmpty() && d.counter != d.data) labeled(R.string.total, d.counter)
        if (!d.counterDeliv.isNullOrBlank() && d.counterDeliv.trim().toDoubleOrNull() != 0.0) labeled(R.string.total_delivery, d.counterDeliv)
        if (d.type == "Wind") {
            informative = true
            lines.add(UiText.Join(listOf(UiText.Res(R.string.direction), UiText.Raw("${d.direction.orEmpty()} ${d.directionStr.orEmpty()}".trim())), " "))
        }
        if (!d.rain.isNullOrEmpty()) {
            informative = true
            labeled(R.string.rain, d.rain)
        }
        if (!d.rainRate.isNullOrEmpty()) {
            informative = true
            labeled(R.string.rainrate, d.rainRate)
        }
        if (!d.forecastStr.isNullOrEmpty()) lines.add(UiText.Raw(d.forecastStr))
        if (!d.speed.isNullOrEmpty()) labeled(R.string.speed, withUnit(d.speed, windSign))
        if (!d.dewPoint.isNaN()) labeled(R.string.dewPoint, withUnit(plainNumber(d.dewPoint), tempSign))
        if (!d.temperature.isNaN()) {
            informative = true
            labeled(R.string.temp, withUnit(d.temperature, tempSign))
        }
        if (d.barometer > 0) labeled(R.string.pressure, d.barometer.toString())
        if (!d.chill.isNullOrEmpty()) labeled(R.string.chill, withUnit(d.chill, tempSign))
        if (!d.humidityStatus.isNullOrEmpty()) labeled(R.string.humidity, d.humidityStatus)

        val typeImg = d.typeImg.orEmpty()
        if (typeImg == "counter" || typeImg == "current") informative = true
        val isLux = typeImg.equals("lux", ignoreCase = true) || "Lux".equals(d.type, ignoreCase = true)
        if (isLux) informative = true

        var category = if (isAlert) DeviceCategory.ALERT else if (isLux) DeviceCategory.LIGHT else DeviceCategory.NEUTRAL
        val icon: DomoticzIcons.DeviceIcon
        val cell: CellState
        if (typeImg == "temperature") {
            val freezing = isFreezing(d, tempSign)
            if (freezing) category = DeviceCategory.COOL
            icon = temperatureIcon(d, freezing)
            cell = CellState.ON
        } else {
            icon = DomoticzIcons.getDeviceIcon(d)
            cell = cell(d.statusBoolean || informative)
        }
        return Core(
            family = if (isText) DeviceFamily.TEXT else DeviceFamily.SENSOR, tap = TapAction.OPEN_SHEET, status = UiText.Raw(text),
            icon = icon, cell = cell, category = category, secondary = lines, spark = spark(d)
        )
    }

    /**
     * The one-part headline of a sensor whose Data is a ';'-separated record ("202.5;SSW;10;12;8.0;8.0"): the record itself is
     * never shown. Built from the named JSON fields, then the first numeric token, then the first non-empty token.
     */
    private fun sensorHeadline(d: DevicesInfo): String {
        val tokens = d.data.orEmpty().replace(" Watt", "W").split(';').map { it.trim() }.filter { it.isNotEmpty() }
        val type = d.type.orEmpty()
        val sub = d.subType.orEmpty()
        val named: String? = when {
            type == "Wind" -> {
                val speed = d.speed?.takeIf { it.isNotBlank() }?.let { "$it ${config.windSign}".trim() }
                listOfNotNull(speed, d.directionStr?.takeIf { it.isNotBlank() }).joinToString(" ").ifEmpty { null }
            }
            type == "P1 Smart Meter" || type == "Energy" || sub == "kWh" ->
                if (!d.usage.isNullOrEmpty()) netUsage(d) else d.counterToday?.takeIf { it.isNotBlank() }
            type == "Gas" || type == "RFXMeter" || sub == "Gas" || sub == "RFXMeter counter" || sub == "Counter Incremental" || sub == "Counter" ->
                d.counterToday?.takeIf { it.isNotBlank() } ?: d.counter?.takeIf { it.isNotBlank() }
            type == "Rain" -> d.rain?.takeIf { it.isNotBlank() } ?: tokens.firstOrNull()
            else -> null
        }
        if (named != null) return named
        return tokens.firstOrNull { it.toDoubleOrNull() != null } ?: tokens.firstOrNull().orEmpty()
    }

    /** Usage minus delivery for meters that report both (DashboardAdapter:483-497), otherwise the usage as reported. */
    private fun netUsage(d: DevicesInfo): String {
        val usage = d.usage.orEmpty()
        val deliv = d.usageDeliv
        if (!deliv.isNullOrEmpty()) {
            val net = usage.replace("Watt", "").trim().toIntOrNull()
            val back = deliv.replace("Watt", "").trim().toIntOrNull()
            if (net != null && back != null) return "${net - back}W"
        }
        return usage.replace(" Watt", "W")
    }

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

    private fun canStop(d: DevicesInfo) = d.subType != null && DomoticzValues.canHandleStopButton(d)

    /** The Timers field is "true"/"false"; only an explicit "false" hides the timers chip (SwitchesAdapter:270). */
    private fun hasTimers(timers: String?) = timers.isNullOrEmpty() || !timers.equals("false", ignoreCase = true)

    /** Category of a plain switch from its custom image name, or from its TypeImg when it has no custom image. */
    private fun toggleCategory(d: DevicesInfo): DeviceCategory {
        val fromImage = if (d.useCustomImage) categoryOf(d.image) else null
        // a switch which shows something about a phone is not a lamp, whatever its TypeImg says
        if (SensorIdentity.codeOf(d.hardwareName.orEmpty()) != null) return fromImage ?: DeviceCategory.SWITCH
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
        /** Only switch-like families honour the Timers field. */
        val TIMER_FAMILIES = setOf(
            DeviceFamily.TOGGLE, DeviceFamily.PUSH, DeviceFamily.DIMMER, DeviceFamily.COLOR_LIGHT, DeviceFamily.BLINDS,
            DeviceFamily.BLINDS_PERCENT, DeviceFamily.SELECTOR, DeviceFamily.SCENE, DeviceFamily.GROUP
        )

        const val MIXED = "Mixed"
        const val SEGMENTED_MAX = 4
        const val LOW_BATTERY = 10
        const val DEFAULT_STEP = 0.5
        const val FREEZING_F = 30
    }
}

/** MaxDimLevel 0 or absent means a 0..100 scale. Ported from SwitchesAdapter.configureDimmerSlider. */
internal fun levelOf(d: DevicesInfo): Level {
    val max = if (d.maxDimLevel <= 0) 100 else d.maxDimLevel
    val raw = d.level.coerceIn(0, max)
    return Level(raw, max, raw.toFloat() / max)
}
