package nl.hnogames.domoticz.ui.message

import android.content.Context
import android.view.View
import androidx.lifecycle.ViewModel
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper

/**
 * What one offer of Undo can bring back, and until when. It lives in memory only: with the process gone, what was done
 * stands. Main thread only.
 */
class UndoSlot(private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var what: Any? = null
    private var until = 0L

    fun put(value: Any) {
        what = value
        until = clock() + MessageRules.WITH_ACTION
    }

    fun peek(): Any? = what?.takeIf { left() > 0 }

    /** The milliseconds the offer still has; 0 without one. */
    fun left(): Int = if (what == null) 0 else (until - clock()).coerceAtLeast(0).toInt()

    /** True once for [value], while it is what is offered. A bar which is still up may be tapped a little late. */
    fun take(value: Any): Boolean {
        if (what !== value) return false
        what = null
        return true
    }

    fun drop() {
        what = null
    }
}

/** Keeps the offer of a screen over a rotation. */
class UndoViewModel : ViewModel() {
    val slot = UndoSlot()
}

/** A user variable which was given another value. */
data class VariableChange(
    val server: String, val idx: Int, val name: String?, val type: String?, val before: String, val after: String,
) {
    /** The old value may only go back over the one which was written here, on the same server. */
    fun restorable(serverNow: String?, nameNow: String?, typeNow: String?, valueNow: String?): Boolean =
        serverNow == server && nameNow == name && typeNow == type && valueNow == after

    override fun toString() = "VariableChange"
}

object UndoBar {
    /**
     * Offers Undo on [view] for what [slot] holds, for as long as it has left. [above] is what the bar must not cover.
     */
    @JvmStatic
    @JvmOverloads
    fun show(view: View, text: String, slot: UndoSlot, above: View? = null, undo: Runnable) {
        val what = slot.peek() ?: return
        val message = AppMessage(
            text, MessageKind.UNDO, actionLabel = view.context.getString(R.string.undo),
            action = { if (slot.take(what)) undo.run() },
        )
        AppMessages.offer(view, message, object : Snackbar.Callback() {
            override fun onDismissed(bar: Snackbar?, event: Int) {
                // turned down by the user; a bar which went with its screen is offered again
                if (event == DISMISS_EVENT_SWIPE) slot.take(what)
            }
        }, above, slot.left())
    }

    /** Names the server in use; null when there is none. */
    @JvmStatic
    fun server(context: Context): String? = runCatching {
        val server = StaticHelper.getServerUtil(context).activeServer
        "${server.serverUniqueId}\n${server.serverName}"
    }.getOrNull()
}
