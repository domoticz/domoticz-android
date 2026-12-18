package nl.hnogames.domoticz.ui.graph

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import nl.hnogames.domoticz.ui.device.detail.GraphRange

/**
 * The chart: holds a [ChartState] and draws it with a [ChartRenderer] (draw only; gestures come later). The time axis runs
 * left to right also in a right-to-left layout, the value gutters mirror (see [ChartLayout]). Colours are read again when
 * the view is attached, so a theme change shows. The content description is the screen reader summary of what is drawn
 * in the window ([ChartSummary]), from [texts] and [format] (injected so tests and other screens can replace them).
 */
class ChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val renderer = ChartRenderer(context.resources.displayMetrics, ChartPalette.from(this))
    private var layout: ChartLayout? = null
    private var layoutFor: ChartState? = null

    var texts: SummaryTexts = AndroidSummaryTexts(context)
    var format: SummaryFormat = AndroidSummaryFormat(context)

    /** What is drawn; null draws nothing. Set a new [ChartState] to change anything (the paths are rebuilt only then). */
    var state: ChartState? = null
        private set
    private var range = GraphRange.DAY

    /** Shows [state] of the data range [range] (for the description); null clears the chart. */
    fun setChart(state: ChartState?, range: GraphRange) {
        this.state = state
        this.range = range
        update()
    }

    /** The same chart in another window. */
    fun setViewport(viewport: Viewport) {
        val s = state ?: return
        state = s.withViewport(viewport)
        update()
    }

    private fun update() {
        val s = state
        contentDescription = if (s == null) null else ChartSummary.all(s.drawn, range, texts, format, s.viewport.start, s.viewport.end)
        importantForAccessibility = if (s == null) IMPORTANT_FOR_ACCESSIBILITY_NO else IMPORTANT_FOR_ACCESSIBILITY_YES
        layout = null
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        renderer.palette = ChartPalette.from(this)
        renderer.invalidate()
        layout = null
        invalidate()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        renderer.palette = ChartPalette.from(this)
        renderer.invalidate()
        layout = null
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = (DEFAULT_HEIGHT_DP * resources.displayMetrics.density).toInt()
        setMeasuredDimension(resolveSize(suggestedMinimumWidth, widthMeasureSpec), resolveSize(maxOf(h, suggestedMinimumHeight), heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layout = null
    }

    override fun onRtlPropertiesChanged(layoutDirection: Int) {
        super.onRtlPropertiesChanged(layoutDirection)
        layout = null
    }

    override fun onDraw(canvas: Canvas) {
        val s = state ?: return
        if (width <= 0 || height <= 0) return
        var l = layout
        if (l == null || layoutFor !== s) {
            l = renderer.layout(
                s, width.toFloat(), height.toFloat(), layoutDirection == LAYOUT_DIRECTION_RTL,
                paddingLeft.toFloat(), paddingTop.toFloat(), paddingRight.toFloat(), paddingBottom.toFloat()
            )
            layout = l
            layoutFor = s
        }
        renderer.draw(canvas, l, s)
    }

    private companion object {
        const val DEFAULT_HEIGHT_DP = 200
    }
}
