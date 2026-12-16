package nl.hnogames.domoticz.ui.energy

import android.content.Context
import android.content.res.ColorStateList
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import nl.hnogames.domoticz.R
import nl.hnogames.domoticzapi.R as ApiR
import nl.hnogames.domoticz.ui.device.DeviceColors
import nl.hnogames.domoticz.ui.device.DeviceHue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The cards of the energy screen. Use [spanCount] and [spanSizeLookup] on the grid layout manager. */
class EnergyAdapter(
    private val onSelectDay: (String) -> Unit = {},
    private val onOpenWeek: (EnergyCard.Week) -> Unit = {},
) : ListAdapter<EnergyCard, EnergyAdapter.Holder>(Diff) {
    abstract class Holder(view: View) : RecyclerView.ViewHolder(view) {
        abstract fun bind(card: EnergyCard)
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is EnergyCard.Status -> TYPE_STATUS
        is EnergyCard.Flow -> TYPE_FLOW
        is EnergyCard.Balance -> TYPE_BALANCE
        is EnergyCard.Week -> TYPE_WEEK
        is EnergyCard.DayChart -> TYPE_DAY
        else -> TYPE_METRIC
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val inflater = LayoutInflater.from(parent.context)
        fun inflate(layout: Int) = inflater.inflate(layout, parent, false)
        return when (viewType) {
            TYPE_STATUS -> StatusHolder(inflate(R.layout.item_energy_status))
            TYPE_FLOW -> FlowHolder(inflate(R.layout.item_energy_flow))
            TYPE_BALANCE -> BalanceHolder(inflate(R.layout.item_energy_balance))
            TYPE_WEEK -> WeekHolder(inflate(R.layout.item_energy_week), onOpenWeek)
            TYPE_DAY -> DayHolder(inflate(R.layout.item_energy_day), onSelectDay)
            else -> MetricHolder(inflate(R.layout.item_energy_metric))
        }
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    /** Full width cards span every column. */
    fun spanSizeLookup(columns: Int): GridLayoutManager.SpanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
        override fun getSpanSize(position: Int): Int =
            if (position in 0 until itemCount && isFullWidth(getItem(position))) columns else 1
    }

    private class StatusHolder(view: View) : Holder(view) {
        private val time = view.findViewById<View>(R.id.energy_time)
        private val temp = view.findViewById<TextView>(R.id.energy_temp)
        private val text = view.findViewById<TextView>(R.id.energy_text)

        override fun bind(card: EnergyCard) {
            card as EnergyCard.Status
            time.isVisible = card.showTime
            temp.isVisible = card.outsideTemp != null
            temp.text = card.outsideTemp
            text.isVisible = card.text != null
            text.text = card.text
        }
    }

    private class FlowHolder(view: View) : Holder(view) {
        private val flow = view.findViewById<EnergyFlowView>(R.id.energy_flow)
        override fun bind(card: EnergyCard) = flow.setFlow(card as EnergyCard.Flow)
    }

    private class WeekHolder(view: View, private val onOpen: (EnergyCard.Week) -> Unit) : Holder(view) {
        private val title = view.findViewById<TextView>(R.id.energy_title)
        private val total = view.findViewById<TextView>(R.id.energy_total)
        private val bars = view.findViewById<EnergyWeekBarsView>(R.id.energy_week_bars)

        override fun bind(card: EnergyCard) {
            card as EnergyCard.Week
            val ctx = itemView.context
            title.setText(weekTitle(card.kind))
            val data = card.data
            total.isVisible = data != null
            total.text = data?.total
            val hue = when (card.kind) {
                WeekKind.ELECTRICITY -> DeviceHue.COOL
                WeekKind.SOLAR -> DeviceHue.LIGHT
                WeekKind.GAS -> DeviceHue.HEAT
                WeekKind.WATER -> DeviceHue.WATER
            }
            bars.setBars(data?.items.orEmpty(), DeviceColors.of(ctx, hue).onContainer)
            bars.contentDescription = data?.items?.filter { it.text != null }
                ?.joinToString(", ") { "${it.label} ${it.text}" }
            itemView.setOnClickListener { onOpen(card) }
        }
    }

    /** The day header (previous, label, next) and the chart of the day. */
    private class DayHolder(view: View, private val onSelectDay: (String) -> Unit) : Holder(view) {
        private val prev = view.findViewById<View>(R.id.energy_day_prev)
        private val next = view.findViewById<View>(R.id.energy_day_next)
        private val label = view.findViewById<TextView>(R.id.energy_day_label)
        private val chart = view.findViewById<EnergyDayChartView>(R.id.energy_day_chart)
        private val empty = view.findViewById<TextView>(R.id.energy_day_empty)

        override fun bind(card: EnergyCard) {
            card as EnergyCard.DayChart
            val ctx = itemView.context
            val day = card.day
            val text = dayLabel(ctx, day)
            label.text = text
            prev.isEnabled = day.canPrev
            next.isEnabled = day.canNext
            prev.setOnClickListener { day.prev()?.let { onSelectDay(it.day) } }
            next.setOnClickListener { day.next()?.let { onSelectDay(it.day) } }
            chart.setStack(card.stack)
            chart.contentDescription = ctx.getString(R.string.energy_cd_day_chart, text)
            val hasChart = card.stack != null && card.stack.points.size >= 2
            empty.isVisible = !hasChart
            chart.isVisible = hasChart
        }

        private fun dayLabel(ctx: Context, day: EnergyDay): String {
            if (day.isToday) return ctx.getString(R.string.energy_today)
            val millis = day.utcMillis() ?: return day.day
            val locale = Locale.getDefault()
            val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "yMMMEd")
            return SimpleDateFormat(pattern, locale).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))
        }
    }

    private class BalanceHolder(view: View) : Holder(view) {
        private val heading = view.findViewById<TextView>(R.id.energy_title)
        private val house = view.findViewById<TextView>(R.id.energy_house)
        private val self = view.findViewById<TextView>(R.id.energy_self)
        private val bar = view.findViewById<EnergyStackBarView>(R.id.energy_bar)
        private val legend = view.findViewById<TextView>(R.id.energy_legend)
        private val estimated = view.findViewById<TextView>(R.id.energy_estimated)

        override fun bind(card: EnergyCard) {
            card as EnergyCard.Balance
            val ctx = itemView.context
            heading.setText(if (card.forToday) R.string.energy_house_today else R.string.energy_house_day)
            house.text = card.house
            self.isVisible = card.selfSufficiencyPercent != null
            self.text = card.selfSufficiencyPercent?.let { ctx.getString(R.string.energy_self_sufficiency, "$it%") }
            val colors = card.parts.map { DeviceColors.of(ctx, hue(it.kind)).onContainer }
            bar.setParts(card.parts.map { it.kwh }, colors)
            val sb = SpannableStringBuilder()
            card.parts.forEachIndexed { i, p ->
                if (i > 0) sb.append("   ")
                val start = sb.length
                sb.append("●")
                sb.setSpan(ForegroundColorSpan(colors[i]), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.append(' ').append(ctx.getString(label(p.kind))).append(' ').append(p.text)
            }
            legend.isVisible = card.parts.isNotEmpty()
            legend.text = sb
            estimated.isVisible = card.estimated
        }

        private fun hue(k: BalanceSourceKind) = when (k) {
            BalanceSourceKind.SOLAR -> DeviceHue.LIGHT
            BalanceSourceKind.BATTERY -> DeviceHue.OK
            BalanceSourceKind.GRID -> DeviceHue.COOL
        }

        private fun label(k: BalanceSourceKind) = when (k) {
            BalanceSourceKind.SOLAR -> R.string.energy_source_solar
            BalanceSourceKind.BATTERY -> R.string.energy_source_battery
            BalanceSourceKind.GRID -> R.string.energy_source_grid
        }
    }

    /** The grid, solar, battery, gas, water and extra cards share one layout: an icon, a title, a value and detail lines. */
    private class MetricHolder(view: View) : Holder(view) {
        private val icon = view.findViewById<ImageView>(R.id.energy_icon)
        private val title = view.findViewById<TextView>(R.id.energy_title)
        private val value = view.findViewById<TextView>(R.id.energy_value)
        private val lines = listOf(R.id.energy_line1, R.id.energy_line2, R.id.energy_line3, R.id.energy_line4)
            .map { view.findViewById<TextView>(it) }

        override fun bind(card: EnergyCard) {
            val ctx = itemView.context
            val m = describe(ctx, card)
            val colors = DeviceColors.of(ctx, m.hue)
            icon.setImageResource(m.icon)
            icon.backgroundTintList = ColorStateList.valueOf(colors.container)
            icon.imageTintList = ColorStateList.valueOf(colors.onContainer)
            title.text = m.title
            value.text = m.value
            lines.forEachIndexed { i, tv ->
                val t = m.lines.getOrNull(i)
                tv.isVisible = t != null
                tv.text = t
            }
        }
    }

    private class Metric(
        @DrawableRes val icon: Int,
        val hue: DeviceHue,
        val title: String,
        val value: String,
        val lines: List<String>,
    )

    companion object {
        @JvmStatic
        @StringRes
        fun weekTitle(kind: WeekKind): Int = when (kind) {
            WeekKind.ELECTRICITY -> R.string.energy_week_electricity
            WeekKind.SOLAR -> R.string.energy_week_solar
            WeekKind.GAS -> R.string.energy_week_gas
            WeekKind.WATER -> R.string.energy_week_water
        }

        /** One column on a phone, two from 600dp wide. */
        @JvmStatic
        fun spanCount(widthDp: Int): Int = if (widthDp >= 600) 2 else 1

        private const val TYPE_STATUS = 0
        private const val TYPE_FLOW = 1
        private const val TYPE_BALANCE = 2
        private const val TYPE_WEEK = 3
        private const val TYPE_METRIC = 4
        private const val TYPE_DAY = 5

        private fun isFullWidth(c: EnergyCard) =
            c is EnergyCard.Status || c is EnergyCard.Flow || c is EnergyCard.Balance || c is EnergyCard.Week ||
                c is EnergyCard.DayChart

        private fun describe(ctx: Context, card: EnergyCard): Metric {
            fun s(id: Int) = ctx.getString(id)
            fun s(id: Int, a: String) = ctx.getString(id, a)
            fun pair(id: Int, v: String?) = v?.let { "${s(id)}: $it" }
            val dash = "–"
            return when (card) {
                is EnergyCard.Grid -> Metric(
                    ApiR.drawable.dz_electric_meter_fill, DeviceHue.COOL, s(R.string.energy_p1), card.usageNow,
                    listOfNotNull(
                        pair(R.string.energy_return_now, card.returnNow),
                        pair(R.string.energy_imported_today, card.todayImport),
                        pair(R.string.energy_exported_today, card.todayExport),
                        listOfNotNull(
                            card.meterImport?.let { "${s(R.string.energy_meter_import)} $it" },
                            card.meterExport?.let { "${s(R.string.energy_meter_export)} $it" },
                        ).joinToString(" · ").ifEmpty { null },
                    ),
                )
                is EnergyCard.Solar -> Metric(
                    ApiR.drawable.dz_solar_power_fill, DeviceHue.LIGHT, s(R.string.energy_solar), card.now ?: dash,
                    listOfNotNull(pair(R.string.energy_produced_today, card.today)),
                )
                is EnergyCard.Battery -> Metric(
                    R.drawable.battery_charging_90_24px, DeviceHue.OK, s(R.string.energy_battery),
                    card.socPercent?.let { "$it%" } ?: dash,
                    listOfNotNull(
                        s(
                            when (card.state) {
                                BatteryState.CHARGING -> R.string.energy_battery_charging
                                BatteryState.DISCHARGING -> R.string.energy_battery_discharging
                                BatteryState.IDLE -> R.string.energy_battery_idle
                            }
                        ) + (if (card.state != BatteryState.IDLE) card.power?.let { " · $it" }.orEmpty() else ""),
                        pair(R.string.energy_charged_today, card.todayIn),
                        pair(R.string.energy_discharged_today, card.todayOut),
                    ),
                )
                is EnergyCard.Gas -> Metric(
                    ApiR.drawable.dz_gas_meter_fill, DeviceHue.HEAT, s(R.string.energy_gas), card.today ?: dash,
                    listOfNotNull(card.total?.let { s(R.string.energy_line_total, it) }),
                )
                is EnergyCard.Water -> Metric(
                    ApiR.drawable.dz_water_drop_fill, DeviceHue.WATER, s(R.string.energy_water), card.today ?: dash,
                    listOfNotNull(card.total?.let { s(R.string.energy_line_total, it) }),
                )
                is EnergyCard.Extra -> Metric(
                    EnergyIconRes.resolve(ctx, card.iconName).takeIf { it != 0 } ?: ApiR.drawable.dz_bolt_fill,
                    DeviceHue.NEUTRAL, "", card.value,
                    listOfNotNull(card.subtitle?.let { s(R.string.energy_line_today, it) }),
                )
                else -> Metric(ApiR.drawable.dz_bolt_fill, DeviceHue.NEUTRAL, "", "", emptyList())
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<EnergyCard>() {
        override fun areItemsTheSame(a: EnergyCard, b: EnergyCard) = a.key == b.key
        override fun areContentsTheSame(a: EnergyCard, b: EnergyCard) = a == b
    }
}
