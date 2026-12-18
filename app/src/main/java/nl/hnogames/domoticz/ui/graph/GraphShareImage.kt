package nl.hnogames.domoticz.ui.graph

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.TypedValue
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** One legend entry of the shared image: a short line in [color], [dimmed] for a last year overlay. */
class ShareLegendItem(val name: String, val color: Int, val dimmed: Boolean = false)

/**
 * Everything a shared image is made of, taken on the main thread so the work can run on another: the chart [state] (current window),
 * the [title] and [subtitle] of the header, the [legend], the size of the chart view and the colours. [metrics] is copied.
 */
class ShareRequest(
    metrics: DisplayMetrics,
    val palette: ChartPalette,
    val onSurface: Int,
    val state: ChartState,
    val title: String,
    val subtitle: String,
    val legend: List<ShareLegendItem>,
    val viewWidth: Int,
    val viewHeight: Int,
    val rtl: Boolean,
    val fileName: String
) {
    val metrics: DisplayMetrics = DisplayMetrics().also { it.setTo(metrics) }
}

/** Draws the graph to a PNG in the cache folder of the FileProvider `<package>.graphprovider` and hands out its Uri. */
object GraphShareImage {
    private val io: Executor = Executors.newSingleThreadExecutor { r -> Thread(r, "graph-share").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())

    /** Renders and writes off the main thread; [done] is called on the main thread with the content Uri, or null when it failed. */
    @JvmStatic
    fun create(context: Context, request: ShareRequest, done: (Uri?) -> Unit) {
        val app = context.applicationContext
        io.execute {
            var uri: Uri? = null
            try {
                val bitmap = render(request)
                try {
                    val dir = File(app.cacheDir, GraphShare.DIR).apply { mkdirs() }
                    GraphShare.staleImages(dir.list()?.toList().orEmpty(), request.fileName).forEach { File(dir, it).delete() }
                    val file = File(dir, request.fileName)
                    val ok = FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    if (ok) {
                        uri = FileProvider.getUriForFile(app, app.packageName + ".graphprovider", file)
                    } else {
                        file.delete()
                    }
                } finally {
                    bitmap.recycle()
                }
            } catch (_: Throwable) {
                uri = null
            } finally {
                val result = uri
                main.post { done(result) }
            }
        }
    }

    /** The header, the chart and the legend on the surface colour, at most [GraphShare.MAX_SIDE] pixels on a side. The caller recycles the bitmap. */
    @JvmStatic
    fun render(r: ShareRequest): Bitmap {
        val m = r.metrics
        val d = m.density
        fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, m)
        val (cw, ch) = GraphShare.chartSize(r.viewWidth, r.viewHeight)
        val margin = 16f * d
        val inner = (cw - 2 * margin).coerceAtLeast(1f)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(18f); typeface = Typeface.DEFAULT_BOLD; color = r.onSurface }
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(13f); color = r.palette.label }
        val legendPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(12f); color = r.palette.label }
        val swatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 2.5f * d }

        val title = TextUtils.ellipsize(r.title, titlePaint, inner, TextUtils.TruncateAt.END).toString()
        val sub = TextUtils.ellipsize(r.subtitle, subPaint, inner, TextUtils.TruncateAt.END).toString()
        val titleFm = titlePaint.fontMetrics
        val subFm = subPaint.fontMetrics
        val header = 12f * d + (titleFm.descent - titleFm.ascent) + 2f * d + (subFm.descent - subFm.ascent) + 8f * d

        val swatch = 20f * d
        val swatchGap = 6f * d
        val entryGap = 16f * d
        val names = r.legend.map { TextUtils.ellipsize(it.name, legendPaint, (inner - swatch - swatchGap).coerceAtLeast(1f), TextUtils.TruncateAt.END).toString() }
        val rows = GraphShare.legendRows(names.map { swatch + swatchGap + legendPaint.measureText(it) }, inner, entryGap)
        val legFm = legendPaint.fontMetrics
        val rowH = (legFm.descent - legFm.ascent) + 6f * d
        val legendH = if (rows.isEmpty()) 0f else rows.size * rowH + 12f * d

        val fit = GraphShare.fit(cw.toFloat(), header + ch + legendH)
        val bmp = Bitmap.createBitmap(fit.width, fit.height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            canvas.drawColor(r.palette.surface)
            canvas.scale(fit.width / cw.toFloat(), fit.height / (header + ch + legendH))

            val x = if (r.rtl) cw - margin else margin
            val align = if (r.rtl) Paint.Align.RIGHT else Paint.Align.LEFT
            titlePaint.textAlign = align
            subPaint.textAlign = align
            canvas.drawText(title, x, 12f * d - titleFm.ascent, titlePaint)
            canvas.drawText(sub, x, 12f * d + (titleFm.descent - titleFm.ascent) + 2f * d - subFm.ascent, subPaint)

            val chart = ChartRenderer.render(m, r.palette, r.state, cw, ch, r.rtl)
            try {
                canvas.drawBitmap(chart, null, RectF(0f, header, cw.toFloat(), header + ch), Paint(Paint.FILTER_BITMAP_FLAG))
            } finally {
                chart.recycle()
            }

            var y = header + ch + 8f * d
            for (row in rows) {
                var px = margin
                val base = y - legFm.ascent
                for (i in row) {
                    val item = r.legend[i]
                    swatchPaint.color = item.color
                    swatchPaint.alpha = if (item.dimmed) ChartRenderer.ALPHA_OVERLAY else 255
                    val mid = base + (legFm.ascent + legFm.descent) / 2f
                    canvas.drawLine(px, mid, px + swatch, mid, swatchPaint)
                    canvas.drawText(names[i], px + swatch + swatchGap, base, legendPaint)
                    px += swatch + swatchGap + legendPaint.measureText(names[i]) + entryGap
                }
                y += rowH
            }
            return bmp
        } catch (e: Throwable) {
            bmp.recycle()
            throw e
        }
    }
}
