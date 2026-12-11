package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/**
 * Keeps a refresh of the model from undoing what the user is doing in a control of the detail sheet: while the thumb
 * is down, while a value waits to be sent, and for [holdMs] after a send (the server has not answered yet) the control
 * keeps the user's value. [clock] is a monotonic clock in ms. Pure, tested on the JVM.
 */
class LiveEdit(private val clock: () -> Long, private val holdMs: Long = HOLD_MS) {
    /** The thumb is down. */
    var dragging: Boolean = false

    private var holdUntil = Long.MIN_VALUE

    /** True when the control must keep its value instead of applying the model; [pendingSend] is a value not sent yet. */
    fun busy(pendingSend: Boolean): Boolean = dragging || pendingSend || clock() < holdUntil

    /** True while the hold after a send runs (the device may not have answered yet). */
    fun holding(): Boolean = clock() < holdUntil

    /** A value was sent: the model is stale until the server answers. */
    fun sent() {
        holdUntil = clock() + holdMs
    }

    /** The model shows the value the user set: nothing to hold any more. */
    fun settled() {
        holdUntil = Long.MIN_VALUE
    }

    companion object {
        const val HOLD_MS = 2500L
    }
}

/** How the user sets the setpoint in the sheet. */
enum class SetpointInput {
    /** Shown only (a protected evohome zone is sent without a password, so the sheet does not offer it). */
    READ_ONLY,

    /** Every change is sent after a short pause. */
    LIVE,

    /** A protected thermostat: the change waits for the Set button, which asks the password per send. */
    CONFIRM;

    companion object {
        @JvmStatic
        fun of(layout: DetailLayout, model: DeviceUiModel): SetpointInput = when {
            layout.setpoint == null || !layout.setpointEditable -> READ_ONLY
            model.isProtected -> CONFIRM
            else -> LIVE
        }
    }
}

/** The widget a mode selector gets. */
object ModeStyle {
    /** Most modes shown as joined buttons. */
    const val MAX_SEGMENTS = 4

    /** Most characters of all labels together that still fit as joined buttons of a side sheet. */
    const val MAX_SEGMENT_CHARS = 28

    /** A few short modes are joined buttons, everything else (evohome has seven) is a dropdown. */
    @JvmStatic
    fun of(modes: DeviceControl.ModeSelector): DeviceControl.Selector.Style =
        if (modes.modes.size in 1..MAX_SEGMENTS && modes.modes.sumOf { it.length } <= MAX_SEGMENT_CHARS) DeviceControl.Selector.Style.SEGMENTED
        else DeviceControl.Selector.Style.DROPDOWN

    /** The mode selector as the card's selector control (option level is the index), so its binders draw it. */
    @JvmStatic
    fun asSelector(modes: DeviceControl.ModeSelector): DeviceControl.Selector = DeviceControl.Selector(
        options = modes.modes.mapIndexed { i, label -> DeviceControl.Selector.Option(label, i) },
        selectedIndex = modes.selectedIndex,
        style = of(modes)
    )
}
