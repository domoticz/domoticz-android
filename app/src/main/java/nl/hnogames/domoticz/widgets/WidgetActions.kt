package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues

/** What a widget tap sends: the Domoticz set-URL kind and the action value (see [DomoticzValues.Json.Url.Set]). */
data class WidgetCommand(val jsonUrl: Int, val jsonAction: Int)

/** Which buttons a device widget offers; the icon itself toggles for every kind except [NONE]. */
enum class WidgetButtonKind {
    /** Not toggleable: the icon opens the app. */
    NONE,

    /** Single toggle (scenes, push buttons, locks, ...). */
    SINGLE,

    /** On/off (switches, dimmers, selectors, groups, ...). */
    ON_OFF,

    /** Blinds with a stop button next to the up/down toggle. */
    BLIND_STOP
}

/** The decisions DomoticzWidget makes before it calls the server. */
object WidgetActions {
    @JvmStatic
    fun buttonKind(device: DevicesInfo): WidgetButtonKind {
        if (device.switchTypeVal == 0 && device.switchType.isNullOrEmpty()) {
            return when (device.type) {
                DomoticzValues.Scene.Type.SCENE -> WidgetButtonKind.SINGLE
                DomoticzValues.Scene.Type.GROUP -> WidgetButtonKind.ON_OFF
                else -> WidgetButtonKind.NONE
            }
        }
        return when (device.switchTypeVal) {
            DomoticzValues.Device.Type.Value.ON_OFF,
            DomoticzValues.Device.Type.Value.MEDIAPLAYER,
            DomoticzValues.Device.Type.Value.DOORCONTACT,
            DomoticzValues.Device.Type.Value.DIMMER,
            DomoticzValues.Device.Type.Value.SELECTOR -> WidgetButtonKind.ON_OFF

            DomoticzValues.Device.Type.Value.X10SIREN,
            DomoticzValues.Device.Type.Value.PUSH_ON_BUTTON,
            DomoticzValues.Device.Type.Value.PUSH_OFF_BUTTON,
            DomoticzValues.Device.Type.Value.SMOKE_DETECTOR,
            DomoticzValues.Device.Type.Value.DOORBELL,
            DomoticzValues.Device.Type.Value.DOORLOCK,
            DomoticzValues.Device.Type.Value.DOORLOCKINVERTED -> WidgetButtonKind.SINGLE

            DomoticzValues.Device.Type.Value.BLINDVENETIAN,
            DomoticzValues.Device.Type.Value.BLINDVENETIANUS,
            DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP,
            DomoticzValues.Device.Type.Value.BLINDSTOP -> WidgetButtonKind.BLIND_STOP

            DomoticzValues.Device.Type.Value.BLINDPERCENTAGE -> WidgetButtonKind.ON_OFF

            // BLINDS may or may not have a stop button, depending on the sub type
            DomoticzValues.Device.Type.Value.BLINDS ->
                if (DomoticzValues.canHandleStopButton(device)) WidgetButtonKind.BLIND_STOP else WidgetButtonKind.ON_OFF

            else -> WidgetButtonKind.NONE
        }
    }

    @JvmStatic
    fun isBlind(switchType: Int): Boolean =
        switchType == DomoticzValues.Device.Type.Value.BLINDS ||
            switchType == DomoticzValues.Device.Type.Value.BLINDSTOP ||
            switchType == DomoticzValues.Device.Type.Value.BLINDPERCENTAGE ||
            switchType == DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP ||
            switchType == DomoticzValues.Device.Type.Value.BLINDVENETIAN ||
            switchType == DomoticzValues.Device.Type.Value.BLINDVENETIANUS

    /** The command for a tap on the icon: flips the current state. */
    @JvmStatic
    fun toggleCommand(device: DevicesInfo): WidgetCommand {
        val switchType = device.switchTypeVal
        if (isBlind(switchType)) return blindToggleCommand(device)

        val currentState = device.statusBoolean
        val newState = !currentState
        val type = device.type

        return when {
            type == DomoticzValues.Scene.Type.GROUP || type == DomoticzValues.Scene.Type.SCENE ->
                WidgetCommand(
                    DomoticzValues.Json.Url.Set.SCENES,
                    if (newState) DomoticzValues.Scene.Action.ON else DomoticzValues.Scene.Action.OFF
                )
            // inverted door locks: on is the locked state, which Domoticz sends as off
            switchType == DomoticzValues.Device.Type.Value.DOORLOCKINVERTED ->
                WidgetCommand(
                    DomoticzValues.Json.Url.Set.SWITCHES,
                    if (newState) DomoticzValues.Device.Switch.Action.OFF else DomoticzValues.Device.Switch.Action.ON
                )
            // selectors: off (level 0) when on, first level (10) when off
            switchType == DomoticzValues.Device.Type.Value.SELECTOR ->
                WidgetCommand(
                    DomoticzValues.Json.Url.Set.SWITCHES,
                    if (currentState) DomoticzValues.Device.Switch.Action.OFF else DomoticzValues.Device.Switch.Action.ON
                )
            else -> WidgetCommand(
                DomoticzValues.Json.Url.Set.SWITCHES,
                if (newState) DomoticzValues.Device.Switch.Action.ON else DomoticzValues.Device.Switch.Action.OFF
            )
        }
    }

    /** Blinds: venetian and "+ stop" types use OPEN/CLOSE, the others the (inverted) switch ON/OFF. */
    @JvmStatic
    fun blindToggleCommand(device: DevicesInfo): WidgetCommand {
        val switchType = device.switchTypeVal
        val useBlindActions = switchType == DomoticzValues.Device.Type.Value.BLINDVENETIAN ||
            switchType == DomoticzValues.Device.Type.Value.BLINDVENETIANUS ||
            switchType == DomoticzValues.Device.Type.Value.BLINDSTOP ||
            switchType == DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP

        val action = if (useBlindActions) {
            val status = device.status
            if (status != null && (status == DomoticzValues.Device.Blind.State.OPEN ||
                    status == DomoticzValues.Device.Blind.State.ON || status.contains("Open"))
            ) DomoticzValues.Device.Blind.Action.CLOSE else DomoticzValues.Device.Blind.Action.OPEN
        } else {
            if (device.statusBoolean) DomoticzValues.Device.Switch.Action.OFF else DomoticzValues.Device.Switch.Action.ON
        }
        return WidgetCommand(DomoticzValues.Json.Url.Set.SWITCHES, action)
    }

    @JvmStatic
    fun stopCommand(): WidgetCommand =
        WidgetCommand(DomoticzValues.Json.Url.Set.SWITCHES, DomoticzValues.Device.Blind.Action.STOP)
}
