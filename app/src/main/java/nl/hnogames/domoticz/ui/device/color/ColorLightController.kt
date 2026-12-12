package nl.hnogames.domoticz.ui.device.color

import nl.hnogames.domoticz.ui.device.card.DebounceScheduler

/** What the colour sheet shows: the result of a final command (also one that arrived while the sheet was rebuilt). */
sealed interface ColorEvent {
    /** The server took a colour; [argb] is the colour for the swatch (null: white, a temperature, or a light command). */
    data class Applied(val argb: Int?) : ColorEvent

    data class Refused(val reason: String) : ColorEvent
}

/** Where the controller sends to: the sheet that is open now (it changes with a rotation). */
interface ColorSender {
    fun send(value: ColorValue, final: Boolean, outcome: ColorOutcome?)

    /** Asks the page for the real state of the device. */
    fun refresh()
}

/**
 * The state of one colour sheet without a view: the [ColorSession] and the outcome of each final value. It lives in the
 * ViewModel, so a rotation keeps it. Results go out as [ColorEvent]s; [isShown] says whether a sheet is there to show
 * them (a result nobody shows is reported to the page by [ColorCommands]). Pure, tested on the JVM.
 */
class ColorLightController(
    protectedDevice: Boolean,
    clock: () -> Long,
    scheduler: DebounceScheduler,
    private val isShown: () -> Boolean = { true },
    private val events: (ColorEvent) -> Unit
) {
    /** The open sheet's way to the page; null while there is no sheet (between a rotation's destroy and create). */
    var sender: ColorSender? = null

    /** The colour of the final value that waits for its answer (the swatch shows what was sent, not what came later). */
    private var pendingColor: Int? = null

    private val session = ColorSession(protectedDevice, clock, scheduler, { sender?.refresh() }) { value, final ->
        val color = (value as? ColorValue.Rgb)?.argb?.takeIf { it != ColorCommands.WHITE }
        if (final) pendingColor = color
        sender?.send(value, final, if (final) colorOutcome(value) else null)
    }

    fun onRgb(argb: Int) = session.onRgb(argb)

    fun onKelvin(k: Int) = session.onKelvin(k)

    fun release() = session.release()

    fun flush() = session.flush()

    fun finish() = session.finish()

    /** Night or full light starts: what waits is dropped and no colour is pending. */
    fun startLight() {
        pendingColor = null
        session.cancelLive()
    }

    /** The result of the final colour [value]: a failure clears only that value from the session. */
    fun colorOutcome(value: ColorValue): ColorOutcome = object : ColorOutcome {
        override fun onResult(ok: Boolean, reason: String): Boolean {
            if (!ok) session.rejected(value)
            return post(ok, reason)
        }
    }

    /** The result of the night or full light: an accepted one drops the pending colour, a failed one never marks a colour refused. */
    val lightOutcome: ColorOutcome = object : ColorOutcome {
        override fun onResult(ok: Boolean, reason: String): Boolean = lightResult(ok, reason)
    }

    fun lightResult(ok: Boolean, reason: String): Boolean {
        if (ok) session.reset()
        return post(ok, reason)
    }

    private fun post(ok: Boolean, reason: String): Boolean {
        if (!isShown()) return false
        events(if (ok) ColorEvent.Applied(pendingColor) else ColorEvent.Refused(reason))
        return true
    }
}
