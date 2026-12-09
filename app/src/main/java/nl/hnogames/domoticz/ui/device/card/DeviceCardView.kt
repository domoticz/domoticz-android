package nl.hnogames.domoticz.ui.device.card

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceColors
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.resolve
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
    private lateinit var iconCell: FrameLayout
    private lateinit var icon: ImageView
    private lateinit var nameView: TextView
    private lateinit var statusView: TextView
    private lateinit var metaView: TextView
    private lateinit var badgeLock: View
    private lateinit var badgeStar: View
    private lateinit var badgeBattery: View
    private lateinit var controlsView: LinearLayout
    private lateinit var overflowButton: View
    private lateinit var cellBackground: MaterialShapeDrawable

    private var activateButton: MaterialButton? = null
    private var onOffGroup: MaterialButtonToggleGroup? = null

    private var inlineSet: ConstraintSet? = null
    private var belowSet: ConstraintSet? = null
    private var inlineMode = true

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
        iconCell = findViewById(R.id.dz_icon_cell)
        icon = findViewById(R.id.dz_icon)
        nameView = findViewById(R.id.dz_name)
        statusView = findViewById(R.id.dz_status)
        metaView = findViewById(R.id.dz_meta)
        badgeLock = findViewById(R.id.dz_badge_lock)
        badgeStar = findViewById(R.id.dz_badge_star)
        badgeBattery = findViewById(R.id.dz_badge_battery)
        controlsView = findViewById(R.id.dz_controls)
        overflowButton = findViewById(R.id.dz_overflow)

        cellBackground = MaterialShapeDrawable(
            ShapeAppearanceModel.builder(context, R.style.ShapeAppearance_Dz_IconCell, 0).build()
        )
        iconCell.background = cellBackground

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
        overflowButton.setOnClickListener { v -> model?.let { m -> callbacks?.onOverflow(m, v) } }
        setOnClickListener { model?.let { m -> callbacks?.onBody(m) } }
    }

    /** Shows [model]. Re-binding the same [DeviceKey] animates the level fill, a different key jumps. */
    fun bind(model: DeviceUiModel, cb: DeviceCardCallbacks, dragEnabled: Boolean) {
        val prevKey: DeviceKey? = this.model?.key
        val s = DeviceCardState.from(model, density, dragEnabled)
        this.model = model
        this.state = s
        this.callbacks = cb

        nameView.text = model.name
        statusView.text = model.status.resolve(context)
        bindMeta(s)
        iconCell.visibility = View.VISIBLE
        overflowButton.visibility = View.VISIBLE
        badgeLock.visibility = visible(s.showLock)
        badgeStar.visibility = visible(s.showFavorite)
        badgeBattery.visibility = visible(s.showLowBattery)
        bindIcon(model, s)
        bindControls(s)
        bindFill(model, s, prevKey)
        bindInteraction(model, s)
        requestLayout()
    }

    /** Empties the card, for a row that has no model: no text, badges, controls or clicks, so no stale content stays. */
    fun clear() {
        model = null
        state = null
        callbacks = null
        nameView.text = ""
        statusView.text = ""
        metaView.visibility = View.GONE
        badgeLock.visibility = View.GONE
        badgeStar.visibility = View.GONE
        badgeBattery.visibility = View.GONE
        controlsView.visibility = View.GONE
        fillView.visibility = View.GONE
        fillView.setFraction(0f, false)
        // the listener first: setting one makes the view long-clickable again
        setOnLongClickListener(null)
        isLongClickable = false
        isClickable = false
        icon.setImageDrawable(null)
        cellBackground.fillColor = ColorStateList.valueOf(Color.TRANSPARENT)
        iconCell.visibility = View.GONE
        overflowButton.visibility = View.GONE
        contentDescription = null
        ViewCompat.setStateDescription(this, null)
        setActionLabel(AccessibilityActionCompat.ACTION_CLICK, null)
        setActionLabel(AccessibilityActionCompat.ACTION_LONG_CLICK, null)
    }

    /** Sets the level fill directly (also used by the drag gesture of a later step). Gone when the card has no level. */
    fun setFillFraction(f: Float, animate: Boolean) {
        fillView.setFraction(f, animate)
    }

    private fun bindMeta(s: DeviceCardState) {
        val millis = s.metaMillis
        if (millis == null) {
            metaView.visibility = View.GONE
        } else {
            metaView.text = context.getString(R.string.last_update) + ": " + UsefulBits.getFormattedDate(context, millis)
            metaView.visibility = View.VISIBLE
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
    }

    private fun bindFill(model: DeviceUiModel, s: DeviceCardState, prevKey: DeviceKey?) {
        val source = s.fillSource
        if (source == null) {
            fillView.visibility = View.GONE
            fillView.setFraction(0f, false)
            return
        }
        fillView.visibility = View.VISIBLE
        fillView.setFillColor(
            when (source) {
                is FillSource.Hue -> DeviceColors.of(context, source.hue).container
                is FillSource.Lamp -> DeviceColors.forRgb(context, source.argb).container
            }
        )
        val animate = LevelFillMath.shouldAnimate(prevKey, model.key, ValueAnimator.areAnimatorsEnabled())
        setFillFraction(s.fillFraction, animate)
    }

    private fun bindControls(s: DeviceCardState) {
        val inflater = LayoutInflater.from(context)
        if (s.hasActivate && activateButton == null) {
            activateButton = (inflater.inflate(R.layout.item_device_control_activate, controlsView, false) as MaterialButton).also {
                controlsView.addView(it)
                it.setOnClickListener { _ -> send(DeviceControl.Activate, DeviceCardCallbacks.ARG_ON) }
            }
        }
        if (s.hasOnOff && onOffGroup == null) {
            onOffGroup = (inflater.inflate(R.layout.item_device_control_onoff, controlsView, false) as MaterialButtonToggleGroup).also { g ->
                controlsView.addView(g)
                g.findViewById<View>(R.id.dz_btn_on).setOnClickListener { send(DeviceControl.OnOff, DeviceCardCallbacks.ARG_ON) }
                g.findViewById<View>(R.id.dz_btn_off).setOnClickListener { send(DeviceControl.OnOff, DeviceCardCallbacks.ARG_OFF) }
            }
        }
        activateButton?.visibility = visible(s.hasActivate)
        onOffGroup?.visibility = visible(s.hasOnOff)
        controlsView.visibility = visible(s.hasActivate || s.hasOnOff)
        if (s.hasOnOff) applyOnOff(s)
    }

    /** The buttons toggle themselves on a tap, so the bound state is applied again after the callback. */
    private fun send(control: DeviceControl, arg: Int) {
        val m = model ?: return
        callbacks?.onControl(m, control, arg)
        state?.let { if (it.hasOnOff) applyOnOff(it) }
    }

    private fun applyOnOff(s: DeviceCardState) {
        val group = onOffGroup ?: return
        // no checked listener is registered on the group, so this cannot send anything
        when (s.onOffSelection) {
            OnOffSelection.ON -> group.check(R.id.dz_btn_on)
            OnOffSelection.OFF -> group.check(R.id.dz_btn_off)
            OnOffSelection.NEITHER -> group.clearChecked()
        }
    }

    private fun bindInteraction(model: DeviceUiModel, s: DeviceCardState) {
        isClickable = s.clickable
        if (s.longPressEnabled) {
            setOnLongClickListener { callbacks?.onLongPress(model); true }
        } else {
            // while dragging is on the card must not consume the long press
            setOnLongClickListener(null)
            isLongClickable = false
        }

        var description = model.name + ", " + model.status.resolve(context)
        if (s.isProtected) description += ", " + context.getString(R.string.device_protected)
        if (s.showFavorite) description += ", " + context.getString(R.string.favorite)
        if (s.showLowBattery) description += ", " + context.getString(R.string.low_battery)
        contentDescription = description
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
            if (s.longPressEnabled) context.getString(R.string.details) else null
        )
    }

    private fun setActionLabel(action: AccessibilityActionCompat, label: CharSequence?) {
        // a null label and command removes the replacement again
        ViewCompat.replaceAccessibilityAction(this, action, label, null)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        applyLayoutMode(wantsInline(widthMeasureSpec))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun wantsInline(widthMeasureSpec: Int): Boolean {
        val s = state ?: return true
        if (!(s.hasActivate || s.hasOnOff)) return false // no controls: the text column runs to the overflow button
        if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) return true
        val available = MeasureSpec.getSize(widthMeasureSpec) - content.paddingLeft - content.paddingRight
        controlsView.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        return CardLayoutMath.controlsInline(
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

    private fun visible(show: Boolean) = if (show) View.VISIBLE else View.GONE

    @ColorInt
    private fun attrColor(@AttrRes attr: Int): Int = MaterialColors.getColor(this, attr)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val SPACE_S_DP = 8
    }
}
