package nl.hnogames.domoticz.ui.device.card

import android.view.View
import nl.hnogames.domoticz.ui.device.DeviceKey

/** Keeps the check mark of [view] in step with [TakenMarks]: [show] is told whether it is to be seen. */
class TakenCheck(private val view: View, private val show: (Boolean) -> Unit) : View.OnAttachStateChangeListener {
    /** The device which [view] shows now. */
    var key: DeviceKey? = null
        set(value) {
            field = value
            refresh()
        }

    private val again = Runnable { refresh() }
    private val watcher: () -> Unit = { refresh() }

    init {
        view.addOnAttachStateChangeListener(this)
        if (view.isAttachedToWindow) TakenMarks.app.watch(watcher)
    }

    private fun refresh() {
        view.removeCallbacks(again)
        val left = TakenMarks.app.remaining(key)
        show(left > 0)
        if (left > 0) view.postDelayed(again, left)
    }

    override fun onViewAttachedToWindow(v: View) {
        TakenMarks.app.watch(watcher)
        refresh()
    }

    override fun onViewDetachedFromWindow(v: View) {
        TakenMarks.app.unwatch(watcher)
        view.removeCallbacks(again)
    }
}
