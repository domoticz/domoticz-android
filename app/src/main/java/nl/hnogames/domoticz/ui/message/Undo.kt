package nl.hnogames.domoticz.ui.message

import android.content.Context
import android.view.View
import androidx.core.util.Consumer
import androidx.lifecycle.ViewModel
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Containers.UserVariableInfo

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

    /** Told when a used offer is put back, by the page which shows the offers of this slot. */
    var onRestored: Runnable? = null

    /** Offers [value] again after what was done with it failed; a newer offer keeps its place. */
    fun restore(value: Any) {
        if (peek() != null) return
        put(value)
        onRestored?.run()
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
    /** Undo was tried and did not go through. */
    val failed: Boolean = false,
) {
    /** The old value may only go back over the one which was written here, on the same server. */
    fun restorable(serverNow: String?, nameNow: String?, typeNow: String?, valueNow: String?): Boolean =
        serverNow == server && nameNow == name && typeNow == type && valueNow == after

    /** The old value is there already, as after a write which got no answer. */
    fun restored(serverNow: String?, nameNow: String?, typeNow: String?, valueNow: String?): Boolean =
        serverNow == server && nameNow == name && typeNow == type && valueNow == before

    override fun toString() = "VariableChange"
}

/** Undo of a [VariableChange], whose offer is used up: what does not go through is offered again. */
object VariableUndo {
    interface Page {
        /** Whether the page which was asked is still there. */
        fun alive(): Boolean
        fun server(): String?

        /** Reads the variable from the server; null when it cannot be had. */
        fun read(idx: Int, found: Consumer<UserVariableInfo?>)
        fun write(value: String, variable: UserVariableInfo, done: Consumer<Boolean>)

        /** Nothing was left to write. */
        fun done()

        /** Changed elsewhere since: nothing was written. */
        fun refused()
    }

    @JvmStatic
    fun run(change: VariableChange, slot: UndoSlot, page: Page) {
        val again = change.copy(failed = true)
        page.read(change.idx) { now ->
            val server = page.server()
            when {
                !page.alive() || now == null -> slot.restore(again)
                change.restorable(server, now.name, now.type, now.value) ->
                    page.write(change.before, now) { written -> if (!written) slot.restore(again) }
                change.restored(server, now.name, now.type, now.value) -> page.done()
                else -> page.refused()
            }
        }
    }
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
