package nl.hnogames.domoticz.ui.routines

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.RoutineEntry

/** What the hub does with a tap in its list. */
interface RoutineHubActions {
    fun onMasterSwitch(kind: StarterKind, on: Boolean)
    fun onKindSettings(kind: StarterKind)
    fun onSetting(setting: HubSetting)
    fun onSettingSwitch(setting: HubSetting, on: Boolean)
    fun onRoutineSwitch(card: HubItem.RoutineCard, on: Boolean)
    fun onRoutineDelete(card: HubItem.RoutineCard)
    fun onRoutineOpen(card: HubItem.RoutineCard)
    fun onRoutineCreate()
    fun onPausedUpgrade()
    fun onPausedRestore()
}

/** The hub list: the routines, then a section per kind. Items are identified by [HubItem.key]. */
class RoutineHubAdapter(private val actions: RoutineHubActions) : ListAdapter<HubItem, RecyclerView.ViewHolder>(Diff) {
    /** Binds the item with [key] again, for a switch the user flipped that the data did not follow. */
    fun rebind(key: String) {
        val i = currentList.indexOfFirst { it.key == key }
        if (i >= 0) notifyItemChanged(i)
    }

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is HubItem.Paused -> TYPE_PAUSED
        is HubItem.Header -> TYPE_HEADER
        is HubItem.Setting -> TYPE_SETTING
        is HubItem.Heading -> TYPE_HEADING
        is HubItem.RoutineHeader -> TYPE_ROUTINE_HEADER
        is HubItem.NoRoutines -> TYPE_NO_ROUTINES
        is HubItem.RoutineCard -> TYPE_ROUTINE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_PAUSED -> PausedHolder(inflater.inflate(R.layout.item_paused_banner, parent, false))
            TYPE_HEADER -> HeaderHolder(inflater.inflate(R.layout.item_starter_header, parent, false))
            TYPE_SETTING -> SettingHolder(inflater.inflate(R.layout.item_starter_setting, parent, false))
            TYPE_HEADING -> HeadingHolder(inflater.inflate(R.layout.item_hub_heading, parent, false))
            TYPE_ROUTINE_HEADER -> CreateHolder(inflater.inflate(R.layout.item_routine_header, parent, false))
            TYPE_NO_ROUTINES -> CreateHolder(inflater.inflate(R.layout.item_routine_none, parent, false))
            else -> RoutineHolder(inflater.inflate(R.layout.item_routine_card, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is HubItem.Paused -> Unit
            is HubItem.Header -> (holder as HeaderHolder).bind(item)
            is HubItem.Setting -> (holder as SettingHolder).bind(item)
            is HubItem.RoutineCard -> (holder as RoutineHolder).bind(item)
            is HubItem.RoutineHeader -> (holder as CreateHolder).bind(item.canCreate)
            is HubItem.NoRoutines -> (holder as CreateHolder).bind(item.canCreate, item.empty)
            is HubItem.Heading -> (holder as HeadingHolder).bind(item.heading)
        }
    }

    private inner class PausedHolder(view: View) : RecyclerView.ViewHolder(view) {
        init {
            view.findViewById<View>(R.id.paused_upgrade).setOnClickListener { actions.onPausedUpgrade() }
            view.findViewById<View>(R.id.paused_restore).setOnClickListener { actions.onPausedRestore() }
        }
    }

    private class HeadingHolder(view: View) : RecyclerView.ViewHolder(view) {
        fun bind(heading: HubHeading) {
            (itemView as TextView).setText(
                if (heading == HubHeading.VOICE) R.string.starter_kind_voice else R.string.routine_starts_section
            )
        }
    }

    private inner class CreateHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val create = view.findViewById<View>(R.id.routine_create)

        private val none = view.findViewById<TextView>(R.id.routine_none_text)

        fun bind(canCreate: Boolean, empty: HubEmpty? = null) {
            val c = itemView.context
            if (empty is HubEmpty.Filtered) {
                none?.text = c.getString(R.string.routine_none_filtered, c.getString(R.string.routine_none_only), c.getString(StarterKindUi.emptyText(empty.kind)))
            } else none?.setText(R.string.routine_none_only)
            create?.visibility = if (canCreate) View.VISIBLE else View.GONE
            create?.setOnClickListener { actions.onRoutineCreate() }
        }
    }

    private inner class RoutineHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title = view.findViewById<TextView>(R.id.routine_title)
        private val body = view.findViewById<TextView>(R.id.routine_body)
        private val notes = view.findViewById<TextView>(R.id.routine_notes)
        private val last = view.findViewById<TextView>(R.id.routine_last)
        private val switch = view.findViewById<MaterialSwitch>(R.id.routine_switch)
        private val delete = view.findViewById<ImageButton>(R.id.routine_delete)
        private val more = view.findViewById<ImageButton>(R.id.routine_more)

        fun bind(item: HubItem.RoutineCard) {
            val c = itemView.context
            val routine = (item.entry as? RoutineEntry.Ready)?.routine
            title.text = RoutineTexts.name(c, item.entry)
            body.visibility = if (routine == null) View.GONE else View.VISIBLE
            last.visibility = body.visibility
            if (routine != null) {
                val lines = ArrayList<String>()
                lines.add(c.getString(R.string.routine_when, item.starters.joinToString("; ") { RoutineTexts.whenLine(c, it) }))
                lines.add(c.getString(R.string.routine_only_if, RoutineTexts.onlyIf(c, routine.checks)))
                lines.add(c.getString(R.string.routine_do, routine.actions.joinToString("; ") { RoutineTexts.action(c, it) }))
                item.serverLabel?.let { lines.add(it) }
                body.text = lines.joinToString("\n")
                last.text = RoutineTexts.run(c, item.run)
            }
            val told = listOfNotNull(item.reason?.let { RoutineTexts.reason(c, it) }) +
                item.notes.map { RoutineTexts.note(c, it, item.offKinds) }
            notes.visibility = if (told.isEmpty()) View.GONE else View.VISIBLE
            notes.text = told.joinToString("\n")
            switch.visibility = if (routine == null) View.GONE else View.VISIBLE
            switch.contentDescription = title.text
            // clear the listener, set the state, then listen again, so binding never counts as a tap
            switch.setOnCheckedChangeListener(null)
            switch.isChecked = routine?.enabled == true
            switch.setOnCheckedChangeListener { _, on -> actions.onRoutineSwitch(item, on) }
            delete.contentDescription = c.getString(R.string.routine_delete_desc, title.text)
            delete.setOnClickListener { actions.onRoutineDelete(item) }
            // only a routine that can be read can be edited
            more.visibility = if (routine == null) View.GONE else View.VISIBLE
            more.contentDescription = c.getString(R.string.routine_more_desc, title.text)
            more.setOnClickListener {
                val popup = PopupMenu(c, more)
                popup.menu.add(R.string.routine_edit)
                popup.setOnMenuItemClickListener { actions.onRoutineOpen(item); true }
                popup.show()
            }
            if (routine == null) {
                itemView.setOnClickListener(null)
                itemView.isClickable = false
            } else itemView.setOnClickListener { actions.onRoutineOpen(item) }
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
            val kindName = if (h.kind == StarterKind.SPEECH) c.getString(R.string.voice_section_title) else StarterTexts.kindName(c, h.kind)
            icon.setImageResource(StarterKindUi.icon(h.kind))
            name.text = kindName
            val n = c.resources.getQuantityString(R.plurals.starter_section_count, h.count, h.count)
            // an unused kind stays compact: its switch already says on or off
            val lines = listOfNotNull(
                if (h.count == 0) null else if (h.masterOn) n else c.getString(R.string.starter_section_count_off, n),
                if (h.available) StarterKindUi.note(h.kind)?.let { c.getString(it) } else c.getString(R.string.starter_kind_unavailable),
            )
            count.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
            count.text = lines.joinToString("\n")
            master.isEnabled = h.available
            master.contentDescription = kindName
            // clear the listener, set the state, then listen again, so binding never counts as a tap
            master.setOnCheckedChangeListener(null)
            master.isChecked = h.masterOn
            master.setOnCheckedChangeListener { _, on -> actions.onMasterSwitch(h.kind, on) }
            gear.contentDescription = c.getString(R.string.starter_settings_desc, kindName)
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
                    title.setText(R.string.voice_help_row)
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

    private object Diff : DiffUtil.ItemCallback<HubItem>() {
        override fun areItemsTheSame(a: HubItem, b: HubItem) = a.key == b.key
        override fun areContentsTheSame(a: HubItem, b: HubItem) = a == b
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_SETTING = 2
        const val TYPE_ROUTINE_HEADER = 3
        const val TYPE_NO_ROUTINES = 4
        const val TYPE_ROUTINE = 5
        const val TYPE_PAUSED = 7
        const val TYPE_HEADING = 6
    }
}
