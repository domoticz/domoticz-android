package nl.hnogames.domoticz.ui.energy

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.graphics.withClip
import com.google.android.material.color.MaterialColors

/** A rounded horizontal bar split into coloured parts in proportion to their weight; the layout direction is respected. */
class EnergyStackBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val clip = Path()
    private val box = RectF()
    private var weights: List<Double> = emptyList()
    private var colors: List<Int> = emptyList()

    /** [weights] and [colors] pair up; parts with a weight of 0 or less are skipped. */
    fun setParts(weights: List<Double>, @ColorInt colors: List<Int>) {
        if (weights == this.weights && colors == this.colors) return
        this.weights = weights
        this.colors = colors
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        box.set(0f, 0f, w, h)
        clip.rewind()
        clip.addRoundRect(box, r, r, Path.Direction.CW)
        val track = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant, 0xFFCAC4D0.toInt())
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val total = weights.filter { it > 0.0 }.sum()
        canvas.withClip(clip) {
            paint.color = track
            drawRect(box, paint)
            if (total > 0.0) {
                var x = if (rtl) w else 0f
                weights.forEachIndexed { i, wt ->
                    if (wt <= 0.0) return@forEachIndexed
                    val len = (wt / total * w).toFloat()
                    paint.color = colors[i]
                    if (rtl) drawRect(x - len, 0f, x, h, paint) else drawRect(x, 0f, x + len, h, paint)
                    x += if (rtl) -len else len
                }
            }
        }
    }
}
