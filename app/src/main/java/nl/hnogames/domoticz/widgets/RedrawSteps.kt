package nl.hnogames.domoticz.widgets

import java.util.concurrent.atomic.AtomicBoolean

/**
 * The order of one redraw from the store. Pure (no Android), so it is unit tested.
 *
 * The entitlement lookup can take seconds. With drawFirst the cache is drawn as [WidgetPremium.UNKNOWN] (cache only:
 * no fetch, no upsell) before the lookup. The resolved draw is queued on the same single thread after it, so it
 * comes last, also when several redraws overlap.
 */
internal class RedrawSteps(
    /** Queues on the single store thread. */
    private val execute: (Runnable) -> Unit,
    /** Reads what one pass over the widgets shares, and returns how to draw one of them. */
    private val pass: () -> (widgetId: Int, action: WidgetGateAction) -> Unit,
    private val onError: (Exception) -> Unit
) {
    /** [onFinished] runs once, after the resolved draw, whether or not anything failed. */
    fun run(
        widgetIds: IntArray, drawFirst: Boolean, premium: WidgetPremium?,
        resolve: (WidgetPremiumCallback) -> Unit, onFinished: () -> Unit
    ) {
        val answered = AtomicBoolean(false)
        val resolved = WidgetPremiumCallback { status ->
            if (answered.compareAndSet(false, true)) {
                execute(Runnable {
                    try {
                        draw(widgetIds, status)
                    } finally {
                        onFinished()
                    }
                })
            }
        }
        if (premium != null) {
            resolved.onResolved(premium)
            return
        }
        if (drawFirst) execute(Runnable { draw(widgetIds, WidgetPremium.UNKNOWN) })
        try {
            resolve(resolved)
        } catch (e: Exception) {
            onError(e)
            resolved.onResolved(WidgetPremium.UNKNOWN)
        }
    }

    private fun draw(widgetIds: IntArray, status: WidgetPremium) {
        try {
            val drawOne = pass()
            val action = WidgetGate.actionFor(status)
            forEachWidget(widgetIds, onError) { drawOne(it, action) }
        } catch (e: Exception) {
            onError(e)
        }
    }

    companion object {
        /** [block] for every id; an exception for one widget does not stop the others. */
        fun forEachWidget(widgetIds: IntArray, onError: (Exception) -> Unit, block: (Int) -> Unit) {
            for (id in widgetIds) {
                try {
                    block(id)
                } catch (e: Exception) {
                    onError(e)
                }
            }
        }
    }
}
