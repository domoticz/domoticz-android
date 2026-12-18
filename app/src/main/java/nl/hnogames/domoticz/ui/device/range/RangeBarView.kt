package nl.hnogames.domoticz.ui.device.range

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R

/**
 * The range bar of a device: a rounded track in which every user-defined range is drawn with its own colour, faded beyond the
 * value (full colour between the zero point and the value), a zero tick and a small value marker. All geometry comes from
 * [RangeBarMath]; this view only paints it. No text. The track height is the `rangeBarHeight` attribute (default 4dp).
 *
 * With `rangeBarStyle="edge"` (device tiles) the same segments are painted as a coloured stroke along the top outline of the
 * card the view overlays: the top corner arcs plus a straight part down each side ([RangeEdgeMath]). The axis maps along x only;
 * every segment is a clipRect slab of the one path, so the stroke follows the corners. The view never takes space of its own
 * in this mode: it measures to whatever it is given. The value marker is a small triangle just inside the line.
 */
class RangeBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val trackHeight: Float
    private val overhang = 2f * density
    private val tickWidth = 1f * density
    private val markerWidth = 2f * density

    private val edge: Boolean
    private val edgeStroke: Float
    private val edgeCorner: Float
    private val edgeSide: Float

    private var currentBar: RangeBar? = null
    private var layoutInfo: RangeBarLayout? = null

    private val edgePath = Path()
    private val markerPath = Path()
    private val edgeEmptyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgeTickPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgeMarkerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var edgeGeometry: EdgeGeometry? = null

    private val trackRect = RectF()
    private val clipPath = Path()
    private val segmentRect = RectF()
    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tickPaint = Paint().apply { style = Paint.Style.FILL }
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    /** One paint per segment of [layoutInfo]; rebuilt when the bar or the width changes, never in onDraw. */
    private val segmentPaints = ArrayList<Paint>()
    private var builtWidth = -1f

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.RangeBarView, defStyleAttr, 0)
        trackHeight = a.getDimension(R.styleable.RangeBarView_rangeBarHeight, 4f * density)
        edge = a.getInt(R.styleable.RangeBarView_rangeBarStyle, 0) == 1
        edgeStroke = a.getDimension(R.styleable.RangeBarView_rangeEdgeStroke, 3f * density)
        edgeCorner = a.getDimension(R.styleable.RangeBarView_rangeEdgeCornerRadius, 24f * density)
        edgeSide = a.getDimension(R.styleable.RangeBarView_rangeEdgeSide, 4f * density)
        a.recycle()
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        emptyPaint.color = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHighest, 0x33808080)
        tickPaint.color = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF808080.toInt())
        markerPaint.color = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0xFF000000.toInt())
        if (edge) {
            for (p in listOf(edgeEmptyPaint, edgeTickPaint)) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = edgeStroke
                p.strokeCap = Paint.Cap.BUTT
                p.strokeJoin = Paint.Join.ROUND
            }
            val variant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF808080.toInt())
            edgeEmptyPaint.color = emptyPaint.color
            edgeTickPaint.color = variant
            edgeMarkerPaint.color = variant
            val halfBase = MARKER_WIDTH_DP * density / 2f
            markerPath.moveTo(0f, 0f)
            markerPath.lineTo(-halfBase, MARKER_HEIGHT_DP * density)
            markerPath.lineTo(halfBase, MARKER_HEIGHT_DP * density)
            markerPath.close()
        }
    }

    /** Shows [bar]; the layout is computed once here. A null bar, or one without a layout, draws nothing; the owner hides the view. */
    fun setBar(bar: RangeBar?) {
        if (bar == currentBar) return
        currentBar = bar
        layoutInfo = bar?.let { RangeBarMath.layout(it) }
        builtWidth = -1f
        if (width > 0) build(width.toFloat())
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (edge) {
            // an overlay: never makes the card it sits on any bigger
            setMeasuredDimension(getDefaultSize(0, widthMeasureSpec), resolveSize(0, heightMeasureSpec))
            return
        }
        val wanted = (trackHeight + 2f * overhang).toInt()
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(wanted, heightMeasureSpec)
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        builtWidth = -1f
        if (edge) buildEdgePath(w.toFloat(), h.toFloat())
        if (w > 0) build(w.toFloat())
    }

    private fun buildEdgePath(w: Float, h: Float) {
        val g = EdgeGeometry(w, h, edgeCorner, edgeStroke, edgeSide)
        edgeGeometry = g
        val i = RangeEdgeMath.inset(g)
        val r = RangeEdgeMath.centerRadius(g)
        val endY = RangeEdgeMath.sideEndY(g)
        edgePath.rewind()
        edgePath.moveTo(i, endY)
        edgePath.lineTo(i, i + r)
        if (r > 0f) {
            trackRect.set(i, i, i + 2f * r, i + 2f * r)
            edgePath.arcTo(trackRect, 180f, 90f, false)
        }
        edgePath.lineTo(w - i - r, i)
        if (r > 0f) {
            trackRect.set(w - i - 2f * r, i, w - i, i + 2f * r)
            edgePath.arcTo(trackRect, 270f, 90f, false)
        }
        edgePath.lineTo(w - i, endY)
    }

    private fun build(width: Float) {
        segmentPaints.clear()
        val l = layoutInfo ?: return
        for (i in l.segments.indices) {
            val seg = l.segments[i]
            val stops = RangeBarMath.stopsFor(l, i)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                if (edge) {
                    style = Paint.Style.STROKE
                    strokeWidth = edgeStroke
                    strokeCap = Paint.Cap.BUTT
                    strokeJoin = Paint.Join.ROUND
                } else style = Paint.Style.FILL
            }
            if (stops.size >= 2) {
                val f0 = stops.first().fraction
                val f1 = stops.last().fraction
                val x0 = (f0 * width).toFloat()
                val x1 = (f1 * width).toFloat()
                if (x1 - x0 > 0.5f) {
                    val colors = IntArray(stops.size) { stops[it].argb }
                    val positions = FloatArray(stops.size) { ((stops[it].fraction - f0) / (f1 - f0)).toFloat().coerceIn(0f, 1f) }
                    paint.shader = LinearGradient(x0, 0f, x1, 0f, colors, positions, Shader.TileMode.CLAMP)
                } else {
                    paint.color = stops.first().argb
                }
            } else {
                paint.color = seg.argb
            }
            segmentPaints.add(paint)
        }
        builtWidth = width
    }

    override fun onDraw(canvas: Canvas) {
        val l = layoutInfo ?: return
        val w = width.toFloat()
        if (w <= 0f) return
        if (builtWidth != w) build(w)
        if (edge) {
            drawEdge(canvas, l, w)
            return
        }
        val top = (height - trackHeight) / 2f
        val bottom = top + trackHeight
        val radius = trackHeight / 2f
        trackRect.set(0f, top, w, bottom)

        val save = canvas.save()
        if (layoutDirection == LAYOUT_DIRECTION_RTL) canvas.scale(-1f, 1f, w / 2f, height / 2f)

        clipPath.rewind()
        clipPath.addRoundRect(trackRect, radius, radius, Path.Direction.CW)
        val clipSave = canvas.save()
        canvas.clipPath(clipPath)
        // the empty track, which the gaps between ranges keep
        canvas.drawRect(trackRect, emptyPaint)
        // everything faded, then the part between the zero point and the value at full colour
        drawSegments(canvas, l, w, top, bottom, FADED_ALPHA)
        val lit = l.lit
        if (lit != null && lit.second > lit.first) {
            val inner = canvas.save()
            canvas.clipRect((lit.first * w).toFloat(), top, (lit.second * w).toFloat(), bottom)
            drawSegments(canvas, l, w, top, bottom, 255)
            canvas.restoreToCount(inner)
        }
        canvas.restoreToCount(clipSave)

        if (l.originFraction > 0.0 && l.originFraction < 1.0) {
            val x = (l.originFraction * w).toFloat()
            canvas.drawRect(x - tickWidth / 2f, top, x + tickWidth / 2f, bottom, tickPaint)
        }
        l.valueFraction?.let { f ->
            val half = markerWidth / 2f
            val x = (f * w).toFloat().coerceIn(half, w - half)
            canvas.drawRoundRect(x - half, 0f, x + half, height.toFloat(), half, half, markerPaint)
        }
        canvas.restoreToCount(save)
    }

    private fun drawEdge(canvas: Canvas, l: RangeBarLayout, w: Float) {
        val g = edgeGeometry ?: return
        val h = height.toFloat()
        val save = canvas.save()
        if (layoutDirection == LAYOUT_DIRECTION_RTL) canvas.scale(-1f, 1f, w / 2f, h / 2f)

        canvas.drawPath(edgePath, edgeEmptyPaint)
        drawEdgeSegments(canvas, l, w, h, FADED_ALPHA_EDGE)
        val lit = l.lit
        if (lit != null && lit.second > lit.first) {
            val inner = canvas.save()
            canvas.clipRect((lit.first * w).toFloat(), 0f, (lit.second * w).toFloat(), h)
            drawEdgeSegments(canvas, l, w, h, 255)
            canvas.restoreToCount(inner)
        }
        if (l.originFraction > 0.0 && l.originFraction < 1.0) {
            val x = RangeEdgeMath.xFor(l.originFraction, w)
            val inner = canvas.save()
            canvas.clipRect(x - tickWidth / 2f, 0f, x + tickWidth / 2f, h)
            canvas.drawPath(edgePath, edgeTickPaint)
            canvas.restoreToCount(inner)
        }
        l.valueFraction?.let { f ->
            val x = RangeEdgeMath.xFor(f, w).coerceIn(0f, w)
            val inner = canvas.save()
            canvas.translate(x, RangeEdgeMath.centerY(g, x) + edgeStroke / 2f)
            canvas.rotate(Math.toDegrees(RangeEdgeMath.inwardNormal(g, x).toDouble()).toFloat() - 90f)
            canvas.drawPath(markerPath, edgeMarkerPaint)
            canvas.restoreToCount(inner)
        }
        canvas.restoreToCount(save)
    }

    private fun drawEdgeSegments(canvas: Canvas, l: RangeBarLayout, w: Float, h: Float, alpha: Int) {
        for (i in l.segments.indices) {
            val seg = l.segments[i]
            val paint = segmentPaints.getOrNull(i) ?: continue
            val x0 = (seg.start * w).toFloat()
            val x1 = (seg.end * w).toFloat()
            if (x1 <= x0) continue
            paint.alpha = alpha
            val inner = canvas.save()
            canvas.clipRect(x0, 0f, x1, h)
            canvas.drawPath(edgePath, paint)
            canvas.restoreToCount(inner)
        }
    }

    private fun drawSegments(canvas: Canvas, l: RangeBarLayout, w: Float, top: Float, bottom: Float, alpha: Int) {
        for (i in l.segments.indices) {
            val seg = l.segments[i]
            val paint = segmentPaints.getOrNull(i) ?: continue
            paint.alpha = alpha
            segmentRect.set((seg.start * w).toFloat(), top, (seg.end * w).toFloat(), bottom)
            if (segmentRect.right > segmentRect.left) canvas.drawRect(segmentRect, paint)
        }
    }

    private companion object {
        /** The part of the track beyond the value: about 35% of 255. */
        const val FADED_ALPHA = 89

        /** Beyond the value on the edge stroke, which is thinner and on a card, so fainter. */
        const val FADED_ALPHA_EDGE = 64
        const val MARKER_WIDTH_DP = 8f
        const val MARKER_HEIGHT_DP = 5f
    }
}
