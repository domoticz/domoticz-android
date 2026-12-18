package nl.hnogames.domoticz.ui.graph

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Rect
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.ViewCompat
import nl.hnogames.domoticz.ui.device.detail.GraphRange

/** Told when the user scrubs: [t] is the time of the matched point and [values] the matched point of each series there; [t] is null (and [values] empty) when the scrub ends. */
fun interface OnScrubListener {
    fun onScrub(t: Long?, values: List<HitItem>)
}

/** Told when the user zoomed or panned (or reset with a double tap) to [viewport]. */
fun interface OnViewportChangeListener {
    fun onViewportChanged(viewport: Viewport)
}

/**
 * The chart: holds a [ChartState], draws it with a [ChartRenderer] and handles touch. The time axis runs left to right also in a
 * right-to-left layout, the value gutters mirror (see [ChartLayout]). Colours are read again when the view is attached, so a theme
 * change shows.
 *
 * Gestures: a one finger horizontal drag scrubs (crosshair, a dot per series and a tooltip card, a haptic tick at each new point,
 * see [onScrubListener]); two fingers pinch-zoom and pan the [Viewport]; a double tap shows everything again. The parent is told
 * not to intercept only while a scrub, pinch or pan is active, so a vertical swipe scrolls the parent. D-pad left/right moves the
 * scrub and announces the values.
 *
 * Accessibility: the content description (of the node, not stored) is the summary of what is drawn in the window ([ChartSummary]), built lazily when a
 * service asks (and cached), from [texts] and [format] (injected so tests and other screens can replace them); the virtual time
 * segments come from [ChartA11yHelper]. Changes during a gesture refresh them once, after the gesture settled.
 */
class ChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val renderer = ChartRenderer(context.resources.displayMetrics, ChartPalette.from(context))
    private val scrub = ChartScrubPainter(this)
    private val a11y = ChartA11yHelper(this)
    private var layout: ChartLayout? = null
    private var layoutFor: ChartState? = null

    /** The text pieces of the description; setting them refreshes it. */
    var texts: SummaryTexts = AndroidSummaryTexts(context)
        set(value) {
            field = value
            descriptionChanged()
        }

    /** The number and time formats of the description and the tooltip; setting them refreshes the description. */
    var format: SummaryFormat = AndroidSummaryFormat(context)
        set(value) {
            field = value
            descriptionChanged()
        }

    /** Told about the scrub, so the screen can show the values or stats of the point. */
    var onScrubListener: OnScrubListener? = null

    /** Told when a gesture changed the window. */
    var onViewportChangeListener: OnViewportChangeListener? = null

    /** What is drawn; null draws nothing. Set a new [ChartState] to change anything (the paths are rebuilt only then). */
    var state: ChartState? = null
        private set
    private var range = GraphRange.DAY

    // touch
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var mode = MODE_NONE
    private var downX = 0f
    private var downY = 0f
    private var focusX = Float.NaN
    private var doubleTapped = false
    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            if (!ready()) return false
            parentDisallow(true)
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val s = state ?: return false
            val p = if (ready()) renderer.plot else null
            if (p == null) return false
            val focusT = renderer.tOf(detector.focusX.coerceIn(p.left, p.right))
            applyViewport(s.viewport.pinch(focusT, detector.scaleFactor.toDouble()))
            return true
        }
    })
    private val tapDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            doubleTapped = true
            state?.let { applyViewport(it.viewport.reset()) }
            return true
        }
    })

    // scrub
    private var scrubActive = false
    private var scrubT = 0L
    private var scrubItems: List<HitItem> = emptyList()
    private var scrubDotY = FloatArray(0)

    // lazy accessibility texts, keyed by what they were built from
    private var summaryText: String? = null
    private var summaryState: ChartState? = null
    private var segmentList: List<ChartSegment> = emptyList()
    private var segmentState: ChartState? = null
    private var cacheTexts: SummaryTexts? = null
    private var cacheFormat: SummaryFormat? = null
    private var cacheRange: GraphRange? = null
    private val refreshA11y = Runnable { a11y.invalidateRoot() }

    init {
        ViewCompat.setAccessibilityDelegate(this, a11y)
        scaleDetector.isQuickScaleEnabled = false // a double tap resets the window; a tap-and-drag must not also scale
        isFocusable = true
    }

    /** Shows [state] of the data range [range] (for the description); null clears the chart. */
    fun setChart(state: ChartState?, range: GraphRange) {
        this.state = state
        this.range = range
        clearScrub()
        a11y.invalidateRoot() // drop stale virtual ids now, the debounced update follows
        importantForAccessibility = if (state == null) IMPORTANT_FOR_ACCESSIBILITY_NO else IMPORTANT_FOR_ACCESSIBILITY_YES
        layout = null
        descriptionChanged()
        invalidate()
    }

    /** The same chart in another window (a call from outside; gestures use the same path and tell [onViewportChangeListener]). */
    fun setViewport(viewport: Viewport) {
        val s = state ?: return
        if (viewport.start == s.viewport.start && viewport.end == s.viewport.end) return
        clearScrub() // the scrub time may be outside the new window
        state = s.withViewport(viewport)
        descriptionChanged()
        invalidate()
    }

    private fun applyViewport(viewport: Viewport) {
        val s = state ?: return
        if (viewport.start == s.viewport.start && viewport.end == s.viewport.end) return
        state = s.withViewport(viewport)
        descriptionChanged()
        invalidate()
        onViewportChangeListener?.onViewportChanged(viewport)
    }

    /** What the screen reader gets changed: the cached texts are dropped, and the services are told once things settled. */
    private fun descriptionChanged() {
        summaryText = null
        segmentState = null
        removeCallbacks(refreshA11y)
        if (a11yEnabled()) postDelayed(refreshA11y, A11Y_DEBOUNCE_MS)
    }

    private fun a11yEnabled(): Boolean = (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isEnabled == true

    private fun checkCache() {
        if (cacheTexts !== texts || cacheFormat !== format || cacheRange != range) {
            cacheTexts = texts
            cacheFormat = format
            cacheRange = range
            summaryText = null
            segmentState = null
        }
    }

    /** The summary of what is drawn in the window; built when a service asks (see [onInitializeAccessibilityNodeInfo]) and cached until something changes. */
    private fun summary(): String? {
        val s = state ?: return null
        checkCache()
        if (summaryText == null || summaryState !== s) {
            summaryText = ChartSummary.all(s.drawn, range, texts, format, s.viewport.start, s.viewport.end)
            summaryState = s
        }
        return summaryText
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (info.contentDescription == null) info.contentDescription = summary()
    }

    internal fun a11ySegments(): List<ChartSegment> {
        val s = state ?: return emptyList()
        checkCache()
        if (segmentState !== s) {
            segmentList = ChartSummary.segments(s.drawn, range, texts, format, s.viewport.start, s.viewport.end)
            segmentState = s
        }
        return segmentList
    }

    /** The description of a virtual id that is stale or unknown: an accessibility event needs some text. */
    internal fun a11yFallback(): String = texts.noValues()

    /** Puts the bounds of virtual segment [i] (in view pixels) into [out]; false when there is no plot. */
    internal fun a11yBounds(i: Int, out: Rect): Boolean {
        val seg = a11ySegments().getOrNull(i) ?: return false
        if (!ready()) return false
        val p = renderer.plot ?: return false
        out.set(renderer.xOf(seg.from).toInt(), p.top.toInt(), renderer.xOf(seg.to).toInt().coerceAtLeast(renderer.xOf(seg.from).toInt() + 1), p.bottom.toInt())
        return true
    }

    /** A screen reader activated virtual segment [i]: the scrub goes to its middle and the values are announced. */
    internal fun scrubToSegment(i: Int) {
        val seg = a11ySegments().getOrNull(i) ?: return
        scrubTo(seg.from + (seg.to - seg.from) / 2, true)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean = a11y.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshTheme()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(refreshA11y)
        super.onDetachedFromWindow()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        refreshTheme()
    }

    private fun refreshTheme() {
        renderer.palette = ChartPalette.from(context)
        renderer.invalidate()
        scrub.refreshColors(renderer.palette)
        layout = null
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = (DEFAULT_HEIGHT_DP * resources.displayMetrics.density).toInt()
        val wMode = MeasureSpec.getMode(widthMeasureSpec)
        val w = if (wMode == MeasureSpec.AT_MOST) MeasureSpec.getSize(widthMeasureSpec) else resolveSize(suggestedMinimumWidth, widthMeasureSpec) // wrap_content takes what the parent offers
        setMeasuredDimension(w, resolveSize(maxOf(h, suggestedMinimumHeight), heightMeasureSpec))
    }

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        super.setPadding(left, top, right, bottom)
        padChanged()
    }

    override fun setPaddingRelative(start: Int, top: Int, end: Int, bottom: Int) {
        super.setPaddingRelative(start, top, end, bottom)
        padChanged()
    }

    private fun padChanged() {
        layout = null
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layout = null
    }

    override fun onRtlPropertiesChanged(layoutDirection: Int) {
        super.onRtlPropertiesChanged(layoutDirection)
        layout = null
    }

    /** The layout of the current state, built when the state or the size changed; null without a state or a size. */
    private fun currentLayout(s: ChartState): ChartLayout? {
        if (width <= 0 || height <= 0) return null
        var l = layout
        if (l == null || layoutFor !== s) {
            l = renderer.layout(
                s, width.toFloat(), height.toFloat(), layoutDirection == LAYOUT_DIRECTION_RTL,
                paddingLeft.toFloat(), paddingTop.toFloat(), paddingRight.toFloat(), paddingBottom.toFloat()
            )
            layout = l
            layoutFor = s
        }
        return l
    }

    /** True when the renderer holds the mapping of the current state (then [ChartRenderer.xOf], [ChartRenderer.tOf] and [ChartRenderer.yOf] are what is drawn). */
    private fun ready(): Boolean {
        val s = state ?: return false
        val l = currentLayout(s) ?: return false
        if (!l.hasPlot) return false
        renderer.prepare(l, s)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val s = state ?: return
        val l = currentLayout(s) ?: return
        renderer.draw(canvas, l, s)
        if (scrubActive && l.hasPlot) {
            val sides = s.assignment.sides
            for (i in scrubItems.indices) {
                val item = scrubItems[i]
                scrubDotY[i] = renderer.yOf(sides[item.id] ?: AxisSide.DISABLED, item.v)
            }
            scrub.draw(canvas, l.plot, renderer.xOf(scrubT), scrubDotY)
        }
    }

    // ---- touch

    private fun parentDisallow(on: Boolean) {
        parent?.requestDisallowInterceptTouchEvent(on)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (state == null || !isEnabled) {
            parentDisallow(false)
            return super.onTouchEvent(e)
        }
        val action = e.actionMasked
        // the pan moves the window first, then the pinch scales it around the fingers
        if (action == MotionEvent.ACTION_MOVE && mode == MODE_MULTI && e.pointerCount >= 2) pan(e)
        scaleDetector.onTouchEvent(e)
        tapDetector.onTouchEvent(e)
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                clearScrub()
                mode = if (doubleTapped) MODE_IGNORE else MODE_PENDING
                doubleTapped = false
                downX = e.x
                downY = e.y
                parentDisallow(true) // a horizontal parent (pager) must not take the scrub; released when the swipe turns out vertical
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                clearScrub()
                mode = MODE_MULTI
                focusX = meanX(e, -1)
                parentDisallow(true)
            }
            MotionEvent.ACTION_MOVE -> when (mode) {
                MODE_PENDING -> {
                    val dx = e.x - downX
                    val dy = e.y - downY
                    when (ScrubMath.classify(dx, dy, touchSlop.toFloat())) {
                        ScrubMath.Slop.SCRUB -> {
                            mode = MODE_SCRUB
                            scrubAt(e.x)
                        }
                        ScrubMath.Slop.VERTICAL -> {
                            mode = MODE_IGNORE // a vertical swipe: the parent is free to scroll
                            parentDisallow(false)
                        }
                        ScrubMath.Slop.PENDING -> {}
                    }
                }
                MODE_SCRUB -> scrubAt(e.x)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (e.pointerCount - 1 < 2) mode = MODE_IGNORE else focusX = meanX(e, e.actionIndex)
            }
            MotionEvent.ACTION_UP -> {
                if (mode == MODE_PENDING) {
                    parentDisallow(false)
                    performClick()
                }
                endGesture()
            }
            MotionEvent.ACTION_CANCEL -> endGesture()
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private fun endGesture() {
        clearScrub()
        mode = MODE_NONE
        focusX = Float.NaN
        parentDisallow(false)
    }

    private fun meanX(e: MotionEvent, skip: Int): Float {
        var sum = 0f
        var n = 0
        for (i in 0 until e.pointerCount) {
            if (i == skip) continue
            sum += e.getX(i)
            n++
        }
        return if (n == 0) Float.NaN else sum / n
    }

    private fun pan(e: MotionEvent) {
        val s = state ?: return
        val fx = meanX(e, -1)
        val p = if (ready()) renderer.plot else null
        if (p != null && !focusX.isNaN()) applyViewport(s.viewport.panByPixels((fx - focusX).toDouble(), p.width.toDouble()))
        focusX = fx
    }

    // ---- scrub

    private fun scrubAt(x: Float) {
        if (!ready()) return
        val p = renderer.plot ?: return
        scrubTo(renderer.tOf(x.coerceIn(p.left, p.right)), false)
    }

    /** Moves the scrub to the point nearest to [t] (a new matched point gives a haptic tick); [announce] also tells a screen reader. */
    private fun scrubTo(t: Long, announce: Boolean) {
        val s = state ?: return
        val pt = ChartHit.primaryT(s.drawn, t, s.viewport.start, s.viewport.end)
        if (pt == ChartHit.NO_T) {
            clearScrub()
            return
        }
        val same = scrubActive && pt == scrubT
        if (same && !announce) return // the same point from touch: nothing moved, and the move allocates nothing
        val hit = ChartHit.hit(s.drawn, t, s.viewport.start, s.viewport.end) ?: return
        if (same) {
            // the same point again from a key or a screen reader: say it again, nothing else changes
            @Suppress("DEPRECATION")
            if (a11yEnabled()) announceForAccessibility(ChartSummary.scrub(hit.t, hit.items, s.drawn, range, texts, format))
            return
        }
        scrubActive = true
        scrubT = hit.t
        scrubItems = hit.items
        if (scrubDotY.size < hit.items.size) scrubDotY = FloatArray(hit.items.size)
        val lines = Array(hit.items.size) { i ->
            val item = hit.items[i]
            format.value(item.v, s.drawn.firstOrNull { it.id == item.id }?.unit ?: "")
        }
        val colors = IntArray(hit.items.size) { hit.items[it].id.let { id -> renderer.palette.seriesColor(id, s.colorSlots[PaletteSlots.baseId(id)]) } }
        scrub.set(format.time(hit.t, range), lines, colors)
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        @Suppress("DEPRECATION")
        if (announce && a11yEnabled()) announceForAccessibility(ChartSummary.scrub(hit.t, hit.items, s.drawn, range, texts, format))
        onScrubListener?.onScrub(hit.t, hit.items)
        invalidate()
    }

    private fun clearScrub() {
        if (!scrubActive) return
        scrubActive = false
        scrubItems = emptyList()
        onScrubListener?.onScrub(null, emptyList())
        invalidate()
    }

    // ---- keys

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (stepScrub(-1)) return true
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (stepScrub(1)) return true
            KeyEvent.KEYCODE_ESCAPE -> if (scrubActive) {
                clearScrub()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    /** Moves the scrub one point in direction [dir] (it starts in the middle of the window); false at the end of the window, so the focus can move on. */
    private fun stepScrub(dir: Int): Boolean {
        val s = state ?: return false
        if (!ready()) return false
        val vp = s.viewport
        val mid = vp.start + vp.span / 2
        val primary = s.drawn.firstOrNull { ChartHit.nearest(it.t, it.v, mid, ChartHit.lowerBound(it.t, vp.start), ChartHit.upperBound(it.t, vp.end)) >= 0 } ?: return false
        val i = if (scrubActive) ScrubMath.step(primary.t, primary.v, scrubT, dir, vp.start, vp.end)
        else ChartHit.nearest(primary.t, primary.v, mid, ChartHit.lowerBound(primary.t, vp.start), ChartHit.upperBound(primary.t, vp.end))
        if (i < 0) return false
        scrubTo(primary.t[i], true)
        return true
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        if (!gainFocus && mode == MODE_NONE) clearScrub()
    }

    private companion object {
        const val DEFAULT_HEIGHT_DP = 200
        const val A11Y_DEBOUNCE_MS = 500L
        const val MODE_NONE = 0
        const val MODE_PENDING = 1
        const val MODE_SCRUB = 2
        const val MODE_MULTI = 3
        const val MODE_IGNORE = 4
    }
}
