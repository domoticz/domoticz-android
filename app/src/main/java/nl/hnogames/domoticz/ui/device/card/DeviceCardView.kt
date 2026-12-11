package nl.hnogames.domoticz.ui.device.card

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceColors
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.Level
import nl.hnogames.domoticz.ui.device.card.controls.ControlBinders
import nl.hnogames.domoticz.ui.device.resolve
import nl.hnogames.domoticz.ui.device.spark.SparkBackground
import nl.hnogames.domoticz.ui.device.spark.SparklineView
import nl.hnogames.domoticz.utils.DeviceIconBinder
import nl.hnogames.domoticz.utils.UsefulBits

/**
 * A device as a card. The layout's root is this view and it finds its children in [onFinishInflate]. All decisions
 * come from [DeviceCardState]; this class only applies them. Only [Density.ROW] is implemented.
 */
class DeviceCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.materialCardViewStyle
) : MaterialCardView(context, attrs, defStyleAttr) {

    val density: Density

    private lateinit var fillView: LevelFillView
    private lateinit var content: ConstraintLayout
    private lateinit var snapshotView: ImageView
    private lateinit var iconCell: FrameLayout
    private lateinit var icon: ImageView
    private lateinit var nameView: TextView
    private lateinit var statusView: TextView
    private lateinit var sparkView: SparklineView
    private var metaView: TextView? = null
    private lateinit var badgeLock: View
    private var badgeStar: View? = null
    private lateinit var badgeBattery: View

    // the row has controls and an overflow button, the tile has neither (it has a value and an offline badge instead)
    private var controlsView: LinearLayout? = null
    private var overflowButton: View? = null
    private var valueView: TextView? = null
    private var badgeOffline: View? = null
    private lateinit var cellBackground: MaterialShapeDrawable

    private var controlKinds: List<Any> = emptyList()
    private var controlViews: List<View> = emptyList()

    private var inlineSet: ConstraintSet? = null
    private var belowSet: ConstraintSet? = null
    private var inlineMode = true

    private val tracker = FillDragTracker(ViewConfiguration.get(context).scaledTouchSlop.toFloat())
    private var dragging = false
    /** The long press of the current touch has fired; the level drag is not claimed after it. */
    private var longPressFired = false
    private var releasedToParent = false
    private var shownFraction = 0f

    /** A level set with the keys or accessibility actions that is not sent yet. */
    private var pendingRaw: Int? = null
    private val handler = Handler(Looper.getMainLooper())
    private val debouncer = SendDebouncer(
        clock = { SystemClock.uptimeMillis() },
        scheduler = object : DebounceScheduler {
            override fun schedule(delayMs: Long, task: Runnable) {
                handler.postDelayed(task, delayMs)
            }

            override fun cancel(task: Runnable) {
                handler.removeCallbacks(task)
            }
        }
    ) { raw ->
        pendingRaw = null
        // fire-time model is the card's own: bind() flushes before it swaps in a model with another key, and a
        // detach flushes too, so a pending level is never sent for a different device
        model?.let { m -> callbacks?.onLevel(m, raw) }
    }

    private val sliderDelegate = object : AccessibilityDelegateCompat() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            val level = model?.level ?: return
            info.className = "android.widget.SeekBar"
            info.rangeInfo = AccessibilityNodeInfoCompat.RangeInfoCompat.obtain(
                AccessibilityNodeInfoCompat.RangeInfoCompat.RANGE_TYPE_INT, 0f, level.max.toFloat(), currentRaw().toFloat()
            )
            info.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_SCROLL_FORWARD)
            info.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_SCROLL_BACKWARD)
            info.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_SET_PROGRESS)
        }

        override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
            val level = model?.level ?: return super.performAccessibilityAction(host, action, args)
            return when (action) {
                AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD -> { stepLevel(1); true }
                AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD -> { stepLevel(-1); true }
                AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_SET_PROGRESS.id -> {
                    val value = args?.getFloat(AccessibilityNodeInfoCompat.ACTION_ARGUMENT_PROGRESS_VALUE, Float.NaN) ?: Float.NaN
                    if (value.isNaN()) false else { submitLevel(Math.round(value).coerceIn(0, level.max)); true }
                }
                else -> super.performAccessibilityAction(host, action, args)
            }
        }
    }

    private var model: DeviceUiModel? = null
    private var state: DeviceCardState? = null
    private var callbacks: DeviceCardCallbacks? = null

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.DeviceCardView, defStyleAttr, 0)
        density = if (a.getInt(R.styleable.DeviceCardView_dzDensity, 0) == 1) Density.TILE else Density.ROW
        a.recycle()
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        fillView = findViewById(R.id.dz_fill)
        content = findViewById(R.id.dz_content)
        snapshotView = findViewById(R.id.dz_snapshot)
        iconCell = findViewById(R.id.dz_icon_cell)
        icon = findViewById(R.id.dz_icon)
        nameView = findViewById(R.id.dz_name)
        statusView = findViewById(R.id.dz_status)
        sparkView = findViewById(R.id.dz_spark)
        if (density == Density.TILE) {
            // a tile shows the chart as its background; the card speaks for it
            sparkView.setBackgroundMode(true)
            sparkView.onTrendChanged = { if (!binding) applyDescription() }
        }
        metaView = findViewById(R.id.dz_meta)
        badgeLock = findViewById(R.id.dz_badge_lock)
        badgeStar = findViewById(R.id.dz_badge_star)
        badgeBattery = findViewById(R.id.dz_badge_battery)
        controlsView = findViewById(R.id.dz_controls)
        overflowButton = findViewById(R.id.dz_overflow)
        valueView = findViewById(R.id.dz_value)
        badgeOffline = findViewById(R.id.dz_badge_offline)

        cellBackground = MaterialShapeDrawable(
            ShapeAppearanceModel.builder(context, R.style.ShapeAppearance_Dz_IconCell, 0).build()
        )
        iconCell.background = cellBackground

        setOnClickListener { model?.let { m -> callbacks?.onBody(m) } }
        if (density == Density.TILE) return
        inlineSet = ConstraintSet().apply { clone(content) }
        belowSet = ConstraintSet().apply {
            clone(content)
            val controls = R.id.dz_controls
            val text = R.id.dz_text
            clear(controls, ConstraintSet.START)
            clear(controls, ConstraintSet.END)
            clear(controls, ConstraintSet.TOP)
            clear(controls, ConstraintSet.BOTTOM)
            connect(controls, ConstraintSet.START, text, ConstraintSet.START)
            connect(controls, ConstraintSet.TOP, text, ConstraintSet.BOTTOM, dp(SPACE_S_DP))
            connect(controls, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
            // the text column no longer ends at the controls and no longer closes the row
            clear(text, ConstraintSet.END)
            clear(text, ConstraintSet.BOTTOM)
            connect(text, ConstraintSet.END, R.id.dz_overflow, ConstraintSet.START, dp(SPACE_S_DP))
        }
        overflowButton?.setOnClickListener { v -> model?.let { m -> callbacks?.onOverflow(m, v) } }
    }

    /**
     * The image view of the camera snapshot. Visible only while the bound model has a [DeviceUiModel.cameraIdx]; the
     * owner loads the picture into it and cancels that load when the card is recycled.
     */
    val snapshot: ImageView get() = snapshotView

    /** The sparkline (under the status in a row, the background of a tile); visible only while the bound model has a [DeviceUiModel.spark]. The owner fills it. */
    val spark: SparklineView get() = sparkView

    /** Shows [model]. Re-binding the same [DeviceKey] animates the level fill, a different key jumps. */
    fun bind(model: DeviceUiModel, cb: DeviceCardCallbacks, dragEnabled: Boolean) {
        val prevKey: DeviceKey? = this.model?.key
        val prevCamera: Int? = this.model?.cameraIdx
        // a level that was stepped but not sent yet belongs to the card it was set on
        if (prevKey != null && prevKey != model.key) {
            debouncer.flush()
            dragging = false
            tracker.cancel()
        }
        val s = DeviceCardState.from(model, density, dragEnabled)
        this.model = model
        this.state = s
        this.callbacks = cb

        if (density == Density.TILE) {
            bindTile(model, s, prevKey, prevCamera)
            return
        }
        nameView.text = model.name
        statusView.text = model.status.resolve(context)
        bindMeta(s)
        iconCell.visibility = View.VISIBLE
        overflowButton?.visibility = View.VISIBLE
        badgeLock.visibility = visible(s.showLock)
        badgeStar?.visibility = visible(s.showFavorite)
        badgeBattery.visibility = visible(s.showLowBattery)
        bindIcon(model, s)
        bindSpark(model, prevKey)
        // another device on a recycled card must not show the picture of the previous one while its own loads
        if (prevKey != model.key || prevCamera != model.cameraIdx) snapshotView.setImageDrawable(null)
        bindSnapshot(model)
        bindControls(model)
        bindFill(model, s, prevKey)
        bindInteraction(model, s)
        ViewCompat.setAccessibilityDelegate(this, if (model.level != null) sliderDelegate else null)
        requestLayout()
    }

    /** Empties the card, for a row that has no model: no text, badges, controls or clicks, so no stale content stays. */
    fun clear() {
        debouncer.flush()
        dragging = false
        tracker.cancel()
        ViewCompat.setAccessibilityDelegate(this, null)
        model = null
        state = null
        callbacks = null
        nameView.text = ""
        statusView.text = ""
        metaView?.visibility = View.GONE
        badgeLock.visibility = View.GONE
        badgeStar?.visibility = View.GONE
        badgeBattery.visibility = View.GONE
        badgeOffline?.visibility = View.GONE
        valueView?.visibility = View.GONE
        controlsView?.visibility = View.GONE
        controlsView?.removeAllViews()
        clearCustomActions()
        controlKinds = emptyList()
        controlViews = emptyList()
        fillView.visibility = View.GONE
        fillView.setFraction(0f, false)
        // the listener first: setting one makes the view long-clickable again
        setOnLongClickListener(null)
        isLongClickable = false
        isClickable = false
        icon.setImageDrawable(null)
        snapshotView.setImageDrawable(null)
        snapshotView.visibility = View.GONE
        snapshotView.setOnClickListener(null)
        snapshotView.isClickable = false
        sparkView.visibility = View.GONE
        sparkView.boundKey = null
        resetSeries()
        cellBackground.fillColor = ColorStateList.valueOf(Color.TRANSPARENT)
        iconCell.visibility = View.GONE
        overflowButton?.visibility = View.GONE
        if (density == Density.TILE) {
            strokeWidth = 0
            icon.alpha = 1f
        }
        baseDescription = null
        contentDescription = null
        ViewCompat.setStateDescription(this, null)
        setActionLabel(AccessibilityActionCompat.ACTION_CLICK, null)
        setActionLabel(AccessibilityActionCompat.ACTION_LONG_CLICK, null)
    }

    /** Sets the level fill directly (also used by the drag gesture of a later step). Gone when the card has no level. */
    fun setFillFraction(f: Float, animate: Boolean) {
        shownFraction = f
        fillView.setFraction(f, animate)
    }

    /**
     * The body of a card with a level can be dragged sideways to set it. Controls on the card take their own touches,
     * so this only sees the body. A claimed drag cancels the press and the long press, keeps the parent from
     * intercepting, and swallows the click; lifting the finger reports the level, a cancel reverts the fill.
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val m = model
        val level = m?.level
        if (m == null || level == null) return super.onTouchEvent(event)
        // in sort mode a hold starts the reorder drag of the touch helper, so a tile does not also set its level
        if (density == Density.TILE && state?.longPressEnabled == false) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                longPressFired = false
                tracker.down(event.x, event.y, shownFraction, width.toFloat(), layoutDirection == LAYOUT_DIRECTION_RTL)
                super.onTouchEvent(event)
                // keep scrolling parents (list, swipe refresh, pager) from taking the gesture until it is decided
                parent?.requestDisallowInterceptTouchEvent(true)
                releasedToParent = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                // the long press already opened the menu: the finger does not set a level any more
                if (longPressFired && !dragging) return super.onTouchEvent(event)
                val move = tracker.move(event.x, event.y)
                if (move.phase == FillDragTracker.Phase.REJECTED && !releasedToParent) {
                    // a scroll: the parents may intercept again from the next move on
                    releasedToParent = true
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
                if (move.claimed) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    cancelLongPress()
                    isPressed = false
                    // let the view drop its tap and long-press state, then it never sees the UP: no click
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.onTouchEvent(cancel)
                    cancel.recycle()
                }
                if (dragging) {
                    setFillFraction(move.fraction, false)
                    if (move.tick) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    dragging = false
                    val raw = tracker.up(level.max)
                    if (raw != null) {
                        debouncer.cancel()
                        pendingRaw = null
                        callbacks?.onLevel(m, raw)
                    } else {
                        // nothing to send: do not leave the dragged value shown
                        restoreFill(level)
                    }
                    return true
                }
                tracker.cancel()
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    tracker.cancel()
                    restoreFill(level)
                    return true
                }
                tracker.cancel()
            }
        }
        return super.onTouchEvent(event)
    }

    /**
     * D-pad left/right steps the level only while accessibility services are on (the card then acts as a slider, see
     * [sliderDelegate]). Otherwise the keys are not consumed so horizontal focus can move between the cards of a grid;
     * the trade-off is that a keyboard-only user without an accessibility service cannot step the level, but can still
     * drag or use the controls.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (model?.level != null && isSliderFocusMode() && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
            stepLevel(FillDragTracker.stepDirection(keyCode == KeyEvent.KEYCODE_DPAD_RIGHT, rtl))
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun isSliderFocusMode(): Boolean =
        (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isEnabled == true

    override fun onDetachedFromWindow() {
        if (dragging) {
            // a recycled card must not keep the dragged value shown: back to the pending or bound level
            dragging = false
            model?.level?.let { restoreFill(it, animate = false) }
        }
        dragging = false
        tracker.cancel()
        // the user's last step is not lost when the card scrolls away within the idle time
        debouncer.flush()
        super.onDetachedFromWindow()
    }

    /** Shows the pending level, or else the bound one, after a drag that sends nothing. */
    private fun restoreFill(level: Level, animate: Boolean = true) {
        val pending = pendingRaw
        val fraction = if (pending != null) LevelFillMath.clamp(pending.toFloat() / level.max) else state?.fillFraction ?: 0f
        setFillFraction(fraction, animate)
    }

    private fun currentRaw(): Int = pendingRaw ?: model?.level?.raw ?: 0

    private fun stepLevel(direction: Int) {
        val level = model?.level ?: return
        submitLevel(FillDragTracker.stepped(currentRaw(), direction, level.max))
    }

    /** Shows [raw] now and sends it once the user has stopped stepping. */
    private fun submitLevel(raw: Int) {
        val level = model?.level ?: return
        pendingRaw = raw
        setFillFraction(LevelFillMath.clamp(raw.toFloat() / level.max), true)
        ViewCompat.setStateDescription(this, context.getString(R.string.percent_state, LevelFillMath.percent(raw, level.max)))
        debouncer.submit(raw)
    }

    /** The snapshot area is shown, and tappable, only for a model with a camera; clear() takes the listener off again. */
    private fun bindSnapshot(model: DeviceUiModel) {
        if (model.cameraIdx != null) {
            snapshotView.visibility = View.VISIBLE
            snapshotView.contentDescription = context.getString(R.string.device_camera_snapshot_of, model.name)
            ViewCompat.replaceAccessibilityAction(
                snapshotView,
                AccessibilityActionCompat.ACTION_CLICK,
                context.getString(R.string.device_camera_open_full_screen),
                null,
            )
            snapshotView.setOnClickListener { this.model?.let { m -> callbacks?.onSnapshot(m) } }
        } else {
            snapshotView.visibility = View.GONE
            snapshotView.setOnClickListener(null)
            snapshotView.isClickable = false
            snapshotView.setImageDrawable(null)
        }
    }

    private fun bindMeta(s: DeviceCardState) {
        val meta = metaView ?: return
        val millis = s.metaMillis
        if (millis == null) {
            meta.visibility = View.GONE
        } else {
            meta.text = context.getString(R.string.last_update) + ": " + UsefulBits.getFormattedDate(context, millis)
            meta.visibility = View.VISIBLE
        }
    }

    private fun bindIcon(model: DeviceUiModel, s: DeviceCardState) {
        val surface = attrColor(com.google.android.material.R.attr.colorSurfaceContainerHighest)
        val cell: Int
        val glyph: Int
        when (s.cellRole) {
            CellRole.OFF -> {
                cell = surface
                glyph = attrColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
            }
            CellRole.ON_HUE -> {
                val pair = DeviceColors.of(context, model.category.hue)
                cell = pair.container
                glyph = pair.onContainer
            }
            CellRole.STATELESS -> {
                cell = surface
                glyph = attrColor(androidx.appcompat.R.attr.colorPrimary)
            }
        }
        cellBackground.fillColor = ColorStateList.valueOf(cell)
        DeviceIconBinder.bind(icon, model.icon, s.iconFilled, glyph)
        sparkView.setSparkColor(glyph)
    }

    /** The sparkline is shown for a model with a graph; its data comes from the owner, which resets it for another device. */
    private fun bindSpark(model: DeviceUiModel, prevKey: DeviceKey?) {
        if (model.spark == null) {
            sparkView.visibility = View.GONE
            sparkView.boundKey = null
            resetSeries()
            return
        }
        if (prevKey != model.key && sparkView.boundKey != model.spark) {
            sparkView.boundKey = null
            resetSeries()
        }
        sparkView.visibility = View.VISIBLE
    }

    private fun bindFill(model: DeviceUiModel, s: DeviceCardState, prevKey: DeviceKey?) {
        val source = s.fillSource
        if (source == null) {
            fillView.visibility = View.GONE
            setFillFraction(0f, false)
            return
        }
        fillView.visibility = View.VISIBLE
        fillView.setFillColor(
            when (source) {
                is FillSource.Hue -> DeviceColors.of(context, source.hue).container
                is FillSource.Lamp -> DeviceColors.forRgb(context, source.argb).container
            }
        )
        if (dragging) return // the finger decides until it lifts
        val animate = LevelFillMath.shouldAnimate(prevKey, model.key, ValueAnimator.areAnimatorsEnabled())
        val pending = pendingRaw
        val level = model.level
        setFillFraction(if (pending != null && level != null) pending.toFloat() / level.max else s.fillFraction, animate)
    }

    /**
     * One view per rendered control, made by its [ControlBinder] and kept while the control types stay the same
     * (a recycled card of the same kind only re-binds). A control without a binder renders nothing.
     */
    private fun bindControls(model: DeviceUiModel) {
        val host = controlsView ?: return
        val rendered = model.controls.filter { ControlBinders.forControl(it) != null }
        val kinds = rendered.map { ControlBinders.kindOf(it) }
        if (kinds != controlKinds) {
            host.removeAllViews()
            controlViews = rendered.map { c -> ControlBinders.forControl(c)!!.create(host).also { host.addView(it) } }
            controlKinds = kinds
        }
        rendered.forEachIndexed { i, c -> ControlBinders.forControl(c)!!.bind(controlViews[i], c, model, sendControl) }
        host.visibility = visible(rendered.isNotEmpty())
    }

    private val sendControl: (DeviceControl, Int) -> Unit = { control, arg ->
        model?.let { m -> callbacks?.onControl(m, control, arg) }
    }

    private fun bindInteraction(model: DeviceUiModel, s: DeviceCardState, spoken: String = model.status.resolve(context).toString()) {
        isClickable = s.clickable
        if (s.longPressEnabled) {
            setOnLongClickListener {
                longPressFired = true
                callbacks?.onLongPress(model)
                true
            }
        } else {
            // while dragging is on the card must not consume the long press
            setOnLongClickListener(null)
            isLongClickable = false
        }

        var description = model.name + ", " + spoken
        if (s.isProtected) description += ", " + context.getString(R.string.device_protected)
        if (s.showFavorite) description += ", " + context.getString(R.string.favorite)
        if (s.showLowBattery) description += ", " + context.getString(R.string.low_battery)
        baseDescription = description
        applyDescription()
        ViewCompat.setStateDescription(
            this,
            when (val t = s.stateText) {
                is StateText.OnOff -> context.getString(if (t.on) R.string.button_state_on else R.string.button_state_off)
                is StateText.Percent -> context.getString(R.string.percent_state, t.value)
                null -> null
            }
        )
        setActionLabel(
            AccessibilityActionCompat.ACTION_CLICK,
            when (s.clickLabel) {
                ClickLabel.ACTIVATE -> context.getString(R.string.activate)
                ClickLabel.DETAILS -> context.getString(R.string.details)
                ClickLabel.NONE -> null
            }
        )
        setActionLabel(
            AccessibilityActionCompat.ACTION_LONG_CLICK,
            if (s.longPressEnabled) context.getString(R.string.more_options) else null
        )
    }

    /** The description of the card; a tile with a sparkline appends the trend text of its background chart. */
    private var baseDescription: CharSequence? = null

    /** A bind or clear is running: it sets the description itself, so a trend change it causes does not. */
    private var binding = false

    private fun resetSeries() {
        binding = true
        try {
            sparkView.setSeries(null)
        } finally {
            binding = false
        }
    }

    private fun applyDescription() {
        val trend = if (density == Density.TILE && sparkView.visibility == View.VISIBLE) sparkView.trendDescription else null
        contentDescription = SparkBackground.describe(baseDescription, trend)
    }

    private fun setActionLabel(action: AccessibilityActionCompat, label: CharSequence?) {
        // a null label and command removes the replacement again
        ViewCompat.replaceAccessibilityAction(this, action, label, null)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (density == Density.ROW) applyLayoutMode(wantsInline(widthMeasureSpec))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun wantsInline(widthMeasureSpec: Int): Boolean {
        val s = state ?: return true
        val placement = CardLayoutMath.placement(s.controls.filter { ControlBinders.forControl(it) != null })
        if (placement == CardLayoutMath.Placement.NONE) return false // the text column runs to the overflow button
        if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) return true
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val available = width - content.paddingLeft - content.paddingRight
        val controlsView = controlsView ?: return true
        controlsView.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        return CardLayoutMath.wantsInline(
            placement = placement,
            cardWidthPx = width,
            phoneMaxWidthPx = dp(CardLayoutMath.PHONE_MAX_WIDTH_DP),
            availablePx = available,
            cellPlusGapPx = resources.getDimensionPixelSize(R.dimen.device_icon_cell) + resources.getDimensionPixelSize(R.dimen.dz_space_l),
            controlsPx = controlsView.measuredWidth + resources.getDimensionPixelSize(R.dimen.dz_space_s),
            overflowPx = resources.getDimensionPixelSize(R.dimen.device_touch_target),
            minNamePx = resources.getDimensionPixelSize(R.dimen.device_min_name_width)
        )
    }

    /** Swaps between the two cached constraint sets, only when the answer changes. */
    private fun applyLayoutMode(inline: Boolean) {
        if (inline == inlineMode) return
        val set = (if (inline) inlineSet else belowSet) ?: return
        // ConstraintSet.applyTo restores the visibility it saw at clone time, so hand it the current one
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            if (child.id != View.NO_ID) set.setVisibility(child.id, child.visibility)
        }
        set.applyTo(content)
        inlineMode = inline
    }

    // region tile

    private var customActionIds: List<Int> = emptyList()

    private fun clearCustomActions() {
        customActionIds.forEach { ViewCompat.removeAccessibilityAction(this, it) }
        customActionIds = emptyList()
    }

    /**
     * TalkBack gets Details as an action of its own unless the tap already is Details (a tap may toggle). More options is added only when there
     * is no long-click action (sort mode), which otherwise opens the menu.
     */
    private fun bindCustomActions(s: DeviceCardState) {
        clearCustomActions()
        val ids = ArrayList<Int>(2)
        if (s.clickLabel != ClickLabel.DETAILS)
            ids += ViewCompat.addAccessibilityAction(this, context.getString(R.string.details)) { _, _ ->
                model?.let { callbacks?.onDetails(it) }
                true
            }
        if (!s.longPressEnabled)
            ids += ViewCompat.addAccessibilityAction(this, context.getString(R.string.more_options)) { _, _ ->
                model?.let { callbacks?.onMenu(it) }
                true
            }
        customActionIds = ids
    }

    /** A tile: icon, name and a one-line status, sensors with the value large; no controls, overflow button or meta line. */
    private fun bindTile(model: DeviceUiModel, s: DeviceCardState, prevKey: DeviceKey?, prevCamera: Int?) {
        val tile = TileContent.of(model)
        val offline = tile.role == TileRole.OFFLINE
        val status = tile.status.resolve(context).toString()
        val value = tile.value?.resolve(context)?.toString().orEmpty()
        nameView.text = model.name
        statusView.maxLines = tile.statusMaxLines
        statusView.text = status
        statusView.visibility = visible(status.isNotEmpty())
        valueView?.let {
            it.text = value
            it.visibility = visible(value.isNotEmpty())
        }
        iconCell.visibility = View.VISIBLE
        badgeLock.visibility = visible(s.showLock)
        badgeBattery.visibility = visible(s.showLowBattery)
        badgeOffline?.visibility = visible(offline)
        bindSpark(model, prevKey)
        if (prevKey != model.key || prevCamera != model.cameraIdx) snapshotView.setImageDrawable(null)
        bindSnapshot(model)
        bindTileColors(model, s, tile)
        bindFill(model, s, prevKey)
        if (offline) {
            fillView.visibility = View.GONE
            setFillFraction(0f, false)
        }
        bindInteraction(model, s, listOf(value, status).filter { it.isNotEmpty() }.joinToString(", "))
        bindCustomActions(s)
        ViewCompat.setAccessibilityDelegate(this, if (model.level != null) sliderDelegate else null)
        requestLayout()
    }

    /** The colours of the roles of [TileRole]; every colour comes from the theme of the card. */
    private fun bindTileColors(model: DeviceUiModel, s: DeviceCardState, tile: TileContent) {
        val surface = themeColor(com.google.android.material.R.attr.colorSurfaceContainerHigh, Color.LTGRAY)
        val onSurface = themeColor(com.google.android.material.R.attr.colorOnSurface, Color.BLACK)
        val onSurfaceVariant = themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY)
        val error = themeColor(androidx.appcompat.R.attr.colorError, Color.RED)
        val background: Int
        val glyph: Int
        var name = onSurface
        var secondary = onSurfaceVariant
        when (tile.role) {
            TileRole.OFF -> {
                background = surface
                glyph = onSurfaceVariant
            }
            TileRole.ON_HUE -> {
                val pair = DeviceColors.of(context, model.category.hue)
                background = pair.container
                glyph = pair.onContainer
                name = pair.onContainer
                secondary = pair.onContainer
            }
            TileRole.ON_LEVEL -> {
                background = surface
                glyph = when (val source = s.fillSource) {
                    is FillSource.Lamp -> DeviceColors.forRgb(context, source.argb).onContainer
                    is FillSource.Hue -> DeviceColors.of(context, source.hue).onContainer
                    null -> onSurfaceVariant
                }
            }
            TileRole.STATELESS -> {
                background = surface
                glyph = themeColor(androidx.appcompat.R.attr.colorPrimary, onSurface)
            }
            TileRole.OFFLINE -> {
                background = surface
                glyph = onSurfaceVariant
                secondary = error
            }
        }
        setCardBackgroundColor(background)
        val offline = tile.role == TileRole.OFFLINE
        strokeWidth = if (offline) dp(1) else 0
        if (offline) strokeColor = themeColor(com.google.android.material.R.attr.colorOutlineVariant, onSurfaceVariant)
        cellBackground.fillColor = ColorStateList.valueOf(Color.TRANSPARENT)
        DeviceIconBinder.bind(icon, model.icon, s.iconFilled, glyph)
        sparkView.setSparkColor(glyph)
        icon.alpha = if (offline) OFFLINE_ALPHA else 1f
        nameView.setTextColor(name)
        valueView?.setTextColor(name)
        statusView.setTextColor(secondary)
    }

    @ColorInt
    private fun themeColor(@AttrRes attr: Int, @ColorInt fallback: Int): Int = MaterialColors.getColor(this, attr, fallback)

    // endregion

    private fun visible(show: Boolean) = if (show) View.VISIBLE else View.GONE

    @ColorInt
    private fun attrColor(@AttrRes attr: Int): Int = MaterialColors.getColor(this, attr)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val SPACE_S_DP = 8
        const val OFFLINE_ALPHA = 0.38f
    }
}
