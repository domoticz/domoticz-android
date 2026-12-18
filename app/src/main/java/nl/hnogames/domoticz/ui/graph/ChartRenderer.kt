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

/**
 * The sizes the layout needs from the labels: widest value label of each axis (null: no such axis; numbers only, the unit is a
 * caption above the plot) and the label heights, in pixels. [unitLabelH] is 0 when no axis has a unit.
 */
class AxisMetrics(val primaryLabelW: Float?, val secondaryLabelW: Float?, val valueLabelH: Float, val timeLabelH: Float, val unitLabelH: Float = 0f)

/**
 * Draws a chart on a [Canvas]; not a View, so it also draws to a [Bitmap] ([Companion.render]) for sharing and the widget. Text is the
 * system font, sized in sp; colours come from [palette]. Paths, paints and labels are rebuilt only when the [ChartState]
 * instance, the [ChartLayout] or the metrics change, so [draw] allocates nothing on a repeated frame. Main thread only.
 *
 * The order of use: [axisMetrics] (or [layout], which calls it) gives the label sizes for [ChartLayout.compute]; then [draw].
 */
class ChartRenderer(private val metrics: DisplayMetrics, palette: ChartPalette, private val textSp: Float = DEFAULT_TEXT_SP, private val textScale: Float = 1f) {
    /** The colours; a new palette drops the built paths (they hold the colours). */
    var palette: ChartPalette = palette
        set(value) {
            field = value
            builtState = null
        }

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

    private class AxisInfo(val ticks: AxisTicks, val labels: Array<String>, val width: Float, val unit: String)
    private class Item(val stroke: Path?, val fill: Path?, val band: Path?, val color: Int, val overlay: Boolean)

    private var axState: ChartState? = null
    private var axW = 0f
    private var axH = 0f
    private var primary: AxisInfo? = null
    private var secondary: AxisInfo? = null
    private var valueLabelH = 0f
    private var timeLabelH = 0f
    private val fm = Paint.FontMetrics()
    private var axisTextOffset = 0f

    // the axis gutters keep the widest label seen for the current data, so the plot edges do not jump on pan and zoom
    private var gutterKey: Any? = null
    private var gutterPrimary: Float? = null
    private var gutterSecondary: Float? = null

    private var map: PlotMap? = null
    private var builtPrimary: AxisInfo? = null
    private var builtSecondary: AxisInfo? = null

    private var builtState: ChartState? = null
    private var builtLayout: ChartLayout? = null
    private val items = ArrayList<Item>()
    private val pool = ArrayList<Path>()
    private var poolUsed = 0
    private var timeLabels: Array<String> = emptyArray()
    private var timeX = FloatArray(0)
    private var timeHalf = FloatArray(0)
    private var gridY = FloatArray(0)
    private var rangeTop = FloatArray(0)
    private var rangeBottom = FloatArray(0)
    private var rangeColor = IntArray(0)
    private var thresholdY = Float.NaN

    init {
        applyTextSize()
    }

    private fun applyTextSize() {
        textPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSp, metrics) * textScale
        textPaint.getFontMetrics(fm)
        valueLabelH = fm.descent - fm.ascent
        timeLabelH = valueLabelH
        axisTextOffset = (fm.ascent + fm.descent) / 2f
    }

    /** Forgets everything built: call after the font scale or the locale changed (the metrics object is live). */
    fun invalidate() {
        applyTextSize()
        axState = null
        builtState = null
        gutterKey = null
    }

    /** The label sizes of [state] in a view of [width] x [height]; builds the axes (ticks and labels) of the state. */
    fun axisMetrics(state: ChartState, width: Float, height: Float): AxisMetrics {
        ensureAxes(state, width, height)
        if (gutterKey !== state.dataKey) {
            // new data: start from the labels of the whole data, so a zoom that shows wider labels moves nothing
            gutterKey = state.dataKey
            val full = state.withViewport(state.viewport.reset())
            val maxTicks = maxTicksFor(height)
            gutterPrimary = buildAxis(full, AxisSide.LEFT, maxTicks)?.width
            gutterSecondary = buildAxis(full, AxisSide.RIGHT, maxTicks)?.width
        }
        gutterPrimary = ChartGeometry.gutter(gutterPrimary, primary?.width)
        gutterSecondary = ChartGeometry.gutter(gutterSecondary, secondary?.width)
        val unitH = if (primary?.unit.isNullOrEmpty() && secondary?.unit.isNullOrEmpty()) 0f else valueLabelH
        return AxisMetrics(gutterPrimary, gutterSecondary, valueLabelH, timeLabelH, unitH)
    }

    /** The layout of [state] in [width] x [height] with the view padding, via [axisMetrics] and [ChartLayout.compute]. */
    fun layout(state: ChartState, width: Float, height: Float, rtl: Boolean, padLeft: Float, padTop: Float, padRight: Float, padBottom: Float): ChartLayout {
        val m = axisMetrics(state, width, height)
        return ChartLayout.compute(width, height, padLeft, padTop, padRight, padBottom, gap, m.primaryLabelW, m.secondaryLabelW, m.valueLabelH, m.timeLabelH, rtl, m.unitLabelH)
    }

    /** Builds what [draw] needs (axes, paths, labels, the mapping) without drawing; [draw] does it too. Touch handling calls it before it asks for the mapping. */
    fun prepare(layout: ChartLayout, state: ChartState) {
        if (!layout.hasPlot) return
        ensureAxes(state, layout.width, layout.height)
        ensureBuilt(state, layout)
    }

    /** The plot of the last prepared layout; null before the first [prepare] or when the view is too small for a plot. */
    val plot: PlotRect? get() = builtLayout?.takeIf { it.hasPlot }?.plot

    /** The pixel of time [t] in the last prepared chart (NaN before one). Same mapping as the drawing. */
    fun xOf(t: Long): Float = map?.x(t) ?: Float.NaN

    /** The time at pixel [x] in the last prepared chart; [Long.MIN_VALUE] before one. */
    fun tOf(x: Float): Long = map?.t(x) ?: Long.MIN_VALUE

    /** The pixel of value [v] on the axis [side] (NaN when there is no such axis). */
    fun yOf(side: AxisSide, v: Double): Float {
        val m = map ?: return Float.NaN
        val t = ticks(side) ?: return Float.NaN
        return m.y(v, t.lo, t.hi)
    }

    /** The ticks of the axis [side] of the last prepared chart; null for an axis that is not there. */
    fun ticks(side: AxisSide): AxisTicks? = when (side) {
        AxisSide.LEFT -> builtPrimary?.ticks
        AxisSide.RIGHT -> builtSecondary?.ticks
        AxisSide.DISABLED -> null
    }

    fun draw(canvas: Canvas, layout: ChartLayout, state: ChartState) {
        if (!layout.hasPlot) return
        prepare(layout, state)
        val plot = layout.plot

        gridPaint.color = palette.grid
        canvas.withClip(plot.left, plot.top, plot.right, plot.bottom) {
            for (i in rangeColor.indices) {
                fillPaint.color = rangeColor[i]
                fillPaint.alpha = ALPHA_RANGE
                canvas.drawRect(plot.left, rangeTop[i], plot.right, rangeBottom[i], fillPaint)
            }
            for (y in gridY) canvas.drawLine(plot.left, y, plot.right, y, gridPaint)
        }
        // the lines may touch the axis edge: the clip is wider than the plot by half a stroke, so they are not cut in half
        val edge = linePaint.strokeWidth / 2f
        canvas.withClip(plot.left, plot.top - edge, plot.right, plot.bottom + edge) {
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
        }
        canvas.withClip(plot.left, plot.top, plot.right, plot.bottom) {
            if (!thresholdY.isNaN() && thresholdY >= plot.top && thresholdY <= plot.bottom) {
                thresholdPaint.color = palette.error
                canvas.drawLine(plot.left, thresholdY, plot.right, thresholdY, thresholdPaint)
            }
        }

        textPaint.color = palette.label
        drawAxis(canvas, layout.primary, primary, plot)
        drawAxis(canvas, layout.secondary, secondary, plot)
        textPaint.textAlign = Paint.Align.CENTER
        val baseline = layout.timeTop - fm.ascent
        for (i in timeLabels.indices) {
            val half = timeHalf[i]
            val x = timeX[i].coerceIn(half.coerceAtMost(layout.width / 2f), (layout.width - half).coerceAtLeast(layout.width / 2f))
            canvas.drawText(timeLabels[i], x, baseline, textPaint)
        }
    }

    private fun drawAxis(canvas: Canvas, slot: AxisSlot?, axis: AxisInfo?, plot: PlotRect) {
        if (slot == null || axis == null) return
        val m = map ?: return
        textPaint.textAlign = if (slot.physicalLeft) Paint.Align.RIGHT else Paint.Align.LEFT
        val ticks = axis.ticks
        if (axis.unit.isNotEmpty()) {
            // the unit is a caption above the plot, at the anchor of the numbers
            val top = plot.top - gap - valueLabelH
            canvas.drawText(axis.unit, slot.anchorX, top - fm.ascent, textPaint)
        }
        for (i in axis.labels.indices) {
            val y = m.y(ticks.ticks[i], ticks.lo, ticks.hi)
            canvas.drawText(axis.labels[i], slot.anchorX, y - axisTextOffset, textPaint)
        }
    }

    private fun axisFor(side: AxisSide): AxisInfo? = when (side) {
        AxisSide.LEFT -> primary
        AxisSide.RIGHT -> secondary
        AxisSide.DISABLED -> null
    }

    private fun maxTicksFor(height: Float): Int {
        val plotH = height - pad - timeLabelH - gap
        return (plotH / (valueLabelH * 2.5f)).toInt().coerceIn(3, AxisMath.DEFAULT_MAX_TICKS)
    }

    private fun ensureAxes(state: ChartState, width: Float, height: Float) {
        if (axState === state && axW == width && axH == height) return
        axState = state
        axW = width
        axH = height
        builtState = null
        val maxTicks = maxTicksFor(height)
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
        var ticks = ChartDomain.axis(on, v.start, v.end, extra, maxTicks)
        if (ticks.isEmpty) ticks = AxisMath.ticks(0.0, 1.0, maxTicks) // values too large for an axis: an empty one would have no lo and hi
        val sep = DecimalFormatSymbols.getInstance(state.locale).decimalSeparator
        val unit = on.first().unit
        val labels = Array(ticks.ticks.size) { i -> AxisMath.label(ticks.ticks[i], ticks.decimals, sep) }
        var w = 0f
        for (l in labels) w = maxOf(w, textPaint.measureText(l))
        return AxisInfo(ticks, labels, w, unit)
    }

    private fun path(): Path {
        if (poolUsed == pool.size) pool.add(Path())
        return pool[poolUsed++].also { it.rewind() }
    }

    private fun pathOf(v: FloatArray, close: Boolean): Path {
        val p = path()
        if (v.size >= 2) {
            p.moveTo(v[0], v[1])
            var i = 2
            while (i + 1 < v.size) { p.lineTo(v[i], v[i + 1]); i += 2 }
            if (close) p.close()
        }
        return p
    }

    private fun ensureBuilt(state: ChartState, layout: ChartLayout) {
        if (builtState === state && builtLayout == layout) return
        builtState = state
        builtLayout = layout
        builtPrimary = primary
        builtSecondary = secondary
        items.clear()
        poolUsed = 0
        val plot = layout.plot
        val vp = state.viewport
        val m = PlotMap(vp.start, vp.end, plot.left, plot.right, plot.top, plot.bottom)
        map = m
        val threshold = (plot.width * 2f).toInt().coerceAtLeast(16)

        // overlays first, so this year's lines are on top of them
        for (s in state.lastYear) {
            val side = state.overlaySide(s) ?: continue
            val ticks = axisFor(side)?.ticks ?: continue
            for (seg in ChartDomain.runs(s, vp.start, vp.end, threshold)) {
                if (seg.size == 0) continue
                val stroke = pathOf(ChartGeometry.lineVertices(seg, seg.style == SeriesStyle.STEP, m, ticks.lo, ticks.hi), false)
                items.add(Item(stroke, null, null, palette.seriesColor(s.baseId, state.colorSlots[s.baseId]), true))
            }
        }
        for (s in state.drawn) {
            val ticks = axisFor(state.assignment.sides[s.id] ?: continue)?.ticks ?: continue
            val color = palette.seriesColor(s.id, state.colorSlots[s.baseId])
            for (seg in ChartDomain.runs(s, vp.start, vp.end, threshold)) {
                if (seg.size == 0) continue
                val stroke = pathOf(ChartGeometry.lineVertices(seg, seg.style == SeriesStyle.STEP, m, ticks.lo, ticks.hi), false)
                val fill = if (seg.style == SeriesStyle.AREA) pathOf(ChartGeometry.areaVertices(seg, m, ticks.lo, ticks.hi), true) else null
                val band = if (seg.lo != null && seg.hi != null) pathOf(ChartGeometry.bandVertices(seg, m, ticks.lo, ticks.hi), true) else null
                items.add(Item(stroke, fill, band, color, false))
            }
        }

        // the grid lines follow the primary (left) axis, or the secondary one when it is the only axis: intended, the two scales are not aligned
        val grid = primary ?: secondary
        gridY = if (grid == null) FloatArray(0) else FloatArray(grid.ticks.ticks.size) { m.y(grid.ticks.ticks[it], grid.ticks.lo, grid.ticks.hi) }

        val stops = state.rangeBands?.let { b -> axisFor(b.side)?.let { b.stops to it } }
        if (stops == null) {
            rangeTop = FloatArray(0); rangeBottom = FloatArray(0); rangeColor = IntArray(0)
        } else {
            val (list, axis) = stops
            val tk = axis.ticks
            rangeTop = FloatArray(list.size) { m.y(maxOf(list[it].from, list[it].to), tk.lo, tk.hi).coerceIn(plot.top, plot.bottom) }
            rangeBottom = FloatArray(list.size) { m.y(minOf(list[it].from, list[it].to), tk.lo, tk.hi).coerceIn(plot.top, plot.bottom) }
            rangeColor = IntArray(list.size) { list[it].argb }
        }
        thresholdY = state.threshold?.let { th -> axisFor(th.side)?.let { m.y(th.value, it.ticks.lo, it.ticks.hi) } } ?: Float.NaN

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
        timeHalf = FloatArray(timeLabels.size) { textPaint.measureText(timeLabels[it]) / 2f }
        timeX = FloatArray(axis.ticks.size) { (plot.left + (axis.ticks[it] - vp.start) / span * plot.width).toFloat() }
    }

    companion object {
        /** The longest side of a rendered bitmap, in pixels. */
        const val MAX_RENDER_SIDE = 2048

        /** The size of the axis and time labels, in sp. */
        const val DEFAULT_TEXT_SP = 11f

        /**
         * [state] drawn to a new bitmap of [width] x [height] pixels on the surface colour, for sharing and the widget, by a fresh
         * renderer (so a view's cached state is not touched). A longer side over [MAX_RENDER_SIDE] scales the whole picture down
         * proportionally. The caller owns the returned [Bitmap] and must recycle it.
         */
        @JvmStatic
        fun render(metrics: DisplayMetrics, palette: ChartPalette, state: ChartState, width: Int, height: Int, rtl: Boolean = false,
            textSp: Float = DEFAULT_TEXT_SP, textScale: Float = 1f
        ): Bitmap {
            val w = width.coerceAtLeast(1)
            val h = height.coerceAtLeast(1)
            val scale = if (maxOf(w, h) > MAX_RENDER_SIDE) MAX_RENDER_SIDE.toFloat() / maxOf(w, h) else 1f
            val bw = if (scale < 1f) (w * scale).toInt().coerceAtLeast(1) else w
            val bh = if (scale < 1f) (h * scale).toInt().coerceAtLeast(1) else h
            val renderer = ChartRenderer(metrics, palette, textSp, textScale)
            val bmp = createBitmap(bw, bh)
            val canvas = Canvas(bmp)
            canvas.drawColor(palette.surface)
            canvas.scale(bw / w.toFloat(), bh / h.toFloat())
            renderer.draw(canvas, renderer.layout(state, w.toFloat(), h.toFloat(), rtl, renderer.pad, renderer.pad, renderer.pad, renderer.pad), state)
            return bmp
        }

        /** Alpha (of 255) of the fill below an area line, a min/max band, a range band and a last year line. */
        const val ALPHA_AREA = 51
        const val ALPHA_BAND = 46
        const val ALPHA_RANGE = 36
        const val ALPHA_OVERLAY = 140
    }
}
