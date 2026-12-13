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
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.color.ColorChipRow
import nl.hnogames.domoticz.ui.device.resolve
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The rows of one history tab: day headers and entries, compared by [HistoryItem.id]. */
class HistoryAdapter(private val locale: Locale) : ListAdapter<HistoryItem, RecyclerView.ViewHolder>(Diff) {

    override fun getItemViewType(position: Int): Int = if (getItem(position) is HistoryItem.DayHeader) TYPE_DAY else TYPE_ENTRY

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_DAY) {
            DayHolder(inflater.inflate(R.layout.item_history_day, parent, false) as TextView)
        } else {
            EntryHolder(inflater.inflate(R.layout.item_history_entry, parent, false))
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

    private class EntryHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val lead: ImageView = view.findViewById(R.id.history_lead)
        private val title: TextView = view.findViewById(R.id.history_entry_title)
        private val supporting: TextView = view.findViewById(R.id.history_entry_text)
        private val trailing: TextView = view.findViewById(R.id.history_entry_trailing)

        fun bind(item: HistoryItem) {
            val ctx = itemView.context
            val row = describe(ctx, item)
            title.text = row.title
            setOrHide(supporting, row.supporting)
            setOrHide(trailing, row.trailing)
            bindLead(row)
            itemView.alpha = if (row.inactive) INACTIVE_ALPHA else 1f
            itemView.contentDescription = listOfNotNull(row.title, row.supporting, row.trailing, row.extra)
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

    /** One entry ready to show. [extra] only goes into the description (a timer that is inactive). */
    private class Row(
        val title: CharSequence,
        val supporting: CharSequence?,
        val trailing: CharSequence?,
        val color: nl.hnogames.domoticz.ui.device.color.ColorValue?,
        val icon: Int,
        val inactive: Boolean,
        val extra: CharSequence?
    )

    private object Diff : DiffUtil.ItemCallback<HistoryItem>() {
        override fun areItemsTheSame(oldItem: HistoryItem, newItem: HistoryItem) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: HistoryItem, newItem: HistoryItem) = oldItem == newItem
    }

    companion object {
        private const val TYPE_DAY = 0
        private const val TYPE_ENTRY = 1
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

        private fun describe(ctx: Context, item: HistoryItem): Row = when (item) {
            is HistoryItem.Log -> {
                val e = item.entry
                val time = e.epochMillis?.let { DateFormat.getTimeFormat(ctx).format(Date(it)) } ?: e.rawDate.substringAfter(' ', "")
                Row(
                    e.title.resolve(ctx), e.user?.let { ctx.getString(R.string.history_by_user, it) }, time, e.color,
                    R.drawable.info_24px, false, null
                )
            }
            is HistoryItem.Timer -> {
                val r = item.row
                val schedule = r.schedule.resolve(ctx)
                val supporting = if (r.random) schedule.toString() + SEPARATOR + ctx.getString(R.string.timer_random) else schedule
                Row(
                    r.title.resolve(ctx), supporting, r.action.resolve(ctx), null, R.drawable.date_range_24px,
                    !r.active, if (r.active) null else ctx.getString(R.string.timer_inactive)
                )
            }
            is HistoryItem.Notification -> {
                val r = item.row
                Row(
                    r.title.resolve(ctx), r.priority.resolve(ctx).toString() + SEPARATOR + r.systems.resolve(ctx), null, null,
                    R.drawable.notification_important_24px, false, null
                )
            }
            is HistoryItem.DayHeader -> Row("", null, null, null, R.drawable.info_24px, false, null)
        }
    }
}
