package nl.hnogames.domoticz.ui.device.color

import nl.hnogames.domoticz.ui.device.card.DebounceScheduler
import nl.hnogames.domoticz.ui.device.card.SendDebouncer

/** What the user chose in the colour sheet: a kelvin value (0..100) or an ARGB colour of the palette. */
sealed interface ColorValue {
    data class Kelvin(val value: Int) : ColorValue
    data class Rgb(val argb: Int) : ColorValue
}

/**
 * The sending rules of one open colour sheet. A device without a password sends live: a value goes out after a pause
 * ([SendDebouncer]). [finish] (the sheet is dismissed) sends the last value, only if it is not what went out already;
 * a protected device sends nothing live and asks for its password once, with that final value.
 * [send] gets the value and whether it is the final one (the page announces that one).
 */
class ColorSession(
    private val protectedDevice: Boolean,
    clock: () -> Long,
    scheduler: DebounceScheduler,
    private val send: (ColorValue, Boolean) -> Unit
) {
    private var current: ColorValue? = null
    private var lastSent: ColorValue? = null

    private val kelvinLive = SendDebouncer(clock, scheduler) { live(ColorValue.Kelvin(it)) }
    private val rgbLive = SendDebouncer(clock, scheduler) { live(ColorValue.Rgb(it)) }

    private fun live(value: ColorValue) {
        lastSent = value
        send(value, false)
    }

    fun onKelvin(kelvin: Int) {
        if (current is ColorValue.Rgb) rgbLive.flush()
        current = ColorValue.Kelvin(kelvin)
        if (!protectedDevice) kelvinLive.submit(kelvin)
    }

    fun onRgb(argb: Int) {
        if (current is ColorValue.Kelvin) kelvinLive.flush()
        current = ColorValue.Rgb(argb)
        if (!protectedDevice) rgbLive.submit(argb)
    }

    /** Sends what waits, now (the sheet is rebuilt, or goes away). */
    fun flush() {
        kelvinLive.flush()
        rgbLive.flush()
    }

    /** The sheet was dismissed: the last value goes out once more only when it did not go out yet. */
    fun finish() {
        kelvinLive.cancel()
        rgbLive.cancel()
        val value = finalValue(current, lastSent) ?: return
        lastSent = value
        send(value, true)
    }

    companion object {
        /** The value to send on dismiss: the last one chosen, unless nothing was chosen or it was sent already. */
        @JvmStatic
        fun finalValue(current: ColorValue?, lastSent: ColorValue?): ColorValue? = current?.takeIf { it != lastSent }
    }
}
