package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ads.AdSlot
import nl.hnogames.domoticz.ui.device.CellState
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceJson
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticz.ui.device.Level
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticz.ui.device.color.ColorCommands
import nl.hnogames.domoticz.ui.device.color.ColorValue
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues

/**
 * Builds the card models of a device list, keyed by [DeviceKey], and changes a model at once for a command that was
 * just sent ("optimistic"). The adapter puts the real state back with [DeviceUiMapper] when the send ends, so none of
 * this is ever kept longer than one round trip.
 */
object DeviceCardModels {
    /** Where a row of a device list lives: scene and group rows are in the scenes table, everything else in the devices table. */
    @JvmStatic
    fun keyOf(d: DevicesInfo): DeviceKey {
        val sceneRow = d.type == DomoticzValues.Scene.Type.SCENE || d.type == DomoticzValues.Scene.Type.GROUP
        return DeviceKey(if (sceneRow) KeySource.SCENE else KeySource.DEVICE, d.idx)
    }

    /** Maps every device except the ad placeholder, in list order. */
    @JvmStatic
    fun build(list: List<DevicesInfo>, mapper: DeviceUiMapper): LinkedHashMap<DeviceKey, DeviceUiModel> {
        val result = LinkedHashMap<DeviceKey, DeviceUiModel>(list.size * 2)
        for (d in list) {
            if (AdSlot.isAd(d.idx)) continue
            val model = mapper.fromDevice(d)
            result[model.key] = model
        }
        return result
    }

    /** Stable RecyclerView id: unique per source and idx, so a scene and a device with the same idx differ. */
    @JvmStatic
    fun stableId(key: DeviceKey): Long = (key.source.ordinal.toLong() shl 32) or (key.idx.toLong() and 0xffffffffL)

    /** The custom sort entry of [key]: "idx" for a device (what was always saved), "s:idx" for a scene or group. */
    @JvmStatic
    fun sortToken(key: DeviceKey): String = if (key.source == KeySource.SCENE) "$SCENE_PREFIX${key.idx}" else key.idx.toString()

    /** The key of a saved sort entry; a bare idx from before scenes were sorted too is a device. Null when it is neither. */
    @JvmStatic
    fun parseSortToken(token: String): DeviceKey? {
        if (token.startsWith(SCENE_PREFIX)) return token.substring(SCENE_PREFIX.length).toIntOrNull()?.let { DeviceKey(KeySource.SCENE, it) }
        return token.toIntOrNull()?.let { DeviceKey(KeySource.DEVICE, it) }
    }

    /**
     * The key a saved sort entry stands for in a list that has the keys [available]. A bare idx is a device, except
     * when the list has no such device but has a scene or group with that idx: orders saved before scenes were
     * sorted by source hold bare idx values for them too, and they keep their place that way.
     */
    @JvmStatic
    fun resolveSortKey(token: String, available: Set<DeviceKey>): DeviceKey? {
        val key = parseSortToken(token) ?: return null
        if (key.source == KeySource.DEVICE && key !in available) {
            val scene = DeviceKey(KeySource.SCENE, key.idx)
            if (scene in available) return scene
        }
        return key
    }

    /** The sort entries to save for [items] in their current order; the ad is never part of it. */
    @JvmStatic
    fun sortTokens(items: List<DevicesInfo>): List<String> =
        items.filterNot { AdSlot.isAd(it.idx) }.map { sortToken(keyOf(it)) }

    private const val SCENE_PREFIX = "s:"

    /**
     * [model] as it is expected to look once [command] succeeded: a switch, a level or a selector. Any other command
     * leaves the model as it is (blinds, buttons and dialogs show the real state after the refresh).
     */
    @JvmStatic
    fun optimistic(model: DeviceUiModel, command: DeviceCommand): DeviceUiModel = when (command.kind) {
        DeviceCommand.Kind.SWITCH -> withOn(model, command.flag)
        DeviceCommand.Kind.DIMMER -> withLevel(model, command.arg)
        // the arg of a selector command is the level minus 10; the fragment adds it back
        DeviceCommand.Kind.SELECTOR -> withSelectorLevel(model, command.arg + DeviceCardActions.SELECTOR_OFFSET)
        else -> model
    }

    /** [model] switched on or off; a group is on or off and no longer mixed. The same model for anything else (a scene, a sensor). */
    @JvmStatic
    fun withOn(model: DeviceUiModel, on: Boolean): DeviceUiModel {
        if (model.family == DeviceFamily.GROUP && model.controls.any { it is DeviceControl.OnOff }) {
            return model.copy(
                cellState = if (on) CellState.ON else CellState.OFF,
                status = UiText.Res(if (on) R.string.button_state_on else R.string.button_state_off),
                isMixed = false
            )
        }
        if (model.controls.none { it is DeviceControl.Switch }) return model
        return model.copy(
            cellState = if (on) CellState.ON else CellState.OFF,
            status = UiText.Res(if (on) R.string.button_state_on else R.string.button_state_off),
            controls = model.controls.map { if (it is DeviceControl.Switch) DeviceControl.Switch(on) else it }
        )
    }

    /**
     * [model] at [raw] on the device's own scale, kept within 0..max. A dimmer or colour light is on above 0; a
     * blind only changes its level. The same model for a device without a level.
     */
    @JvmStatic
    fun withLevel(model: DeviceUiModel, raw: Int): DeviceUiModel {
        val level = model.level ?: return model
        val clamped = raw.coerceIn(0, level.max)
        val updated = model.copy(
            level = Level(clamped, level.max, clamped.toFloat() / level.max),
            status = UiText.Raw(LevelPercent.format(clamped, level.max))
        )
        if (model.family == DeviceFamily.BLINDS_PERCENT) return updated
        return withOn(updated, clamped > 0).copy(status = updated.status)
    }

    /**
     * [model] showing the lamp colour [argb] (null for white or a colour temperature, which have no colour to show),
     * on the card and on the swatch control of the Details sheet. A [level] also moves the level like [withLevel]. The
     * same model for a device without a colour swatch (a plain dimmer, a sensor).
     */
    @JvmStatic
    @JvmOverloads
    fun withColor(model: DeviceUiModel, argb: Int?, level: Int? = null): DeviceUiModel {
        if (model.controls.none { it is DeviceControl.ColorSwatch }) return model
        val colored = model.copy(
            lampColor = argb,
            controls = model.controls.map { if (it is DeviceControl.ColorSwatch) it.copy(color = argb, kelvin = null) else it }
        )
        return if (level != null) withLevel(colored, level) else colored
    }

    /**
     * [model] showing [value]: an RGB colour sets the colour and clears the white; a kelvin sets the white and clears the
     * colour; white (opaque white RGB) is the neutral white, as the mapper shows a white lamp; null shows nothing known.
     * A [level] also moves the level like [withLevel]. The same model for a device without a colour swatch.
     */
    @JvmStatic
    fun withColorValue(model: DeviceUiModel, value: ColorValue?, level: Int?): DeviceUiModel {
        if (model.controls.none { it is DeviceControl.ColorSwatch }) return model
        var argb: Int? = null
        var kelvin: Int? = null
        when (value) {
            is ColorValue.Rgb -> if (value.argb == ColorCommands.WHITE) kelvin = DeviceJson.NEUTRAL_KELVIN else argb = value.argb
            is ColorValue.Kelvin -> kelvin = value.value
            null -> Unit
        }
        val colored = model.copy(
            lampColor = argb,
            controls = model.controls.map { if (it is DeviceControl.ColorSwatch) it.copy(color = argb, kelvin = kelvin) else it }
        )
        return if (level != null) withLevel(colored, level) else colored
    }

    /** [model] with the option of the real Domoticz [level] selected; the same model when it has no such option. */
    @JvmStatic
    fun withSelectorLevel(model: DeviceUiModel, level: Int): DeviceUiModel {
        val selector = model.controls.filterIsInstance<DeviceControl.Selector>().firstOrNull() ?: return model
        val index = selector.options.indexOfFirst { it.level == level }
        if (index < 0) return model
        return model.copy(
            status = UiText.Raw(selector.options[index].label),
            controls = model.controls.map { if (it === selector) selector.copy(selectedIndex = index) else it }
        )
    }
}

/** The status text of a level, in the words of the server ("Set Level: 60 %"), so it does not change when the refresh arrives. */
internal object LevelPercent {
    fun format(raw: Int, max: Int): String = "Set Level: ${LevelFillMath.percent(raw, max)} %"
}
