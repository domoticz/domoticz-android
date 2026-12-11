package nl.hnogames.domoticz.ui.device.detail

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.ui.device.spark.SparkMath
import java.util.Locale

/**
 * A compact graph: the line with a dot on the last point, the min/max band of the longer ranges behind it, the lowest
 * and highest value at the start edge and the first and last time under the plot. The time axis runs left to right also
 * in a right-to-left layout (a chart is not mirrored, like a number); the value labels sit at the start edge. Colours
 * come from the theme attributes, so every theme gets its own.
 */
class GraphChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val density = context.resources.displayMetrics.density
    private val strokePx = 2f * density
    private val dotPx = 3.5f * density
    private val padPx = 4f * density

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint().apply { style = Paint.Style.STROKE; strokeWidth = density }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, context.resources.displayMetrics)
    }
    private val linePath = Path()
    private val bandPath = Path()

    private var points: List<GraphPoint> = emptyList()
    private var range = GraphRange.DAY
    private var unit = ""
    private var yMax = ""
    private var yMin = ""
    private var xStart = ""
    private var xEnd = ""
    private var plotLeft = 0f
    private var plotRight = 0f
    private var plotTop = 0f
    private var plotBottom = 0f
    private var dotX = 0f
    private var dotY = 0f
    private var lowText = 0f
    private var stats: GraphStats? = null
    private var ascent = 0f
    private var descent = 0f

    init {
        applyColors()
    }

    private fun applyColors() {
        val primary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0xFF6750A4.toInt())
        val label = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())
        val grid = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant, 0xFFCAC4D0.toInt())
        linePaint.color = primary
        fillPaint.color = (primary and 0x00FFFFFF) or (ALPHA_BAND shl 24)
        textPaint.color = label
        gridPaint.color = grid
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        applyColors()
    }

    /** Shows [data] (oldest first); fewer than two points clears the chart. The same data again changes nothing. */
    fun setData(data: List<GraphPoint>?, range: GraphRange, unit: String) {
        val next = (data ?: emptyList()).filter { it.v.isFinite() }.let { if (it.size >= 2) it else emptyList() }
        if (next == points && range == this.range && unit == this.unit) return
        points = next
        this.range = range
        this.unit = unit
        val stats = GraphMath.stats(points)
        this.stats = stats
        if (stats == null) {
            yMax = ""; yMin = ""; xStart = ""; xEnd = ""
        } else {
            yMax = GraphMath.valueLabel(stats.max, unit)
            yMin = GraphMath.valueLabel(stats.min, unit)
            val locale = Locale.getDefault()
            val skeleton = GraphMath.timeSkeleton(range, android.text.format.DateFormat.is24HourFormat(context))
            val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton)
            xStart = GraphMath.timeLabel(points.first().t, locale, pattern)
            xEnd = GraphMath.timeLabel(points.last().t, locale, pattern)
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
        linePath.rewind()
        bandPath.rewind()
        val w = width.toFloat()
        val h = height.toFloat()
        val stats = stats
        if (w <= 0f || h <= 0f || stats == null) return
        val fm = textPaint.fontMetrics
        ascent = -fm.ascent
        descent = fm.descent
        lowText = fm.descent - fm.ascent
        val labelW = maxOf(textPaint.measureText(yMax), textPaint.measureText(yMin)) + padPx * 2
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        plotLeft = if (rtl) padPx else labelW
        plotRight = if (rtl) w - labelW else w - padPx
        plotTop = padPx
        plotBottom = h - lowText - padPx * 2
        if (plotRight - plotLeft < padPx * 4 || plotBottom - plotTop < padPx * 4) return

        var lo = stats.min
        var hi = stats.max
        if (hi - lo < 1e-6f) { lo -= 1f; hi += 1f }
        val t0 = points.first().t
        val span = (points.last().t - t0).coerceAtLeast(1L).toDouble()
        fun x(t: Long) = plotLeft + ((t - t0) / span).toFloat() * (plotRight - plotLeft)
        fun y(v: Float) = plotBottom - (v - lo) / (hi - lo) * (plotBottom - plotTop)

        points.forEachIndexed { i, p ->
            if (i == 0) linePath.moveTo(x(p.t), y(p.v)) else linePath.lineTo(x(p.t), y(p.v))
        }
        if (stats.hasBand) {
            points.forEachIndexed { i, p ->
                if (i == 0) bandPath.moveTo(x(p.t), y(p.hi ?: p.v)) else bandPath.lineTo(x(p.t), y(p.hi ?: p.v))
            }
            for (i in points.indices.reversed()) bandPath.lineTo(x(points[i].t), y(points[i].lo ?: points[i].v))
            bandPath.close()
        }
        dotX = x(points.last().t)
        dotY = y(points.last().v)
    }

    override fun onDraw(canvas: Canvas) {
        if (points.isEmpty() || linePath.isEmpty) return
        canvas.drawLine(plotLeft, plotTop, plotRight, plotTop, gridPaint)
        canvas.drawLine(plotLeft, plotBottom, plotRight, plotBottom, gridPaint)
        if (!bandPath.isEmpty) canvas.drawPath(bandPath, fillPaint)
        canvas.drawPath(linePath, linePaint)
        canvas.drawCircle(dotX, dotY, dotPx, linePaint.also { it.style = Paint.Style.FILL })
        linePaint.style = Paint.Style.STROKE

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
        /** 20% of 255 */
        const val ALPHA_BAND = 51
    }
}
