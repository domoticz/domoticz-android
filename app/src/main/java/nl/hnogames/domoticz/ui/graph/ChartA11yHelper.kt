package nl.hnogames.domoticz.ui.graph

import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper

/**
 * Exposes the chart to a screen reader as about [ScrubMath.SEGMENTS] virtual time segments ("06:00–08:00, 19.1 to 19.8 °C", from
 * [ChartSummary.segments]); activating one moves the scrub there and announces the values. The segments are built lazily by
 * [ChartView.a11ySegments], only when a service asks.
 */
internal class ChartA11yHelper(private val chart: ChartView) : ExploreByTouchHelper(chart) {
    private val rect = Rect()

    override fun getVirtualViewAt(x: Float, y: Float): Int {
        val n = chart.a11ySegments().size
        for (i in 0 until n) {
            if (chart.a11yBounds(i, rect) && rect.contains(x.toInt(), y.toInt())) return i
        }
        return INVALID_ID
    }

    override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
        for (i in 0 until chart.a11ySegments().size) virtualViewIds.add(i)
    }

    override fun onPopulateEventForVirtualView(virtualViewId: Int, event: AccessibilityEvent) {
        event.contentDescription = chart.a11ySegments().getOrNull(virtualViewId)?.text ?: chart.a11yFallback()
    }

    @Suppress("DEPRECATION")
    override fun onPopulateNodeForVirtualView(virtualViewId: Int, node: AccessibilityNodeInfoCompat) {
        node.contentDescription = chart.a11ySegments().getOrNull(virtualViewId)?.text ?: chart.a11yFallback()
        if (!chart.a11yBounds(virtualViewId, rect)) rect.set(0, 0, 1, 1) // the callback must set some bounds
        node.setBoundsInParent(rect)
        node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
    }

    override fun onPerformActionForVirtualView(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
        if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
        chart.scrubToSegment(virtualViewId)
        return true
    }
}
