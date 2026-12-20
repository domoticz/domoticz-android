package nl.hnogames.domoticz.ui.triggers

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.TriggerKind

/** What the hub does with a tap in its list. */
interface TriggerHubActions {
    fun onCard(card: HubItem.Card)
    fun onCardSwitch(card: HubItem.Card, checked: Boolean)
    fun onCardMenu(card: HubItem.Card, anchor: View)
    fun onMasterSwitch(kind: TriggerKind, on: Boolean)
    fun onKindSettings(kind: TriggerKind)
    fun onSetting(setting: HubSetting)
    fun onSettingSwitch(setting: HubSetting, on: Boolean)
}

/** The hub list: a header per kind, then its cards. Items are identified by [HubItem.key] (kind and entry key). */
class TriggerHubAdapter(private val actions: TriggerHubActions) : ListAdapter<HubItem, RecyclerView.ViewHolder>(Diff) {
    /** Binds the item with [key] again, for a switch the user flipped that the data did not follow. */
    fun rebind(key: String) {
        val i = currentList.indexOfFirst { it.key == key }
        if (i >= 0) notifyItemChanged(i)
    }

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is HubItem.Header -> TYPE_HEADER
        is HubItem.Setting -> TYPE_SETTING
        is HubItem.Card -> TYPE_CARD
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderHolder(inflater.inflate(R.layout.item_trigger_header, parent, false))
            TYPE_SETTING -> SettingHolder(inflater.inflate(R.layout.item_trigger_setting, parent, false))
            else -> CardHolder(inflater.inflate(R.layout.item_trigger_card, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is HubItem.Header -> (holder as HeaderHolder).bind(item)
            is HubItem.Setting -> (holder as SettingHolder).bind(item)
            is HubItem.Card -> (holder as CardHolder).bind(item)
        }
    }

    private inner class HeaderHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val icon = view.findViewById<ImageView>(R.id.header_icon)
        private val name = view.findViewById<TextView>(R.id.header_name)
        private val count = view.findViewById<TextView>(R.id.header_count)
        private val master = view.findViewById<MaterialSwitch>(R.id.header_switch)
        private val gear = view.findViewById<ImageButton>(R.id.header_gear)

        fun bind(h: HubItem.Header) {
            val c = itemView.context
            val kindName = TriggerTexts.kindName(c, h.kind)
            icon.setImageResource(TriggerKindUi.icon(h.kind))
            name.text = kindName
            val n = c.resources.getQuantityString(R.plurals.trigger_section_count, h.count, h.count)
            count.text = if (h.masterOn) n else c.getString(R.string.trigger_section_count_off, n)
            master.contentDescription = kindName
            // clear the listener, set the state, then listen again, so binding never counts as a tap
            master.setOnCheckedChangeListener(null)
            master.isChecked = h.masterOn
            master.setOnCheckedChangeListener { _, on -> actions.onMasterSwitch(h.kind, on) }
            gear.contentDescription = c.getString(R.string.trigger_settings_desc, kindName)
            gear.setOnClickListener { actions.onKindSettings(h.kind) }
        }
    }

    private inner class SettingHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val icon = view.findViewById<ImageView>(R.id.setting_icon)
        private val title = view.findViewById<TextView>(R.id.setting_title)
        private val summary = view.findViewById<TextView>(R.id.setting_summary)
        private val switch = view.findViewById<MaterialSwitch>(R.id.setting_switch)
        private val chevron = view.findViewById<ImageView>(R.id.setting_chevron)

        fun bind(item: HubItem.Setting) {
            summary.visibility = View.GONE
            when (item.setting) {
                HubSetting.VOICE_HELP -> {
                    icon.setImageResource(R.drawable.info_24px)
                    title.setText(R.string.trigger_voice_help_row)
                }
                HubSetting.VOICE_TEMPLATES -> {
                    icon.setImageResource(R.drawable.mic_24px)
                    title.setText(R.string.speech_tpl_row)
                    summary.setText(R.string.speech_tpl_row_summary)
                    summary.visibility = View.VISIBLE
                }
            }
            val checked = item.checked
            // clear the listener, set the state, then listen again, so binding never counts as a tap
            switch.setOnCheckedChangeListener(null)
            if (checked == null) {
                switch.visibility = View.GONE
                chevron.visibility = View.VISIBLE
                itemView.setOnClickListener { actions.onSetting(item.setting) }
            } else {
                switch.visibility = View.VISIBLE
                chevron.visibility = View.GONE
                switch.contentDescription = title.text
                switch.isChecked = checked
                switch.setOnCheckedChangeListener { _, on -> actions.onSettingSwitch(item.setting, on) }
                itemView.setOnClickListener { switch.toggle() }
            }
        }
    }

    private inner class CardHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val card = view as MaterialCardView
        private val icon = view.findViewById<ImageView>(R.id.card_icon)
        private val title = view.findViewById<TextView>(R.id.card_title)
        private val device = view.findViewById<TextView>(R.id.card_device)
        private val detail = view.findViewById<TextView>(R.id.card_detail)
        private val chipServer = view.findViewById<Chip>(R.id.chip_server)
        private val chipError = view.findViewById<Chip>(R.id.chip_error)
        private val chipLast = view.findViewById<Chip>(R.id.chip_last)
        private val switch = view.findViewById<MaterialSwitch>(R.id.card_switch)
        private val more = view.findViewById<ImageButton>(R.id.card_more)

        fun bind(item: HubItem.Card) {
            val c = itemView.context
            val d = item.row.draft
            icon.setImageResource(TriggerKindUi.icon(item.kind))
            title.text = TriggerKindUi.shownName(item.kind, d.name).ifBlank { TriggerTexts.kindName(c, item.kind) }
            device.text = TriggerTexts.deviceLine(c, item.device)
            val primary = MaterialColors.getColor(device, androidx.appcompat.R.attr.colorPrimary)
            val subtle = MaterialColors.getColor(device, com.google.android.material.R.attr.colorOnSurfaceVariant)
            device.setTextColor(if (item.device == DeviceLine.ChooseDevice) primary else subtle)
            val source = if (item.kind == TriggerKind.QR) TriggerDisplayText.of(TriggerQr.text(d.detail), 40) else d.detail
            detail.text = source
            detail.visibility = if (source.isBlank()) View.GONE else View.VISIBLE

            chipServer.text = item.serverLabel
            chipServer.visibility = if (item.serverLabel != null) View.VISIBLE else View.GONE
            chipError.visibility = if (item.row.serverMissing) View.VISIBLE else View.GONE
            val status = item.status
            if (status == null) {
                chipLast.visibility = View.GONE
            } else {
                chipLast.visibility = View.VISIBLE
                chipLast.text = TriggerTexts.lastRun(c, status)
                val (bg, fg) = when (status.tone) {
                    TriggerRowUi.Tone.ERROR -> com.google.android.material.R.attr.colorErrorContainer to com.google.android.material.R.attr.colorOnErrorContainer
                    TriggerRowUi.Tone.OK -> com.google.android.material.R.attr.colorSecondaryContainer to com.google.android.material.R.attr.colorOnSecondaryContainer
                    TriggerRowUi.Tone.NEUTRAL -> com.google.android.material.R.attr.colorSurfaceContainerHighest to com.google.android.material.R.attr.colorOnSurface
                }
                chipLast.chipBackgroundColor = android.content.res.ColorStateList.valueOf(MaterialColors.getColor(chipLast, bg))
                chipLast.setTextColor(MaterialColors.getColor(chipLast, fg))
            }
            itemView.findViewById<View>(R.id.card_chips).visibility =
                if (item.serverLabel != null || item.row.serverMissing || status != null) View.VISIBLE else View.GONE

            // the kind's master is off: dimmed, but still tappable and editable
            card.alpha = if (item.dimmed) DIMMED else 1f

            switch.contentDescription = title.text
            // clear the listener, set the state, then listen again, so binding never counts as a tap
            switch.setOnCheckedChangeListener(null)
            switch.isChecked = d.enabled
            switch.setOnCheckedChangeListener { _, checked -> actions.onCardSwitch(item, checked) }
            more.contentDescription = c.getString(R.string.trigger_more_desc, title.text)
            more.setOnClickListener { actions.onCardMenu(item, more) }
            card.setOnClickListener { actions.onCard(item) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<HubItem>() {
        override fun areItemsTheSame(a: HubItem, b: HubItem) = a.key == b.key
        override fun areContentsTheSame(a: HubItem, b: HubItem) = a == b
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_CARD = 1
        const val TYPE_SETTING = 2
        const val DIMMED = 0.6f
    }
}
