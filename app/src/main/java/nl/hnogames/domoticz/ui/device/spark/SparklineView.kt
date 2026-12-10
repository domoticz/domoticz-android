package nl.hnogames.domoticz.ui.device.spark

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.annotation.ColorInt
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.SparkKey

/**
 * A 24 hour sparkline: a 2dp line, an area under it at 12% alpha and a dot on the last point. Without data it draws
 * a flat placeholder line at 30% of the height. The height comes from the layout (24dp in ROW density).
 */
class SparklineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** What this view was last asked to show; the loader drops an answer for another key. */
    var boundKey: SparkKey? = null

    private val density = context.resources.displayMetrics.density
    private val strokePx = 2f * density
    private val dotPx = 3f * density
    private val padPx = dotPx + 1f * density

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val areaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePath = Path()
    private val areaPath = Path()

    private var series: List<SparkPoint> = emptyList()

    @ColorInt
    private var color: Int = 0xFF808080.toInt()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        applyColor()
    }

    /** The colour of line, area and dot: the hue of the card's icon cell. */
    fun setSparkColor(@ColorInt c: Int) {
        if (c == color) return
        color = c
        applyColor()
        invalidate()
    }

    private fun applyColor() {
        linePaint.color = color
        dotPaint.color = color
        areaPaint.color = (color and 0x00FFFFFF) or (ALPHA_AREA shl 24)
    }

    /** Shows [points] (oldest first); null or fewer than two points shows the placeholder. */
    fun setSeries(points: List<SparkPoint>?) {
        series = if (points != null && points.size >= 2) points else emptyList()
        if (series.isEmpty()) {
            contentDescription = null
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        } else {
            val first = SparkMath.format(series.first().v)
            val last = SparkMath.format(series.last().v)
            val res = when (SparkMath.trendOf(series)) {
                Trend.UP -> R.string.device_spark_rising
                Trend.DOWN -> R.string.device_spark_falling
                Trend.FLAT -> R.string.device_spark_steady
            }
            contentDescription = context.getString(res, first, last)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        invalidate()
    }

    fun hasSeries(): Boolean = series.isNotEmpty()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val left = padPx
        val right = w - padPx
        val top = padPx
        val bottom = h - padPx
        if (series.isEmpty()) {
            val y = h * (1f - PLACEHOLDER_FRACTION)
            linePaint.alpha = ALPHA_PLACEHOLDER
            canvas.drawLine(left, y, right, y, linePaint)
            linePaint.color = color
            return
        }
        val t0 = series.first().t
        val span = (series.last().t - t0).coerceAtLeast(1L).toFloat()
        var lo = series.minOf { it.v }
        var hi = series.maxOf { it.v }
        if (hi - lo < 1e-6f) {
            lo -= 1f
            hi += 1f
        }
        linePath.rewind()
        areaPath.rewind()
        var x = left
        var y = bottom
        series.forEachIndexed { i, p ->
            x = left + (p.t - t0) / span * (right - left)
            y = bottom - (p.v - lo) / (hi - lo) * (bottom - top)
            if (i == 0) {
                linePath.moveTo(x, y)
                areaPath.moveTo(x, bottom)
                areaPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                areaPath.lineTo(x, y)
            }
        }
        areaPath.lineTo(x, bottom)
        areaPath.close()
        canvas.drawPath(areaPath, areaPaint)
        canvas.drawPath(linePath, linePaint)
        canvas.drawCircle(x, y, dotPx, dotPaint)
    }

    private companion object {
        /** 12% of 255 */
        const val ALPHA_AREA = 31
        const val ALPHA_PLACEHOLDER = 77
        const val PLACEHOLDER_FRACTION = 0.3f
    }
}
