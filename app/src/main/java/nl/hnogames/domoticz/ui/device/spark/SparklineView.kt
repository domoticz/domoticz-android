package nl.hnogames.domoticz.ui.device.spark

import android.content.Context
import android.animation.ValueAnimator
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
    private var strokePx = 2f * density
    private val dotPx = 3f * density
    private var padPx = dotPx + 1f * density
    private var background = false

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
    private var dotX = 0f
    private var dotY = 0f

    @ColorInt
    private var color: Int = 0xFF808080.toInt()

    /** The trend text of the series, null without one. In background mode this is all the view says: it is no accessibility node. */
    var trendDescription: CharSequence? = null
        private set

    /** Told when [trendDescription] changed (background mode, where the card speaks for the view). */
    var onTrendChanged: (() -> Unit)? = null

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
        if (background) {
            linePaint.color = SparkBackground.withAlpha(color, SparkBackground.ALPHA_LINE)
            areaPaint.color = SparkBackground.withAlpha(color, SparkBackground.ALPHA_AREA)
            return
        }
        linePaint.color = color
        dotPaint.color = color
        areaPaint.color = (color and 0x00FFFFFF) or (ALPHA_AREA shl 24)
    }

    /**
     * Draws the chart as the background of a tile: the full width and the bottom [SparkBackground.HEIGHT_FRACTION] of
     * the view, a 1.5dp line at 40% and the area at 10% alpha, no end dot, no placeholder while there is no series and no
     * collapse in a narrow view. A series that arrives fades in. The view is no accessibility node; the card appends
     * [trendDescription] to its own description.
     */
    fun setBackgroundMode(on: Boolean) {
        if (background == on) return
        background = on
        strokePx = (if (on) SparkBackground.STROKE_DP else 2f) * density
        padPx = if (on) strokePx else dotPx + 1f * density
        linePaint.strokeWidth = strokePx
        if (on) importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        applyColor()
        buildPaths()
        invalidate()
    }

    /**
     * Shows [points] (oldest first); null or fewer than two points shows the placeholder. Points with a NaN or infinite
     * value are dropped. The same series again changes nothing (the description is not rebuilt).
     *
     * The time axis runs left to right also in a right-to-left layout: a chart is not mirrored, like a number.
     */
    fun setSeries(points: List<SparkPoint>?) {
        val clean = if (points == null) emptyList() else SparkMath.finite(points)
        val next = if (clean.size >= 2) clean else emptyList()
        if (next == series) return
        val hadSeries = series.isNotEmpty()
        series = next
        if (background) {
            val oldTrend = trendDescription
            trendDescription = if (series.isEmpty()) null else trendText()
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            fade(hadSeries)
            buildPaths()
            invalidate()
            if (trendDescription != oldTrend) onTrendChanged?.invoke()
            return
        }
        if (series.isEmpty()) {
            contentDescription = null
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        } else {
            contentDescription = trendText()
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        buildPaths()
        invalidate()
    }

    private fun trendText(): String {
        val first = SparkMath.format(series.first().v)
        val last = SparkMath.format(series.last().v)
        val res = when (SparkMath.trendOf(series)) {
            Trend.UP -> R.string.device_spark_rising
            Trend.DOWN -> R.string.device_spark_falling
            Trend.FLAT -> R.string.device_spark_steady
        }
        return context.getString(res, first, last)
    }

    /** Background mode: a series that arrives fades in over [SparkBackground.FADE_MS]; no fade with animations off. */
    private fun fade(hadSeries: Boolean) {
        // a refresh of a shown series leaves a running fade alone
        if (hadSeries && series.isNotEmpty()) return
        animate().cancel()
        if (SparkBackground.shouldFade(hadSeries, series.isNotEmpty(), ValueAnimator.areAnimatorsEnabled())) {
            alpha = 0f
            animate().alpha(1f).setDuration(SparkBackground.FADE_MS).start()
        } else {
            alpha = 1f
        }
    }

    fun hasSeries(): Boolean = series.isNotEmpty()

    /** In a text column narrower than [MIN_WIDTH_DP] the line would be a scribble: the view takes no height then. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (!background && measuredWidth < MIN_WIDTH_DP * density) setMeasuredDimension(measuredWidth, 0)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        buildPaths()
    }

    /** Lays the series out in the current size; done when the series or the size changes, so [onDraw] only draws. */
    private fun buildPaths() {
        linePath.rewind()
        areaPath.rewind()
        val w = width.toFloat()
        val h = height.toFloat()
        val range = SparkMath.bounds(series)
        if (w <= 0f || h <= 0f || range == null) return
        val (lo, hi) = range
        // as a background the line runs edge to edge in the bottom band, the card clips it
        val left = if (background) 0f else padPx
        val right = if (background) w else w - padPx
        val top = if (background) SparkBackground.bandTop(h) + padPx else padPx
        val bottom = h - padPx
        // the area of a background runs down to the card's edge
        val base = if (background) h else bottom
        val t0 = series.first().t
        val span = (series.last().t - t0).coerceAtLeast(1L).toFloat()
        var x = left
        var y = bottom
        for (i in series.indices) {
            val p = series[i]
            x = left + (p.t - t0) / span * (right - left)
            y = bottom - (p.v - lo) / (hi - lo) * (bottom - top)
            if (i == 0) {
                linePath.moveTo(x, y)
                areaPath.moveTo(x, base)
                areaPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                areaPath.lineTo(x, y)
            }
        }
        areaPath.lineTo(x, base)
        areaPath.close()
        dotX = x
        dotY = y
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (background) {
            if (series.isEmpty()) return
            canvas.drawPath(areaPath, areaPaint)
            canvas.drawPath(linePath, linePaint)
            return
        }
        if (series.isEmpty()) {
            val y = h * (1f - PLACEHOLDER_FRACTION)
            linePaint.alpha = ALPHA_PLACEHOLDER
            canvas.drawLine(padPx, y, w - padPx, y, linePaint)
            linePaint.color = color
            return
        }
        canvas.drawPath(areaPath, areaPaint)
        canvas.drawPath(linePath, linePaint)
        canvas.drawCircle(dotX, dotY, dotPx, dotPaint)
    }

    private companion object {
        /** 12% of 255 */
        const val ALPHA_AREA = 31
        const val MIN_WIDTH_DP = 64
        const val ALPHA_PLACEHOLDER = 77
        const val PLACEHOLDER_FRACTION = 0.3f
    }
}
