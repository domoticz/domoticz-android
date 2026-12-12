package nl.hnogames.domoticz.ui.device.color

/** What a page does with the card and the Details sheet of a colour light while a colour is sent (implemented by the device list adapter). */
interface ColorDeviceSync {
    /** Shows [argb] (null: white or a colour temperature) on the card and the Details sheet of device [idx] at once. */
    fun previewColor(idx: Int, argb: Int?)

    /** Fetches device [idx] alone from the server and shows its real state; the whole list is not loaded. */
    fun refreshDevice(idx: Int)

    /** Shows the state the list holds for [idx] again, which drops a preview. */
    fun revertDevice(idx: Int)
}

/** The result of a final colour command, for the sheet that is still open. [onResult] is false when nobody showed it (the sheet is gone). */
interface ColorOutcome {
    fun onResult(ok: Boolean, reason: String): Boolean

    /** The result of the brightness step of a command that has one (a refusal is worded for the brightness). */
    fun onLevelResult(ok: Boolean, reason: String): Boolean = onResult(ok, reason)

    /** The server did not take the passcode; true when the sheet shows it (it stays open), else the page does. */
    fun onWrongCode(): Boolean = false
}
