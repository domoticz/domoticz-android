package nl.hnogames.domoticz.ui.energy

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.provider.Settings
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R
import nl.hnogames.domoticzapi.R as ApiR
import nl.hnogames.domoticz.ui.device.DeviceColors
import nl.hnogames.domoticz.ui.device.DeviceHue
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The energy flow diagram: solar on top, grid at the start side, battery at the end side (both left and right in a
 * left-to-right layout, mirrored in right-to-left), the house at the bottom and the extras with a power value as small
 * nodes below it. A flow that carries power animates (moving dashes, or dots without [EnergyCard.Flow.withLines]; faster
 * for more power), an idle one is faint. It animates only while attached and visible, and shows static arrows when the
 * animator duration scale is 0.
 */
class EnergyFlowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {
    private class Node(
        val cx: Float,
        val cy: Float,
        val radius: Float,
        val hue: DeviceHue,
        val icon: Drawable?,
        val label: String?,
        val labelAbove: Boolean,
        val soc: Double? = null,
    )

    private class Edge(
        val x1: Float, val y1: Float, val x2: Float, val y2: Float,
        val watts: Double,
        val hue: DeviceHue,
    ) {
        val length = hypot(x2 - x1, y2 - y1)
        val active get() = watts >= ACTIVE_W && length > 0f
    }

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, context.resources.displayMetrics)
        textAlign = Paint.Align.CENTER
    }
    private val arrow = Path()
    private val ringBox = RectF()

    private var card: EnergyCard.Flow? = null
    private var nodes: List<Node> = emptyList()
    private var edges: List<Edge> = emptyList()
    private var textColor = 0
    private var outlineColor = 0
    private var phase = 0f
    private var staticArrows = false

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = CYCLE_MS
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    init {
        applyColors()
    }

    private fun applyColors() {
        textColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())
        outlineColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant, 0xFFCAC4D0.toInt())
        textPaint.color = textColor
    }

    /** Shows [flow]; the same value again changes nothing. */
    fun setFlow(flow: EnergyCard.Flow?) {
        if (flow == card) return
        val hadExtras = card?.extras?.isNotEmpty() == true
        card = flow
        contentDescription = flow?.let { describe(it) }
        if (hadExtras != (flow?.extras?.isNotEmpty() == true)) requestLayout()
        rebuild()
        updateAnimation()
        invalidate()
    }

    private fun describe(f: EnergyCard.Flow): String {
        val fmt = EnergyFormat(context.resources.configuration.locales[0])
        val parts = ArrayList<String>()
        parts.add(context.getString(R.string.energy_cd_house, fmt.power(f.flows.houseW)))
        if (f.hasSolar) {
            val w = f.flows.solarToHouse + f.flows.solarToGrid + f.flows.solarToBattery
            parts.add(context.getString(R.string.energy_cd_solar, fmt.power(w)))
        }
        if (f.hasGrid) {
            val imp = f.flows.gridToHouse + f.flows.gridToBattery
            val exp = f.flows.solarToGrid + f.flows.batteryToGrid
            parts.add(
                when {
                    exp >= ACTIVE_W -> context.getString(R.string.energy_cd_grid_export, fmt.power(exp))
                    imp >= ACTIVE_W -> context.getString(R.string.energy_cd_grid_import, fmt.power(imp))
                    else -> context.getString(R.string.energy_cd_grid_idle)
                }
            )
        }
        if (f.hasBattery) {
            val charge = f.flows.solarToBattery + f.flows.gridToBattery
            val discharge = f.flows.batteryToHouse + f.flows.batteryToGrid
            parts.add(
                when {
                    charge >= ACTIVE_W -> context.getString(R.string.energy_cd_battery_charging, fmt.power(charge))
                    discharge >= ACTIVE_W -> context.getString(R.string.energy_cd_battery_discharging, fmt.power(discharge))
                    else -> context.getString(R.string.energy_cd_battery_idle)
                }
            )
        }
        return parts.joinToString(", ")
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val extras = card?.extras?.isNotEmpty() == true
        val h = dp(if (extras) HEIGHT_DP + EXTRAS_DP else HEIGHT_DP).toInt()
        setMeasuredDimension(resolveSize(dp(WIDTH_DP).toInt(), widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuild()
        updateAnimation()
    }

    override fun onRtlPropertiesChanged(layoutDirection: Int) {
        super.onRtlPropertiesChanged(layoutDirection)
        rebuild()
    }

    private fun icon(res: Int): Drawable? {
        if (res == 0) return null
        return try {
            ContextCompat.getDrawable(context, res)?.let { DrawableCompat.wrap(it.mutate()) }
        } catch (e: Resources.NotFoundException) {
            null
        }
    }

    private fun rebuild() {
        val f = card
        if (f == null || width <= 0) {
            nodes = emptyList(); edges = emptyList()
            return
        }
        val fm = textPaint.fontMetrics
        val labelH = fm.descent - fm.ascent
        val r = dp(NODE_DP)
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val cx = width / 2f
        val dx = min(dp(DX_DP), width / 2f - r - dp(8f))
        val solarY = dp(8f) + labelH + dp(4f) + r
        val houseY = solarY + dp(SPAN_DP)
        val midY = (solarY + houseY) / 2f
        val gridX = if (rtl) cx + dx else cx - dx
        val batteryX = if (rtl) cx - dx else cx + dx
        val fmt = EnergyFormat(context.resources.configuration.locales[0])

        val solar = if (f.hasSolar) Node(cx, solarY, r, DeviceHue.LIGHT, icon(ApiR.drawable.dz_solar_power_fill), f.solarText, true) else null
        val grid = if (f.hasGrid) Node(gridX, midY, r, DeviceHue.COOL, icon(ApiR.drawable.dz_electric_meter_fill), f.gridText, true) else null
        val battery = if (f.hasBattery) {
            val label = listOfNotNull(f.socPercent?.let { fmt.percent(it) }, f.batteryText).joinToString(" · ").ifEmpty { null }
            Node(batteryX, midY, r, DeviceHue.OK, icon(R.drawable.battery_charging_90_24px), label, true, f.socPercent)
        } else null
        val house = Node(cx, houseY, r, DeviceHue.NEUTRAL, icon(R.drawable.house), f.houseText, false)

        val list = ArrayList<Node>()
        listOfNotNull(solar, grid, battery).forEach(list::add)
        list.add(house)

        val fl = f.flows
        val e = ArrayList<Edge>()
        fun link(a: Node?, b: Node?, w: Double, hue: DeviceHue) {
            if (a == null || b == null) return
            val len = hypot(b.cx - a.cx, b.cy - a.cy)
            if (len <= a.radius + b.radius) return
            val ux = (b.cx - a.cx) / len
            val uy = (b.cy - a.cy) / len
            val gap = dp(4f)
            e.add(Edge(a.cx + ux * (a.radius + gap), a.cy + uy * (a.radius + gap), b.cx - ux * (b.radius + gap), b.cy - uy * (b.radius + gap), w, hue))
        }
        link(solar, house, fl.solarToHouse, DeviceHue.LIGHT)
        link(solar, grid, fl.solarToGrid, DeviceHue.LIGHT)
        link(solar, battery, fl.solarToBattery, DeviceHue.LIGHT)
        link(grid, house, fl.gridToHouse, DeviceHue.COOL)
        link(grid, battery, fl.gridToBattery, DeviceHue.COOL)
        link(battery, house, fl.batteryToHouse, DeviceHue.OK)
        link(battery, grid, fl.batteryToGrid, DeviceHue.OK)

        // the extras: small nodes in a row below the house, flowing out of its label
        if (f.extras.isNotEmpty()) {
            val er = dp(EXTRA_NODE_DP)
            val labelBottom = houseY + r + dp(4f) + labelH
            val extraY = labelBottom + dp(14f) + er
            val step = min(dp(EXTRA_STEP_DP), (width - dp(16f)) / f.extras.size)
            f.extras.forEachIndexed { i, x ->
                val off = (i - (f.extras.size - 1) / 2f) * step
                val ex = if (rtl) cx - off else cx + off
                val n = Node(ex, extraY, er, DeviceHue.NEUTRAL, icon(EnergyIconRes.resolve(context, x.iconName)), x.text, false)
                list.add(n)
                val len = hypot(ex - cx, extraY - er - labelBottom)
                if (len > 0f) e.add(Edge(cx, labelBottom, ex, extraY - er - dp(4f), x.watts, DeviceHue.NEUTRAL))
            }
        }
        nodes = list
        edges = e
    }

    private fun speed(w: Double): Int = when {
        w < 250.0 -> 1
        w < 1500.0 -> 2
        else -> 3
    }

    override fun onDraw(canvas: Canvas) {
        val f = card ?: return
        val stroke = dp(2f)
        for (e in edges) {
            linePaint.strokeWidth = stroke
            linePaint.color = (outlineColor and 0x00FFFFFF) or (0x99 shl 24)
            canvas.drawLine(e.x1, e.y1, e.x2, e.y2, linePaint)
        }
        for (e in edges) {
            if (!e.active) continue
            val color = DeviceColors.of(context, e.hue).onContainer
            linePaint.color = color
            fillPaint.color = color
            if (staticArrows) drawArrow(canvas, e) else if (animator.isStarted) {
                val p = (phase * speed(e.watts)) % 1f
                if (f.withLines) drawDashes(canvas, e, p) else drawDots(canvas, e, p)
            }
        }
        val pad = dp(4f)
        for (n in nodes) {
            val c = DeviceColors.of(context, n.hue)
            fillPaint.color = c.container
            canvas.drawCircle(n.cx, n.cy, n.radius, fillPaint)
            if (n.soc != null) {
                val rr = n.radius + dp(3f)
                ringPaint.strokeWidth = dp(3f)
                ringBox.set(n.cx - rr, n.cy - rr, n.cx + rr, n.cy + rr)
                ringPaint.color = outlineColor
                canvas.drawArc(ringBox, 0f, 360f, false, ringPaint)
                ringPaint.color = c.onContainer
                canvas.drawArc(ringBox, -90f, (n.soc.coerceIn(0.0, 100.0) * 3.6).toFloat(), false, ringPaint)
            }
            n.icon?.let {
                val half = n.radius * 0.5f
                it.setBounds((n.cx - half).toInt(), (n.cy - half).toInt(), (n.cx + half).toInt(), (n.cy + half).toInt())
                DrawableCompat.setTint(it, c.onContainer)
                it.draw(canvas)
            }
            n.label?.let { text ->
                val fm = textPaint.fontMetrics
                val y = if (n.labelAbove) n.cy - n.radius - dp(if (n.soc != null) 7f else 4f) - fm.descent
                else n.cy + n.radius + pad - fm.ascent
                val half = textPaint.measureText(text) / 2f
                val x = n.cx.coerceIn(half + pad, max(half + pad, width - half - pad))
                canvas.drawText(text, x, y, textPaint)
            }
        }
    }

    private fun drawDashes(canvas: Canvas, e: Edge, p: Float) {
        linePaint.strokeWidth = dp(3f)
        val dash = dp(8f)
        val period = dash + dp(6f)
        val ux = (e.x2 - e.x1) / e.length
        val uy = (e.y2 - e.y1) / e.length
        var s = -period + p * period
        while (s < e.length) {
            val a = max(s, 0f)
            val b = min(s + dash, e.length)
            if (b > a) canvas.drawLine(e.x1 + ux * a, e.y1 + uy * a, e.x1 + ux * b, e.y1 + uy * b, linePaint)
            s += period
        }
    }

    private fun drawDots(canvas: Canvas, e: Edge, p: Float) {
        val period = dp(16f)
        val ux = (e.x2 - e.x1) / e.length
        val uy = (e.y2 - e.y1) / e.length
        var s = -period + p * period
        while (s < e.length) {
            if (s >= 0f) canvas.drawCircle(e.x1 + ux * s, e.y1 + uy * s, dp(2.5f), fillPaint)
            s += period
        }
    }

    private fun drawArrow(canvas: Canvas, e: Edge) {
        linePaint.strokeWidth = dp(3f)
        canvas.drawLine(e.x1, e.y1, e.x2, e.y2, linePaint)
        val ux = (e.x2 - e.x1) / e.length
        val uy = (e.y2 - e.y1) / e.length
        val mx = (e.x1 + e.x2) / 2f
        val my = (e.y1 + e.y2) / 2f
        val s = dp(7f)
        arrow.rewind()
        arrow.moveTo(mx + ux * s, my + uy * s)
        arrow.lineTo(mx - ux * s - uy * s, my - uy * s + ux * s)
        arrow.lineTo(mx - ux * s + uy * s, my - uy * s - ux * s)
        arrow.close()
        canvas.drawPath(arrow, fillPaint)
    }

    private fun animationScale(): Float =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

    private fun updateAnimation() {
        val active = edges.any { it.active }
        val scale = animationScale()
        val visible = isAttachedToWindow && isShown && windowVisibility == VISIBLE
        staticArrows = active && scale == 0f
        val run = visible && active && scale != 0f
        if (run && !animator.isStarted) animator.start() else if (!run && animator.isStarted) animator.cancel()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        applyColors()
        updateAnimation()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateAnimation()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        applyColors()
        invalidate()
    }

    private companion object {
        const val ACTIVE_W = 1.0
        const val CYCLE_MS = 1800L
        const val WIDTH_DP = 320f
        const val HEIGHT_DP = 268f
        const val EXTRAS_DP = 84f
        const val NODE_DP = 26f
        const val EXTRA_NODE_DP = 18f
        const val EXTRA_STEP_DP = 96f
        const val DX_DP = 110f
        const val SPAN_DP = 160f
    }
}
