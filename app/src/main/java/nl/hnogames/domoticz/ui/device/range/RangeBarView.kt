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

    private var layoutInfo: RangeBarLayout? = null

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
        a.recycle()
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        emptyPaint.color = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHighest, 0x33808080)
        tickPaint.color = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF808080.toInt())
        markerPaint.color = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0xFF000000.toInt())
    }

    /** Shows [bar]; the layout is computed once here. A null bar, or one without a layout, draws nothing; the owner hides the view. */
    fun setBar(bar: RangeBar?) {
        layoutInfo = bar?.let { RangeBarMath.layout(it) }
        builtWidth = -1f
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wanted = (trackHeight + 2f * overhang).toInt()
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(wanted, heightMeasureSpec)
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        builtWidth = -1f
    }

    private fun build(width: Float) {
        segmentPaints.clear()
        val l = layoutInfo ?: return
        for (i in l.segments.indices) {
            val seg = l.segments[i]
            val stops = RangeBarMath.stopsFor(l, i)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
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
    }
}
