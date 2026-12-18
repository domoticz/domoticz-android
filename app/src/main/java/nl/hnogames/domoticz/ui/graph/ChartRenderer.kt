package nl.hnogames.domoticz.ui.graph

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.DisplayMetrics
import android.util.TypedValue
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import java.text.DecimalFormatSymbols

/** The sizes the layout needs from the labels: widest value label of each axis (null: no such axis) and the label heights, in pixels. */
class AxisMetrics(val primaryLabelW: Float?, val secondaryLabelW: Float?, val valueLabelH: Float, val timeLabelH: Float)

/**
 * Draws a chart on a [Canvas]; not a View, so it also draws to a [Bitmap] ([render]) for sharing and the widget. Text is the
 * system font, sized in sp; colours come from [palette]. Paths, paints and labels are rebuilt only when the [ChartState]
 * instance, the [ChartLayout] or the metrics change, so [draw] allocates nothing on a repeated frame. Main thread only.
 *
 * The order of use: [axisMetrics] (or [layout], which calls it) gives the label sizes for [ChartLayout.compute]; then [draw].
 */
class ChartRenderer(private val metrics: DisplayMetrics, var palette: ChartPalette) {
    private val density = metrics.density
    private val gap = 4f * density
    private val pad = 8f * density

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = 2f * density
    }
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = density
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint().apply { style = Paint.Style.STROKE; strokeWidth = density }
    private val thresholdPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f * density
        pathEffect = DashPathEffect(floatArrayOf(6f * density, 4f * density), 0f)
    }

    private class AxisInfo(val ticks: AxisTicks, val labels: Array<String>, val width: Float)
    private class Item(val stroke: Path?, val fill: Path?, val band: Path?, val color: Int, val overlay: Boolean)

    private var axState: ChartState? = null
    private var axW = 0f
    private var axH = 0f
    private var primary: AxisInfo? = null
    private var secondary: AxisInfo? = null
    private var valueLabelH = 0f
    private var timeLabelH = 0f

    private var builtState: ChartState? = null
    private var builtLayout: ChartLayout? = null
    private val items = ArrayList<Item>()
    private val pool = ArrayList<Path>()
    private var poolUsed = 0
    private var timeLabels: Array<String> = emptyArray()
    private var timeX = FloatArray(0)
    private var gridY = FloatArray(0)
    private var rangeTop = FloatArray(0)
    private var rangeBottom = FloatArray(0)
    private var rangeColor = IntArray(0)
    private var thresholdY = Float.NaN

    init {
        applyTextSize()
    }

    private fun applyTextSize() {
        textPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, metrics)
        val fm = textPaint.fontMetrics
        valueLabelH = fm.descent - fm.ascent
        timeLabelH = valueLabelH
    }

    /** Forgets everything built: call after the font scale or the locale changed (the metrics object is live). */
    fun invalidate() {
        applyTextSize()
        axState = null
        builtState = null
    }

    /** The label sizes of [state] in a view of [width] x [height]; builds the axes (ticks and labels) of the state. */
    fun axisMetrics(state: ChartState, width: Float, height: Float): AxisMetrics {
        ensureAxes(state, width, height)
        return AxisMetrics(primary?.width, secondary?.width, valueLabelH, timeLabelH)
    }

    /** The layout of [state] in [width] x [height] with the view padding, via [axisMetrics] and [ChartLayout.compute]. */
    fun layout(state: ChartState, width: Float, height: Float, rtl: Boolean, padLeft: Float, padTop: Float, padRight: Float, padBottom: Float): ChartLayout {
        val m = axisMetrics(state, width, height)
        return ChartLayout.compute(width, height, padLeft, padTop, padRight, padBottom, gap, m.primaryLabelW, m.secondaryLabelW, m.valueLabelH, m.timeLabelH, rtl)
    }

    /** [state] drawn to a new bitmap of [width] x [height] pixels on the surface colour, for sharing and the widget. */
    fun render(state: ChartState, width: Int, height: Int, rtl: Boolean = false): Bitmap {
        val bmp = createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1))
        val canvas = Canvas(bmp)
        canvas.drawColor(palette.surface)
        draw(canvas, layout(state, width.toFloat(), height.toFloat(), rtl, pad, pad, pad, pad), state)
        return bmp
    }

    fun draw(canvas: Canvas, layout: ChartLayout, state: ChartState) {
        if (!layout.hasPlot) return
        ensureAxes(state, layout.width, layout.height)
        ensureBuilt(state, layout)
        val plot = layout.plot
        val fm = textPaint.fontMetrics

        gridPaint.color = palette.grid
        canvas.withClip(plot.left, plot.top, plot.right, plot.bottom) {
            for (i in rangeColor.indices) {
                fillPaint.color = rangeColor[i]
                fillPaint.alpha = ALPHA_RANGE
                canvas.drawRect(plot.left, rangeTop[i], plot.right, rangeBottom[i], fillPaint)
            }
            for (y in gridY) canvas.drawLine(plot.left, y, plot.right, y, gridPaint)
            for (n in 0 until items.size) {
                val it = items[n]
                if (it.overlay) {
                    overlayPaint.color = it.color
                    overlayPaint.alpha = ALPHA_OVERLAY
                    canvas.drawPath(it.stroke!!, overlayPaint)
                    continue
                }
                fillPaint.color = it.color
                if (it.band != null) { fillPaint.alpha = ALPHA_BAND; canvas.drawPath(it.band, fillPaint) }
                if (it.fill != null) { fillPaint.alpha = ALPHA_AREA; canvas.drawPath(it.fill, fillPaint) }
                linePaint.color = it.color
                canvas.drawPath(it.stroke!!, linePaint)
            }
            if (!thresholdY.isNaN() && thresholdY >= plot.top && thresholdY <= plot.bottom) {
                thresholdPaint.color = palette.error
                canvas.drawLine(plot.left, thresholdY, plot.right, thresholdY, thresholdPaint)
            }
        }

        textPaint.color = palette.label
        drawAxis(canvas, layout.primary, primary, plot, fm)
        drawAxis(canvas, layout.secondary, secondary, plot, fm)
        textPaint.textAlign = Paint.Align.CENTER
        val baseline = layout.timeTop - fm.ascent
        for (i in timeLabels.indices) {
            val half = textPaint.measureText(timeLabels[i]) / 2f
            val x = timeX[i].coerceIn(half.coerceAtMost(layout.width / 2f), (layout.width - half).coerceAtLeast(layout.width / 2f))
            canvas.drawText(timeLabels[i], x, baseline, textPaint)
        }
    }

    private fun drawAxis(canvas: Canvas, slot: AxisSlot?, axis: AxisInfo?, plot: PlotRect, fm: Paint.FontMetrics) {
        if (slot == null || axis == null) return
        textPaint.textAlign = if (slot.physicalLeft) Paint.Align.RIGHT else Paint.Align.LEFT
        val ticks = axis.ticks
        for (i in axis.labels.indices) {
            val y = yOf(ticks.ticks[i], ticks, plot)
            canvas.drawText(axis.labels[i], slot.anchorX, y - (fm.ascent + fm.descent) / 2f, textPaint)
        }
    }

    private fun yOf(v: Double, ticks: AxisTicks, plot: PlotRect): Float {
        val span = (ticks.hi - ticks.lo).let { if (it > 0.0) it else 1.0 }
        return (plot.bottom - (v - ticks.lo) / span * plot.height).toFloat()
    }

    private fun axisFor(side: AxisSide): AxisInfo? = when (side) {
        AxisSide.LEFT -> primary
        AxisSide.RIGHT -> secondary
        AxisSide.DISABLED -> null
    }

    private fun ensureAxes(state: ChartState, width: Float, height: Float) {
        if (axState === state && axW == width && axH == height) return
        axState = state
        axW = width
        axH = height
        builtState = null
        val plotH = height - pad - timeLabelH - gap
        val maxTicks = (plotH / (valueLabelH * 2.5f)).toInt().coerceIn(3, AxisMath.DEFAULT_MAX_TICKS)
        primary = buildAxis(state, AxisSide.LEFT, maxTicks)
        secondary = buildAxis(state, AxisSide.RIGHT, maxTicks)
    }

    private fun buildAxis(state: ChartState, side: AxisSide, maxTicks: Int): AxisInfo? {
        val on = ArrayList<ChartSeries>()
        for (s in state.drawn) if (state.assignment.sides[s.id] == side) on.add(s)
        for (s in state.lastYear) if (state.overlaySide(s) == side) on.add(s)
        if (on.isEmpty()) return null
        val extra = state.threshold?.takeIf { it.side == side }?.let { doubleArrayOf(it.value) } ?: DoubleArray(0)
        val v = state.viewport
        val ticks = ChartDomain.axis(on, v.start, v.end, extra, maxTicks)
        val sep = DecimalFormatSymbols.getInstance(state.locale).decimalSeparator
        val unit = on.first().unit
        val labels = Array(ticks.ticks.size) { i ->
            val n = AxisMath.label(ticks.ticks[i], ticks.decimals, sep)
            if (i == ticks.ticks.size - 1 && unit.isNotEmpty()) {
                if (unit.startsWith("%") || unit.startsWith("°")) n + unit else "$n $unit"
            } else n
        }
        var w = 0f
        for (l in labels) w = maxOf(w, textPaint.measureText(l))
        return AxisInfo(ticks, labels, w)
    }

    private fun path(): Path {
        if (poolUsed == pool.size) pool.add(Path())
        return pool[poolUsed++].also { it.rewind() }
    }

    private fun ensureBuilt(state: ChartState, layout: ChartLayout) {
        if (builtState === state && builtLayout == layout) return
        builtState = state
        builtLayout = layout
        items.clear()
        poolUsed = 0
        val plot = layout.plot
        val vp = state.viewport
        val t0 = vp.start
        val span = (vp.end - vp.start).coerceAtLeast(1L).toDouble()
        val threshold = (plot.width * 2f).toInt().coerceAtLeast(16)

        // overlays first, so this year's lines are on top of them
        for (s in state.lastYear) {
            val side = state.overlaySide(s) ?: continue
            val axis = axisFor(side) ?: continue
            for (seg in Downsample.seriesSegments(ChartDomain.window(s, vp.start, vp.end), threshold)) {
                if (seg.size == 0) continue
                items.add(Item(linePath(seg, false, t0, span, plot, axis.ticks), null, null, palette.seriesColor(s.id), true))
            }
        }
        for (s in state.drawn) {
            val axis = axisFor(state.assignment.sides[s.id] ?: continue) ?: continue
            val color = palette.seriesColor(s.id)
            for (seg in Downsample.seriesSegments(ChartDomain.window(s, vp.start, vp.end), threshold)) {
                if (seg.size == 0) continue
                val step = seg.style == SeriesStyle.STEP
                val stroke = linePath(seg, step, t0, span, plot, axis.ticks)
                val fill = if (seg.style == SeriesStyle.AREA) areaPath(seg, t0, span, plot, axis.ticks) else null
                val band = if (seg.lo != null && seg.hi != null) bandPath(seg, t0, span, plot, axis.ticks) else null
                items.add(Item(stroke, fill, band, color, false))
            }
        }

        val grid = primary ?: secondary
        gridY = if (grid == null) FloatArray(0) else FloatArray(grid.ticks.ticks.size) { yOf(grid.ticks.ticks[it], grid.ticks, plot) }

        val stops = state.rangeBands?.let { b -> axisFor(b.side)?.let { b.stops to it } }
        if (stops == null) {
            rangeTop = FloatArray(0); rangeBottom = FloatArray(0); rangeColor = IntArray(0)
        } else {
            val (list, axis) = stops
            rangeTop = FloatArray(list.size) { yOf(maxOf(list[it].from, list[it].to), axis.ticks, plot) }
            rangeBottom = FloatArray(list.size) { yOf(minOf(list[it].from, list[it].to), axis.ticks, plot) }
            rangeColor = IntArray(list.size) { list[it].argb }
        }
        thresholdY = state.threshold?.let { th -> axisFor(th.side)?.let { yOf(th.value, it.ticks, plot) } } ?: Float.NaN

        buildTimeLabels(state, plot)
    }

    private fun buildTimeLabels(state: ChartState, plot: PlotRect) {
        val vp = state.viewport
        // a first pass for the label format, then the room that format needs
        var axis = TimeTicks.ticks(vp.start, vp.end, plot.width.toDouble(), (textPaint.measureText("00:00") * 2f).toDouble(), state.is24h)
        var widest = 0f
        for (t in axis.ticks) widest = maxOf(widest, textPaint.measureText(state.timeFormatters.format(t, state.locale, axis.skeleton)))
        if (widest > 0f) axis = TimeTicks.ticks(vp.start, vp.end, plot.width.toDouble(), (widest * 1.4f).toDouble(), state.is24h)
        val span = (vp.end - vp.start).coerceAtLeast(1L).toDouble()
        timeLabels = Array(axis.ticks.size) { state.timeFormatters.format(axis.ticks[it], state.locale, axis.skeleton) }
        timeX = FloatArray(axis.ticks.size) { (plot.left + (axis.ticks[it] - vp.start) / span * plot.width).toFloat() }
    }

    private fun xOf(t: Long, t0: Long, span: Double, plot: PlotRect): Float = (plot.left + (t - t0) / span * plot.width).toFloat()

    /** A line through the points of [s]; [step] steps first (horizontal to the next time, then vertical). */
    private fun linePath(s: ChartSeries, step: Boolean, t0: Long, span: Double, plot: PlotRect, ticks: AxisTicks): Path {
        val p = path()
        var py = 0f
        for (i in 0 until s.size) {
            val x = xOf(s.t[i], t0, span, plot)
            val y = yOf(s.v[i], ticks, plot)
            when {
                i == 0 -> p.moveTo(x, y)
                step -> { p.lineTo(x, py); p.lineTo(x, y) }
                else -> p.lineTo(x, y)
            }
            py = y
        }
        if (s.size == 1) p.lineTo(xOf(s.t[0], t0, span, plot) + 0.01f, py) // a lone point is a dot (round caps)
        return p
    }

    private fun areaPath(s: ChartSeries, t0: Long, span: Double, plot: PlotRect, ticks: AxisTicks): Path {
        val p = path()
        val base = yOf(0.0.coerceIn(ticks.lo, ticks.hi), ticks, plot)
        for (i in 0 until s.size) {
            val x = xOf(s.t[i], t0, span, plot)
            val y = yOf(s.v[i], ticks, plot)
            if (i == 0) { p.moveTo(x, base); p.lineTo(x, y) } else p.lineTo(x, y)
        }
        p.lineTo(xOf(s.t[s.size - 1], t0, span, plot), base)
        p.close()
        return p
    }

    private fun bandPath(s: ChartSeries, t0: Long, span: Double, plot: PlotRect, ticks: AxisTicks): Path {
        val p = path()
        val hi = s.hi!!
        val lo = s.lo!!
        for (i in 0 until s.size) {
            val x = xOf(s.t[i], t0, span, plot)
            val y = yOf(hi[i], ticks, plot)
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        for (i in s.size - 1 downTo 0) p.lineTo(xOf(s.t[i], t0, span, plot), yOf(lo[i], ticks, plot))
        p.close()
        return p
    }

    private companion object {
        /** Alpha (of 255) of the fill below an area line, a min/max band, a range band and a last year line. */
        const val ALPHA_AREA = 51
        const val ALPHA_BAND = 46
        const val ALPHA_RANGE = 36
        const val ALPHA_OVERLAY = 140
    }
}
