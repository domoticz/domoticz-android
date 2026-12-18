package nl.hnogames.domoticz.ui.graph

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View
import com.google.android.material.color.MaterialColors

/**
 * Draws the scrub of a [ChartView]: the vertical crosshair, a dot per series and the M3 style tooltip card (colorSurfaceContainerHigh,
 * rounded corners, the time and one line per series with a colour dot and its value). The card flips to the other side of the
 * crosshair at the plot edge. Text and sizes are measured when the content is set ([set]), so [draw] allocates nothing.
 */
internal class ChartScrubPainter(private val view: View) {
    private val density = view.resources.displayMetrics.density
    private val pad = 8f * density
    private val dot = 4f * density
    private val corner = 12f * density
    private val offset = 12f * density

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = density }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f * density }
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val fm = Paint.FontMetrics()

    private var time = ""
    private var lines: Array<String> = emptyArray()
    private var colors = IntArray(0)
    private var timeW = 0f
    private var lineW = 0f
    private var lineH = 0f
    private var cardW = 0f
    private var cardH = 0f

    init {
        refreshColors()
    }

    /** Reads the theme colours again (the view was attached or the configuration changed). */
    fun refreshColors(palette: ChartPalette? = null) {
        cardPaint.color = MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurfaceContainerHigh, 0xFFECE6F0.toInt())
        textPaint.color = MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurface, 0xFF1D1B20.toInt())
        linePaint.color = palette?.label ?: MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())
        ringPaint.color = palette?.surface ?: MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurface, 0xFFFFFBFE.toInt())
        textPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, view.resources.displayMetrics)
        remeasure()
    }

    /** The content of the card: [time] and one line ([lines] and [colors], the colour of the dot) per series. */
    fun set(time: String, lines: Array<String>, colors: IntArray) {
        this.time = time
        this.lines = lines
        this.colors = colors
        remeasure()
    }

    private fun remeasure() {
        textPaint.getFontMetrics(fm)
        lineH = fm.descent - fm.ascent + 2f * density
        timeW = textPaint.measureText(time)
        lineW = 0f
        for (l in lines) lineW = maxOf(lineW, textPaint.measureText(l))
        cardW = 2 * pad + maxOf(timeW, 2 * dot + 4f * density + lineW)
        cardH = 2 * pad + lineH * (1 + lines.size)
    }

    /** The dots are drawn at [dotY] (one per line of the card, NaN for none) on the crosshair at [x]. */
    fun draw(canvas: Canvas, plot: PlotRect, x: Float, dotY: FloatArray) {
        canvas.drawLine(x, plot.top, x, plot.bottom, linePaint)
        for (i in lines.indices) {
            val y = dotY[i]
            if (y.isNaN() || y < plot.top || y > plot.bottom) continue
            dotPaint.color = colors[i]
            canvas.drawCircle(x, y, dot, dotPaint)
            canvas.drawCircle(x, y, dot, ringPaint)
        }
        // the card sits right of the crosshair, left of it when it would leave the plot
        var left = x + offset
        if (left + cardW > plot.right) left = x - offset - cardW
        left = left.coerceIn(0f, (view.width - cardW).coerceAtLeast(0f))
        val top = ScrubMath.cardTop(plot.top, 4f * density, cardH, view.height.toFloat())
        rect.set(left, top, left + cardW, top + cardH)
        canvas.drawRoundRect(rect, corner, corner, cardPaint)
        textPaint.textAlign = Paint.Align.LEFT
        var base = top + pad - fm.ascent
        canvas.drawText(time, left + pad, base, textPaint)
        for (i in lines.indices) {
            base += lineH
            dotPaint.color = colors[i]
            canvas.drawCircle(left + pad + dot, base + (fm.ascent + fm.descent) / 2f, dot, dotPaint)
            canvas.drawText(lines[i], left + pad + 2 * dot + 4f * density, base, textPaint)
        }
    }
}
