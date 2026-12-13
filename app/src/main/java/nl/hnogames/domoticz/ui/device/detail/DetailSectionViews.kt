package nl.hnogames.domoticz.ui.device.detail

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.widget.ImageViewCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import com.squareup.picasso.Callback
import com.squareup.picasso.MemoryPolicy
import com.squareup.picasso.NetworkPolicy
import com.squareup.picasso.Picasso
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.DeviceColors
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.CellRole
import nl.hnogames.domoticz.ui.device.card.Density
import nl.hnogames.domoticz.ui.device.card.DeviceCardState
import nl.hnogames.domoticz.ui.device.card.DeviceMenu
import nl.hnogames.domoticz.ui.device.card.DeviceMenuItem
import nl.hnogames.domoticz.ui.device.card.controls.ControlBinders
import nl.hnogames.domoticz.ui.device.color.ColorChipRow
import nl.hnogames.domoticz.ui.device.color.ColorNames
import nl.hnogames.domoticz.ui.device.color.ColorPresets
import nl.hnogames.domoticz.ui.device.color.ColorValue
import nl.hnogames.domoticz.ui.device.color.RecentColorStore
import nl.hnogames.domoticz.ui.device.card.controls.SwitchBinder
import nl.hnogames.domoticz.ui.device.resolve
import nl.hnogames.domoticz.utils.CameraUtil
import nl.hnogames.domoticz.utils.DeviceIconBinder
import nl.hnogames.domoticz.utils.PicassoUtil
import nl.hnogames.domoticzapi.Domoticz

private const val SPACE_DP = 8

private fun View.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

/** A colour of the theme; [fallback] when the theme does not define the attribute. */
@ColorInt
private fun View.themeColor(@AttrRes attr: Int, @ColorInt fallback: Int): Int = MaterialColors.getColor(this, attr, fallback)

/** Icon cell, name and status of the device, and the favourite star. */
internal object HeaderBinder : DetailSectionBinder {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_detail_header, parent, false)

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val context = view.context
        view.findViewById<TextView>(R.id.detail_name).text = model.name
        view.findViewById<TextView>(R.id.detail_status).text = model.status.resolve(context)

        // the same colours as the icon cell of the row card
        val state = DeviceCardState.from(model, Density.ROW, false)
        val surface = view.themeColor(com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY)
        val cell: Int
        val glyph: Int
        when (state.cellRole) {
            CellRole.OFF -> {
                cell = surface
                glyph = view.themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY)
            }
            CellRole.ON_HUE -> {
                val pair = DeviceColors.of(context, model.category.hue)
                cell = pair.container
                glyph = pair.onContainer
            }
            CellRole.STATELESS -> {
                cell = surface
                glyph = view.themeColor(androidx.appcompat.R.attr.colorPrimary, Color.DKGRAY)
            }
        }
        val cellView = view.findViewById<View>(R.id.detail_icon_cell)
        cellView.background = MaterialShapeDrawable(ShapeAppearanceModel.builder(context, R.style.ShapeAppearance_Dz_IconCell, 0).build())
            .apply { fillColor = ColorStateList.valueOf(cell) }
        DeviceIconBinder.bind(view.findViewById<ImageView>(R.id.detail_icon), model.icon, state.iconFilled, glyph)

        val star = view.findViewById<MaterialButton>(R.id.detail_favorite)
        val fav = model.isFavorite
        star.setIconResource(DeviceMenu.iconRes(DeviceMenuItem.FAVORITE, fav))
        star.iconTint = ColorStateList.valueOf(
            if (fav) view.themeColor(androidx.appcompat.R.attr.colorPrimary, Color.DKGRAY)
            else view.themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY)
        )
        star.contentDescription = context.getString(DeviceMenu.labelRes(DeviceMenuItem.FAVORITE, fav))
        star.setOnClickListener(null)
        star.setOnClickListener { send(DetailIntent.Favorite) }
    }
}

/**
 * The controls of the card (switch, buttons, selector, blinds, ...) drawn by the same binders as the row, one per line.
 * The views are kept while the control types stay the same.
 */
internal object ControlsSectionBinder : DetailSectionBinder {
    override fun create(parent: ViewGroup): View = LinearLayout(parent.context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(SPACE_DP), dp(24), dp(SPACE_DP))
    }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val container = view as LinearLayout
        val sendControl: (DeviceControl, Int) -> Unit = { control, arg -> send(DetailIntent.Control(control, arg)) }
        val power = layout.controls.singleOrNull() as? DeviceControl.Switch
        // the power row pads itself so its ripple runs full width; the other controls keep the container padding
        val side = if (power != null) 0 else container.dp(24)
        container.setPadding(side, container.paddingTop, side, container.paddingBottom)
        if (power != null) {
            bindPower(container, power, model, sendControl)
            return
        }
        val rendered = layout.controls.filter { ControlBinders.forControl(it) != null }
        val kinds = rendered.map { ControlBinders.kindOf(it) }
        if (kinds != container.tag) {
            container.removeAllViews()
            rendered.forEachIndexed { i, c ->
                val child = ControlBinders.forControl(c)!!.create(container)
                (child.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = if (i == 0) 0 else container.dp(SPACE_DP)
                container.addView(child)
            }
            container.tag = kinds
        }
        rendered.forEachIndexed { i, c -> ControlBinders.forControl(c)!!.bind(container.getChildAt(i), c, model, sendControl) }
        container.visibility = if (rendered.isEmpty()) View.GONE else View.VISIBLE
    }

    /** A lone on/off switch is a labelled full-width row; a tap anywhere on it toggles the switch, which sends as the bare switch does. */
    private fun bindPower(container: LinearLayout, power: DeviceControl.Switch, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit) {
        if (container.tag != POWER_TAG) {
            container.removeAllViews()
            container.addView(LayoutInflater.from(container.context).inflate(R.layout.item_detail_power, container, false))
            container.tag = POWER_TAG
        }
        val row = container.getChildAt(0)
        val toggle = row.findViewById<MaterialSwitch>(R.id.dz_switch)
        SwitchBinder.bind(toggle, power, model, send)
        // SwitchBinder describes the switch by the device name on every bind; here it is the row's "Power" label, set after it
        toggle.contentDescription = container.context.getString(R.string.detail_power)
        row.setOnClickListener { toggle.toggle() }
        // the switch is the one accessibility node ("Power, switch, on/off"); the row and its label are not separate stops
        row.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        container.visibility = View.VISIBLE
    }

    private const val POWER_TAG = "power"
}

/** The colour of a colour light: its name, a swatch that opens the colour picker, and the recent colours as chips. */
internal object ColorSectionBinder : DetailSectionBinder {
    private const val OPAQUE = 0xFF000000.toInt()

    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_detail_color, parent, false)

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val swatch = layout.color
        val image = view.findViewById<ImageView>(R.id.detail_color_swatch)
        image.setOnClickListener(null)
        if (swatch == null) {
            view.visibility = View.GONE
            return
        }
        view.visibility = View.VISIBLE
        val context = view.context
        val color = swatch.color
        val current = swatch.current?.let { if (it is ColorValue.Rgb) ColorValue.Rgb(it.argb or OPAQUE) else it }
        // the swatch is redrawn on every model: the row is kept while the sections stay
        val dot = ColorChipRow.dot(image, current?.let { ColorChipRow.swatchColor(it) })
        if (current == null) {
            // unknown colour: the palette glyph on a neutral dot
            image.setImageDrawable(ContextCompat.getDrawable(context, nl.hnogames.domoticzapi.R.drawable.dz_palette))
            ImageViewCompat.setImageTintList(
                image, ColorStateList.valueOf(view.themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY))
            )
        } else {
            image.setImageDrawable(null)
        }
        image.background = LayerDrawable(arrayOf(dot)).apply {
            val inset = view.dp(4)
            setLayerInset(0, inset, inset, inset, inset)
        }
        val name = if (current == null) context.getString(R.string.color_unknown) else context.getString(ColorNames.of(current))
        val text = context.getString(R.string.color_current, name)
        view.findViewById<TextView>(R.id.detail_color_current).text = text
        image.contentDescription = text
        val open = { send(DetailIntent.Control(swatch, 0)) }
        image.setOnClickListener { open() }
        ViewCompat.setAccessibilityDelegate(image, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
                info.addAction(AccessibilityActionCompat(AccessibilityNodeInfoCompat.ACTION_CLICK, context.getString(R.string.choose_color)))
            }
        })
        view.findViewById<View>(R.id.detail_color_label).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        view.findViewById<View>(R.id.detail_color_current).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        // the chips of this lamp's kind: the recent colours of the active server, else the presets
        val chips = ColorPresets.chips(RecentColorStore.of(context).list(), swatch.mode)
        ColorChipRow(view.findViewById(R.id.detail_color_chips)).bind(chips, current, { open() }) { value ->
            send(DetailIntent.ColorPreset(value))
        }
    }
}

/** The read-only label/value rows of [DetailValues]; each row is read as "label, value". The row views are kept while their count stays. */
internal object ValuesSectionBinder : DetailSectionBinder {
    override fun create(parent: ViewGroup): View = LinearLayout(parent.context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(SPACE_DP), 0, dp(SPACE_DP))
    }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val container = view as LinearLayout
        val context = view.context
        val rows = DetailValues.rows(model)
        if (container.childCount != rows.size) {
            container.removeAllViews()
            val inflater = LayoutInflater.from(context)
            repeat(rows.size) { container.addView(inflater.inflate(R.layout.item_detail_value, container, false)) }
        }
        rows.forEachIndexed { i, row ->
            val item = container.getChildAt(i)
            val label = row.label.resolve(context).toString()
            val value = row.epochMillis?.let { relative(context, it) } ?: row.value.resolve(context).toString()
            item.findViewById<TextView>(R.id.detail_value_label).text = label
            item.findViewById<TextView>(R.id.detail_value_text).text = value
            item.contentDescription = "$label, ${value.replace("\n", ", ")}"
        }
        container.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
    }

    /** "Just now" under a minute, "5 minutes ago" for a recent time, a locale date and time for an old one. */
    private fun relative(context: android.content.Context, millis: Long): String {
        val age = System.currentTimeMillis() - millis
        if (isJustNow(age)) return context.getString(R.string.just_now)
        return DateUtils.getRelativeDateTimeString(context, millis, DateUtils.MINUTE_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0).toString()
    }
}

/** A tappable row that opens something else for the device: its log, timers, notifications or the info dialog. */
internal class RowBinder(
    @StringRes private val label: Int,
    @DrawableRes private val icon: Int,
    private val intent: DetailIntent
) : DetailSectionBinder {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_detail_row, parent, false).also {
            it.findViewById<ImageView>(R.id.detail_row_icon).setImageResource(icon)
            it.findViewById<TextView>(R.id.detail_row_label).setText(label)
            // a row opens something: TalkBack announces it as a button
            ViewCompat.setAccessibilityDelegate(it, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = Button::class.java.name
                }
            })
        }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        view.setOnClickListener(null)
        view.setOnClickListener { send(intent) }
    }
}

/** What the camera row remembers: the camera it shows, and that its picture failed (the area then stays hidden). */
private class SnapshotState(val picasso: Picasso, var cameraIdx: Int? = null, var failed: Boolean = false)

/** The snapshot of the linked camera; a tap opens the camera full screen. */
internal object CameraSectionBinder : DetailSectionBinder {
    override fun create(parent: ViewGroup): View {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_detail_camera, parent, false)
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}

            override fun onViewDetachedFromWindow(v: View) {
                val state = v.tag as? SnapshotState ?: return
                state.picasso.cancelRequest(v.findViewById<ImageView>(R.id.detail_snapshot))
                // the next bind loads again
                state.cameraIdx = null
            }
        })
        return view
    }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val cameraIdx = model.cameraIdx
        val image = view.findViewById<ImageView>(R.id.detail_snapshot)
        image.setOnClickListener(null)
        if (cameraIdx == null) {
            view.visibility = View.GONE
            return
        }
        val context = view.context
        image.contentDescription = context.getString(R.string.device_camera_snapshot_of, model.name)
        ViewCompat.replaceAccessibilityAction(image, AccessibilityActionCompat.ACTION_CLICK, context.getString(R.string.device_camera_open_full_screen), null)
        image.setOnClickListener { send(DetailIntent.Camera) }

        val domoticz = StaticHelper.getDomoticz(context)
        val state = (view.tag as? SnapshotState) ?: SnapshotState(
            PicassoUtil().getPicasso(
                context,
                domoticz.sessionUtil.sessionCookie,
                domoticz.getUserCredentials(Domoticz.Authentication.USERNAME),
                domoticz.getUserCredentials(Domoticz.Authentication.PASSWORD)
            )
        ).also { view.tag = it }
        // a state change of the device does not fetch the picture again; a new camera does
        if (state.cameraIdx == cameraIdx) {
            view.visibility = if (state.failed) View.GONE else View.VISIBLE
            return
        }
        state.cameraIdx = cameraIdx
        state.failed = false
        view.visibility = View.VISIBLE
        val url = domoticz.getSnapshotUrl(cameraIdx)
        val cache = CameraUtil.getDrawable(url)
        val callback = object : Callback {
            private fun stale() = state.cameraIdx != cameraIdx

            override fun onSuccess() {
                if (!stale()) CameraUtil.setDrawable(url, image.drawable)
            }

            override fun onError(e: Exception?) {
                if (stale() || image.drawable != null) return
                state.failed = true
                view.visibility = View.GONE
            }
        }
        val request = state.picasso.load(url).noFade().networkPolicy(NetworkPolicy.NO_CACHE, NetworkPolicy.NO_STORE)
        if (cache == null) request.noPlaceholder().into(image, callback)
        else request.memoryPolicy(MemoryPolicy.NO_CACHE).placeholder(cache).into(image, callback)
    }
}

/** A last update under a minute old, or slightly in the future (clock skew), reads "Just now". */
internal fun isJustNow(ageMillis: Long): Boolean = ageMillis < DateUtils.MINUTE_IN_MILLIS
