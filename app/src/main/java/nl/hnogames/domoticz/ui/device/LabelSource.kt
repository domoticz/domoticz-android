package nl.hnogames.domoticz.ui.device

import nl.hnogames.domoticzapi.Containers.DevicesInfo

/**
 * Where the mapper gets selector level names and thermostat modes. [DevicesInfo.getLevelNames] and
 * [DevicesInfo.getModes] decode HTML entities through android.text.Html, so the JVM tests use a fake instead.
 */
interface LabelSource {
    /** Selector level names in Domoticz order, including the hidden "Off" entry; null when the device has none. */
    fun levelNames(d: DevicesInfo): List<String>?

    /** Thermostat mode names; null when the device has none. */
    fun modes(d: DevicesInfo): List<String>?
}

object AndroidLabelSource : LabelSource {
    override fun levelNames(d: DevicesInfo): List<String>? = d.levelNames
    override fun modes(d: DevicesInfo): List<String>? = d.modes
}
