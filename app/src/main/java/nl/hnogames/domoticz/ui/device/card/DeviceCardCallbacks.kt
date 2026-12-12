package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/** What a [DeviceCardView] reports. The favourite action is not on the card face, it is in the detail sheet. */
interface DeviceCardCallbacks {
    /** Tap on the card body. */
    fun onBody(m: DeviceUiModel)

    /** Long-press on the card body. Only called when dragging is off. */
    fun onLongPress(m: DeviceUiModel)

    /**
     * A control was used. [arg] depends on [c]: for [DeviceControl.OnOff] it is [ARG_ON] or [ARG_OFF], for
     * [DeviceControl.Activate] it is [ARG_ON].
     */
    fun onControl(m: DeviceUiModel, c: DeviceControl, arg: Int)

    /**
     * The level of a card with a level was set: dragged on the card body, or stepped with the keys or the accessibility
     * actions (sent after 700ms of idle). [raw] is on the device's own scale, 0..max. Does nothing by default.
     */
    fun onLevel(m: DeviceUiModel, raw: Int) {}

    /**
     * The sideways level drag of the card was claimed ([active] true) or ended (false: lifted, cancelled, recycled).
     * The list keeps the touch helper from starting a reorder while it is active. Does nothing by default.
     */
    fun onFillDrag(active: Boolean) {}

    /** TalkBack action "Details" of a tile in sort mode (which has no long-press). Does nothing by default. */
    fun onDetails(m: DeviceUiModel) {}

    /** Tap on the camera snapshot of the card. Does nothing by default. */
    fun onSnapshot(m: DeviceUiModel) {}

    companion object {
        const val ARG_OFF = 0
        const val ARG_ON = 1
    }
}
