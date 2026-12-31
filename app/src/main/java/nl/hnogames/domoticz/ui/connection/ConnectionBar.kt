package nl.hnogames.domoticz.ui.connection

import android.content.Context
import android.text.format.DateUtils
import android.view.View
import android.widget.TextView
import nl.hnogames.domoticz.R
import java.text.DateFormat

/** What the bar shows. It names no server. [ofList] says that [lastUpdate] is the age of the list in view. */
data class ConnectionBarModel(val title: Int, val busy: Boolean, val lastUpdate: Long?, val ofList: Boolean = false) {
    companion object {
        /**
         * Null for no bar. Nothing shows while the app is [locked], nor over a page which tells the error itself. The
         * time is that of the list in view ([listAt]), else of the last answer. The bar stays while that list is
         * [stale], also when another request got an answer.
         */
        fun of(
            state: ConnectionState, locked: Boolean, errorPage: Boolean, listAt: Long? = null, stale: Boolean = false,
        ): ConnectionBarModel? {
            if (locked || errorPage) return null
            val title = when (state.phase) {
                ConnectionState.Phase.OK -> if (stale) R.string.connection_list_stale else return null
                ConnectionState.Phase.NO_NETWORK -> R.string.connection_no_network
                ConnectionState.Phase.UNREACHABLE -> R.string.connection_unreachable
                ConnectionState.Phase.RECONNECTING -> R.string.connection_connecting
            }
            return ConnectionBarModel(
                title, state.phase == ConnectionState.Phase.RECONNECTING, listAt ?: state.lastAnswer, listAt != null
            )
        }
    }
}

object ConnectionBar {
    /** The line with the time [at]; 0 is a time which is not known. */
    fun age(context: Context, at: Long, ofList: Boolean): String {
        if (at <= 0) return context.getString(R.string.connection_age_unknown)
        val time = DateUtils.formatSameDayTime(at, System.currentTimeMillis(), DateFormat.MEDIUM, DateFormat.SHORT)
        val label = if (ofList) R.string.connection_last_update else R.string.connection_last_answer
        return context.getString(label, time)
    }

    fun render(bar: View, model: ConnectionBarModel?) {
        bar.visibility = if (model == null) View.GONE else View.VISIBLE
        val title = bar.findViewById<TextView>(R.id.connection_title)
        if (model == null) {
            // so that the same state is announced again the next time
            title.text = null
            return
        }
        // a live region: set only on a change, so that it is announced once
        val text = bar.context.getString(model.title)
        if (title.text.toString() != text) title.text = text
        val time = bar.findViewById<TextView>(R.id.connection_time)
        time.visibility = if (model.lastUpdate == null) View.GONE else View.VISIBLE
        model.lastUpdate?.let { time.text = age(bar.context, it, model.ofList) }
        bar.findViewById<View>(R.id.connection_retry).visibility = if (model.busy) View.GONE else View.VISIBLE
        bar.findViewById<View>(R.id.connection_progress).visibility = if (model.busy) View.VISIBLE else View.GONE
    }
}
