package nl.hnogames.domoticz.ui.energy

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.ui.device.DeviceColors
import nl.hnogames.domoticz.ui.device.DeviceHue
import nl.hnogames.domoticz.ui.device.detail.GraphMath
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import java.util.Locale

/**
 * The stacked area chart of one day of the energy balance (grid, battery from grid, battery from solar, solar), drawn
 * like [nl.hnogames.domoticz.ui.device.detail.GraphChartView]: a start-edge value axis, the first and last time under
 * the plot, theme colours. The time axis runs left to right also in a right-to-left layout. An empty or unusable
 * stack draws nothing. Colours are resolved when the view attaches and when the configuration changes, not per frame.
 */
class EnergyDayChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {
    private val density = context.resources.displayMetrics.density
    private val padPx = 4f * density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint().apply { style = Paint.Style.STROKE; strokeWidth = density }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, context.resources.displayMetrics)
    }
    private val layerColors = IntArray(EnergyDayChartMath.LAYERS)
    private val bands = Array(EnergyDayChartMath.LAYERS) { Path() }

    private var stack: EnergyStack? = null
    private var yMax = ""
    private var yMin = ""
    private var xStart = ""
    private var xEnd = ""
    private var plotLeft = 0f
    private var plotRight = 0f
    private var plotTop = 0f
    private var plotBottom = 0f
    private var ascent = 0f
    private var descent = 0f
    private var hasPlot = false

    init {
        applyColors()
    }

    private fun applyColors() {
        textPaint.color = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())
        gridPaint.color = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant, 0xFFCAC4D0.toInt())
        val grid = DeviceColors.of(context, DeviceHue.COOL).onContainer
        val battery = DeviceColors.of(context, DeviceHue.OK).onContainer
        val solar = DeviceColors.of(context, DeviceHue.LIGHT).onContainer
        layerColors[0] = grid
        layerColors[1] = ColorUtils.setAlphaComponent(battery, ALPHA_BATTERY_FROM_GRID)
        layerColors[2] = battery
        layerColors[3] = solar
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        applyColors()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        applyColors()
        invalidate()
    }

    /** Shows [stack]; null, or one without a drawable stretch, clears the chart. The same stack again changes nothing. */
    fun setStack(stack: EnergyStack?) {
        if (stack == this.stack) return
        this.stack = stack
        val span = stack?.let { EnergyDayChartMath.timeSpan(it.points) }
        if (stack == null || span == null) {
            yMax = ""; yMin = ""; xStart = ""; xEnd = ""
        } else {
            val locale = Locale.getDefault()
            val format = EnergyFormat(locale)
            yMax = format.power(stack.maxY.toDouble())
            yMin = format.power(0.0)
            val skeleton = GraphMath.timeSkeleton(GraphRange.DAY, android.text.format.DateFormat.is24HourFormat(context))
            val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton)
            xStart = GraphMath.timeLabel(span.first, locale, pattern)
            xEnd = GraphMath.timeLabel(span.second, locale, pattern)
        }
        layoutPlot()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutPlot()
    }

    override fun onRtlPropertiesChanged(layoutDirection: Int) {
        super.onRtlPropertiesChanged(layoutDirection)
        layoutPlot()
    }

    private fun layoutPlot() {
        bands.forEach { it.rewind() }
        hasPlot = false
        val stack = stack ?: return
        val span = EnergyDayChartMath.timeSpan(stack.points) ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val fm = textPaint.fontMetrics
        ascent = -fm.ascent
        descent = fm.descent
        val textH = fm.descent - fm.ascent
        val labelW = maxOf(textPaint.measureText(yMax), textPaint.measureText(yMin)) + padPx * 2
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        plotLeft = if (rtl) padPx else labelW
        plotRight = if (rtl) w - labelW else w - padPx
        plotTop = padPx
        plotBottom = h - textH - padPx * 2
        if (plotRight - plotLeft < padPx * 4 || plotBottom - plotTop < padPx * 4) return

        val runs = EnergyDayChartMath.runs(
            stack.points, stack.maxY, span.first, span.second, plotLeft, plotRight, plotTop, plotBottom,
        )
        for (run in runs) {
            val n = run.x.size
            for (l in 0 until EnergyDayChartMath.LAYERS) {
                val path = bands[l]
                path.moveTo(run.x[0], run.tops[l][0])
                for (i in 1 until n) path.lineTo(run.x[i], run.tops[l][i])
                if (l == 0) {
                    path.lineTo(run.x[n - 1], plotBottom)
                    path.lineTo(run.x[0], plotBottom)
                } else {
                    for (i in n - 1 downTo 0) path.lineTo(run.x[i], run.tops[l - 1][i])
                }
                path.close()
            }
        }
        hasPlot = runs.isNotEmpty()
    }

    override fun onDraw(canvas: Canvas) {
        if (!hasPlot) return
        for (l in 0 until EnergyDayChartMath.LAYERS) {
            fillPaint.color = layerColors[l]
            canvas.drawPath(bands[l], fillPaint)
        }
        canvas.drawLine(plotLeft, plotTop, plotRight, plotTop, gridPaint)
        canvas.drawLine(plotLeft, plotBottom, plotRight, plotBottom, gridPaint)

        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        textPaint.textAlign = if (rtl) Paint.Align.LEFT else Paint.Align.RIGHT
        val labelX = if (rtl) plotRight + padPx else plotLeft - padPx
        canvas.drawText(yMax, labelX, plotTop + ascent, textPaint)
        canvas.drawText(yMin, labelX, plotBottom - descent, textPaint)
        val baseline = height - descent
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(xStart, plotLeft, baseline, textPaint)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(xEnd, plotRight, baseline, textPaint)
    }

    private companion object {
        /** 60% of 255 */
        const val ALPHA_BATTERY_FROM_GRID = 153
    }
}
