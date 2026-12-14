package nl.hnogames.domoticz.ui.device.history

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.color.ColorChipRow
import nl.hnogames.domoticz.ui.device.resolve
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The rows of one history tab: day headers and entries, compared by [HistoryItem.id]. With [canToggle] a timer row has a
 * switch and a tap on the row calls [onToggle] with the server idx of the timer and the value it should get.
 */
class HistoryAdapter(
    private val locale: Locale,
    canToggle: Boolean = false,
    private val onToggle: (timerIdx: Int, active: Boolean) -> Unit = { _, _ -> }
) : ListAdapter<HistoryItem, RecyclerView.ViewHolder>(Diff) {

    /** Whether a timer row has a switch; changing it rebuilds the rows. */
    @get:android.annotation.SuppressLint("NotifyDataSetChanged") // the view types change, so every row is rebuilt
    var canToggle: Boolean = canToggle
        set(value) {
            if (field == value) return
            field = value
            notifyDataSetChanged()
        }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is HistoryItem.DayHeader -> TYPE_DAY
        is HistoryItem.Timer -> if (canToggle) TYPE_TIMER else TYPE_ENTRY
        else -> TYPE_ENTRY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_DAY) {
            DayHolder(inflater.inflate(R.layout.item_history_day, parent, false) as TextView)
        } else if (viewType == TYPE_TIMER) {
            EntryHolder(inflater.inflate(R.layout.item_history_timer, parent, false), onToggle)
        } else {
            EntryHolder(inflater.inflate(R.layout.item_history_entry, parent, false), onToggle)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is HistoryItem.DayHeader -> (holder as DayHolder).bind(item.bucket, locale)
            else -> (holder as EntryHolder).bind(item)
        }
    }

    private class DayHolder(private val text: TextView) : RecyclerView.ViewHolder(text) {
        init {
            ViewCompat.setAccessibilityHeading(text, true)
        }

        fun bind(bucket: DayBucket, locale: Locale) {
            text.text = dayText(text.context, bucket, locale)
        }
    }

    private class EntryHolder(view: View, private val onToggle: (Int, Boolean) -> Unit) : RecyclerView.ViewHolder(view) {
        /** Only in the timer layout: the row is the control, this shows its state. */
        private val toggle: MaterialSwitch? = view.findViewById(R.id.history_timer_switch)
        private var timer: HistoryItem.Timer? = null
        private var boundId: String? = null

        private val lead: ImageView = view.findViewById(R.id.history_lead)
        private val title: TextView = view.findViewById(R.id.history_entry_title)
        private val supporting: TextView = view.findViewById(R.id.history_entry_text)
        private val trailing: TextView = view.findViewById(R.id.history_entry_trailing)

        init {
            if (toggle != null) {
                view.setOnClickListener {
                    timer?.takeIf { !it.busy }?.let { onToggle(it.spec.idx, !it.spec.active) }
                }
                ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
                    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        val t = timer ?: return
                        info.className = "android.widget.Switch"
                        info.isCheckable = true
                        info.isChecked = t.spec.active
                        info.isEnabled = !t.busy
                    }
                })
            }
        }

        fun bind(item: HistoryItem) {
            val ctx = itemView.context
            timer = item as? HistoryItem.Timer
            val previousId = boundId
            boundId = item.id
            val row = describe(ctx, item, toggle != null)
            if (toggle != null) {
                val t = timer
                val recycled = previousId != item.id
                toggle.isChecked = t?.spec?.active == true
                // another row in a recycled holder must not animate the thumb
                if (recycled) toggle.jumpDrawablesToCurrentState()
                ViewCompat.setStateDescription(
                    itemView, ctx.getString(if (t?.spec?.active == true) R.string.button_state_on else R.string.button_state_off)
                )
                toggle.isEnabled = t?.busy != true
                itemView.isEnabled = t?.busy != true
            }
            title.text = row.title
            setOrHide(supporting, row.supporting)
            setOrHide(trailing, row.trailing)
            bindLead(row)
            lead.alpha = if (row.inactive) INACTIVE_ALPHA else 1f
            itemView.contentDescription = listOfNotNull(row.title, row.supporting, row.trailing)
                .filter { it.isNotEmpty() }.joinToString(", ")
        }

        private fun setOrHide(view: TextView, text: CharSequence?) {
            view.text = text
            view.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
        }

        private fun bindLead(row: Row) {
            val color = row.color
            if (color != null) {
                lead.background = null
                lead.setPadding(0, 0, 0, 0)
                lead.imageTintList = null
                lead.setImageDrawable(ColorChipRow.dot(lead, ColorChipRow.swatchColor(color)))
                return
            }
            val density = lead.resources.displayMetrics.density
            val pad = (8 * density).toInt()
            lead.setPadding(pad, pad, pad, pad)
            lead.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(MaterialColors.getColor(lead, com.google.android.material.R.attr.colorSecondaryContainer, Color.LTGRAY))
            }
            lead.imageTintList = android.content.res.ColorStateList.valueOf(
                MaterialColors.getColor(lead, com.google.android.material.R.attr.colorOnSecondaryContainer, Color.DKGRAY)
            )
            lead.setImageResource(row.icon)
        }
    }

    /** One entry ready to show; an [inactive] timer says so in its supporting text and only its icon is dimmed. */
    private class Row(
        val title: CharSequence,
        val supporting: CharSequence?,
        val trailing: CharSequence?,
        val color: nl.hnogames.domoticz.ui.device.color.ColorValue?,
        val icon: Int,
        val inactive: Boolean
    )

    private object Diff : DiffUtil.ItemCallback<HistoryItem>() {
        override fun areItemsTheSame(oldItem: HistoryItem, newItem: HistoryItem) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: HistoryItem, newItem: HistoryItem) = oldItem == newItem
    }

    companion object {
        private const val TYPE_DAY = 0
        private const val TYPE_ENTRY = 1
        private const val TYPE_TIMER = 2
        private const val INACTIVE_ALPHA = 0.38f
        private const val SEPARATOR = " · "

        private fun dayText(ctx: Context, bucket: DayBucket, locale: Locale): CharSequence = when (bucket) {
            DayBucket.Today -> ctx.getString(R.string.today)
            DayBucket.Yesterday -> ctx.getString(R.string.history_yesterday)
            DayBucket.Unknown -> ctx.getString(R.string.unknown)
            is DayBucket.Date -> {
                val zone = ZoneId.systemDefault()
                val pattern = DateFormat.getBestDateTimePattern(locale, LogGrouping.skeleton(bucket.date, LocalDate.now(zone)))
                SimpleDateFormat(pattern, locale).apply { timeZone = TimeZone.getTimeZone(zone) }
                    .format(Date.from(bucket.date.atStartOfDay(zone).toInstant()))
            }
        }

        private fun describe(ctx: Context, item: HistoryItem, switchShown: Boolean): Row = when (item) {
            is HistoryItem.Log -> {
                val e = item.entry
                val time = e.epochMillis?.let { DateFormat.getTimeFormat(ctx).format(Date(it)) } ?: e.rawDate.substringAfter(' ', "")
                Row(
                    e.title.resolve(ctx), e.user?.let { ctx.getString(R.string.history_by_user, it) }, time, e.color,
                    R.drawable.info_24px, false
                )
            }
            is HistoryItem.Timer -> {
                val r = item.row
                val schedule = r.schedule.resolve(ctx)
                val supporting = buildList {
                    add(schedule.toString())
                    if (r.random) add(ctx.getString(R.string.timer_random))
                    if (!r.active && !switchShown) add(ctx.getString(R.string.timer_inactive))
                }.joinToString(SEPARATOR)
                Row(r.title.resolve(ctx), supporting, r.action.resolve(ctx), null, R.drawable.date_range_24px, !r.active)
            }
            is HistoryItem.Notification -> {
                val r = item.row
                Row(
                    r.title.resolve(ctx), r.priority.resolve(ctx).toString() + SEPARATOR + r.systems.resolve(ctx), null, null,
                    R.drawable.notification_important_24px, false
                )
            }
            is HistoryItem.DayHeader -> Row("", null, null, null, R.drawable.info_24px, false)
        }
    }
}
