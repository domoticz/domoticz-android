package nl.hnogames.domoticz.ui.device.color

import nl.hnogames.domoticz.ui.device.card.DebounceScheduler
import nl.hnogames.domoticz.ui.device.card.SendDebouncer

/** What the user chose in the colour sheet: a kelvin value (0..100) or an ARGB colour of the palette. */
sealed interface ColorValue {
    data class Kelvin(val value: Int) : ColorValue
    data class Rgb(val argb: Int) : ColorValue

    companion object {
        /** The colour [argb] if there is one, else the white [kelvin]; null when neither is known. */
        fun of(argb: Int?, kelvin: Int?): ColorValue? = argb?.let { Rgb(it) } ?: kelvin?.let { Kelvin(it) }
    }
}

/**
 * The sending rules of one open colour sheet. A device without a password sends live: a value goes out after a pause
 * ([SendDebouncer]). [finish] (the sheet is dismissed) sends the last value, only if it is not what went out already.
 * A protected device sends nothing at all: it only stages the value, which [staged] gives to an explicit Set.
 * [release] (the finger left the palette or the slider) sends the chosen value as a final one, so the result can be
 * shown while the sheet is open. [send] gets the value and whether it is the final one (the page announces that one);
 * [refresh] asks the page for the real state of the device when the sheet closes after live values only. While
 * [canSend] is false (no sheet to send through) a value is not marked as sent, so it stays pending.
 */
class ColorSession(
    private val protectedDevice: Boolean,
    clock: () -> Long,
    scheduler: DebounceScheduler,
    private val refresh: () -> Unit = {},
    private val canSend: () -> Boolean = { true },
    private val send: (ColorValue, Boolean) -> Unit
) {
    private var current: ColorValue? = null
    private var lastSent: ColorValue? = null
    private var liveSinceFinal = false

    /** The value the user chose last (staged on a protected device, which sends it with Set only). */
    val staged: ColorValue? get() = current

    /** Takes back a staged value after the sheet was rebuilt (nothing is sent for it). */
    fun restore(value: ColorValue?) {
        current = value
    }

    private val kelvinLive = SendDebouncer(clock, scheduler) { live(ColorValue.Kelvin(it)) }
    private val rgbLive = SendDebouncer(clock, scheduler) { live(ColorValue.Rgb(it)) }

    private fun live(value: ColorValue) {
        if (!canSend()) return
        lastSent = value
        liveSinceFinal = true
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

    /**
     * The finger left the palette or the slider: the chosen value goes out now as the final one. Nothing for a
     * protected device, which sends once (with its password) when the sheet is dismissed.
     */
    fun release() {
        if (protectedDevice) return
        val value = current ?: return
        if (!canSend()) return
        // a second release, or a tap that changed nothing, has nothing new to send
        if (!liveSinceFinal && value == lastSent) return
        kelvinLive.cancel()
        rgbLive.cancel()
        lastSent = value
        liveSinceFinal = false
        send(value, true)
    }

    /**
     * A ready-made value (a preset chip) is chosen: it replaces what waits and goes out at once as the final one, unless
     * it is what went out already. A protected device only stages it.
     */
    fun choose(value: ColorValue) {
        cancelLive()
        current = value
        release()
    }

    /**
     * The server refused or failed the final [value]: it is not what the device shows, so the same value released (or
     * dismissed) again goes out again.
     */
    fun rejected(value: ColorValue) {
        // a late refusal of an older send must not clear a newer one
        if (lastSent == value) lastSent = null
    }

    /** Drops the live values that wait for their pause, so none goes out after a command that replaces them. */
    fun cancelLive() {
        kelvinLive.cancel()
        rgbLive.cancel()
    }

    /** The night or full light was accepted: what was chosen before is gone, so nothing is pending or resent on dismiss. */
    fun reset() {
        cancelLive()
        current = null
        lastSent = null
        liveSinceFinal = false
    }

    /**
     * The sheet was dismissed: the last value goes out once more only when it did not go out yet. Live values that
     * were never followed by a final one make the page refresh the device instead.
     */
    fun finish() {
        // a protected device sends only with Set; dismissing drops what was staged
        if (protectedDevice) return
        kelvinLive.cancel()
        rgbLive.cancel()
        val value = finalValue(current, lastSent)
        if (value != null && !canSend()) return
        val refreshOnly = shouldRefreshOnDismiss(liveSinceFinal, value != null)
        liveSinceFinal = false
        if (value != null) {
            lastSent = value
            send(value, true)
        } else if (refreshOnly) {
            refresh()
        }
    }

    companion object {
        /** Whether closing the sheet refreshes the device: live values went out and no final value follows (a final one refreshes itself). */
        @JvmStatic
        fun shouldRefreshOnDismiss(liveSinceFinal: Boolean, finalPending: Boolean): Boolean = liveSinceFinal && !finalPending

        /** The value to send on dismiss: the last one chosen, unless nothing was chosen or it was sent already. */
        @JvmStatic
        fun finalValue(current: ColorValue?, lastSent: ColorValue?): ColorValue? = current?.takeIf { it != lastSent }
    }
}
