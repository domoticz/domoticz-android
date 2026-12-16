package nl.hnogames.domoticz.ui.energy

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.annotation.ColorInt
import com.google.android.material.color.MaterialColors

/**
 * The last 7 days of a meter as bars with the weekday under each, drawn like [nl.hnogames.domoticz.ui.device.detail.GraphChartView]
 * (theme colours, system font). The days run left to right also in a right-to-left layout (a chart is not mirrored).
 * Days without a value draw no bar; the newest day is the strongest. Colours are resolved when the view attaches and
 * when the configuration changes.
 */
class EnergyWeekBarsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {
    private val density = context.resources.displayMetrics.density
    private val padPx = 4f * density
    private val radiusPx = 4f * density

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint().apply { style = Paint.Style.STROKE; strokeWidth = density }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, context.resources.displayMetrics)
        textAlign = Paint.Align.CENTER
    }
    private val box = RectF()

    private var items: List<WeekBarItem> = emptyList()
    private var barColor = 0xFF6750A4.toInt()
    private var rects: List<BarRect> = emptyList()
    private var plotLeft = 0f
    private var plotRight = 0f
    private var plotBottom = 0f
    private var descent = 0f

    init {
        applyColors()
    }

    private fun applyColors() {
        textPaint.color = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())
        gridPaint.color = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant, 0xFFCAC4D0.toInt())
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

    /** Shows [items] (oldest first) in [color]; empty clears the chart. The same data again changes nothing. */
    fun setBars(items: List<WeekBarItem>, @ColorInt color: Int) {
        if (items == this.items && color == barColor) return
        this.items = items
        barColor = color
        layoutBars()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutBars()
    }

    private fun layoutBars() {
        rects = emptyList()
        val w = width.toFloat()
        val h = height.toFloat()
        if (items.isEmpty() || w <= 0f || h <= 0f) return
        val fm = textPaint.fontMetrics
        descent = fm.descent
        val textH = fm.descent - fm.ascent
        plotLeft = padPx
        plotRight = w - padPx
        plotBottom = h - textH - padPx * 2
        rects = EnergyWeekBarsMath.bars(items.map { it.value }, plotLeft, plotRight, padPx, plotBottom)
    }

    override fun onDraw(canvas: Canvas) {
        if (items.isEmpty()) return
        canvas.drawLine(plotLeft, plotBottom, plotRight, plotBottom, gridPaint)
        val newest = items.lastIndex
        for (r in rects) {
            barPaint.color = if (r.index == newest) barColor else (barColor and 0x00FFFFFF) or (ALPHA_OLDER shl 24)
            box.set(r.left, r.top, r.right, r.bottom)
            canvas.drawRoundRect(box, radiusPx, radiusPx, barPaint)
        }
        val slot = (plotRight - plotLeft) / items.size
        val baseline = height - descent
        items.forEachIndexed { i, item ->
            canvas.drawText(item.label, plotLeft + slot * (i + 0.5f), baseline, textPaint)
        }
    }

    private companion object {
        /** 60% of 255 */
        const val ALPHA_OLDER = 153
    }
}
