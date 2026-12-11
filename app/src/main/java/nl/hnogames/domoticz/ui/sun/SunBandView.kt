package nl.hnogames.domoticz.ui.sun

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.google.android.material.color.MaterialColors

/**
 * The 24h of a day as a rounded band of [Phase] colours, 00:00 at the start edge (the right edge in RTL),
 * with a marker for the current minute. Decorative: not exposed to accessibility.
 */
class SunBandView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {
    private var starts = IntArray(0)
    private var ends = IntArray(0)
    private var colors = IntArray(0)
    private var nowMin = -1

    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val bounds = RectF()
    private val marker = RectF()
    private val outline = RectF()
    private val markerHalf = 2f * density
    private val outlineWidth = 2f * density
    private val corner = 12f * density

    // Fallbacks keep the view usable under a theme that lacks the Material 3 colour roles
    private val dayColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondaryContainer, Color.LTGRAY)
    private val nightColor = MaterialColors.layer(
        MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface, Color.WHITE),
        MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface, Color.BLACK),
        0.6f
    )

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        markerPaint.color = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface, Color.BLACK)
        outlinePaint.color = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface, Color.WHITE)
    }

    /** [nowMin] is a minute of the day, or negative for no marker. */
    fun setData(times: SunTimes, nowMin: Int) {
        val segs = times.segments()
        starts = IntArray(segs.size) { segs[it].startMin }
        ends = IntArray(segs.size) { segs[it].endMin }
        colors = IntArray(segs.size) { SunBandColors.forPhase(segs[it].phase, dayColor, nightColor) }
        this.nowMin = if (nowMin < 0) -1 else Math.floorMod(nowMin, SunTimes.MINUTES_PER_DAY)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        bounds.set(0f, 0f, w.toFloat(), h.toFloat())
        clip.reset()
        clip.addRoundRect(bounds, corner, corner, Path.Direction.CW)
    }

    private fun x(min: Int, rtl: Boolean): Float {
        val f = min.toFloat() / SunTimes.MINUTES_PER_DAY * width
        return if (rtl) width - f else f
    }

    override fun onDraw(canvas: Canvas) {
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val h = height.toFloat()
        val save = canvas.save()
        canvas.clipPath(clip)
        for (i in starts.indices) {
            val a = x(starts[i], rtl)
            val b = x(ends[i], rtl)
            fill.color = colors[i]
            canvas.drawRect(minOf(a, b), 0f, maxOf(a, b), h, fill)
        }
        canvas.restoreToCount(save)
        if (nowMin >= 0) {
            val cx = x(nowMin, rtl).coerceIn(markerHalf + outlineWidth, width - markerHalf - outlineWidth)
            outline.set(cx - markerHalf - outlineWidth, 0f, cx + markerHalf + outlineWidth, h)
            marker.set(cx - markerHalf, outlineWidth, cx + markerHalf, h - outlineWidth)
            canvas.drawRoundRect(outline, markerHalf + outlineWidth, markerHalf + outlineWidth, outlinePaint)
            canvas.drawRoundRect(marker, markerHalf, markerHalf, markerPaint)
        }
    }
}
