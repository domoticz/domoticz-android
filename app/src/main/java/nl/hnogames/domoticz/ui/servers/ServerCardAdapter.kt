package nl.hnogames.domoticz.ui.servers

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import nl.hnogames.domoticz.R

/** A card for each server, below a banner when the stored list has a problem. */
internal class ServerCardAdapter(private val listener: Listener) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    interface Listener {
        fun edit(row: ServerRow)
        fun enable(row: ServerRow, on: Boolean)
        fun menu(anchor: View, row: ServerRow)
        fun replaceList()
    }

    private var rows: List<ServerRow> = emptyList()
    private var problem = ListProblem.NONE

    fun show(rows: List<ServerRow>, problem: ListProblem) {
        this.rows = rows
        this.problem = problem
        notifyDataSetChanged()
    }

    private val banners get() = if (problem == ListProblem.NONE) 0 else 1

    override fun getItemCount() = banners + rows.size

    override fun getItemViewType(position: Int) =
        if (position < banners) R.layout.item_server_banner else R.layout.item_server_card

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(viewType, parent, false)
        return object : RecyclerView.ViewHolder(view) {}
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (position < banners) bindBanner(holder.itemView) else bindCard(holder.itemView, rows[position - banners])
    }

    private fun bindBanner(view: View) {
        val damaged = problem == ListProblem.DAMAGED
        view.findViewById<TextView>(R.id.server_banner_text)
            .setText(if (damaged) R.string.server_list_banner_damaged else R.string.server_list_banner_incomplete)
        val replace = view.findViewById<View>(R.id.server_banner_replace)
        replace.isVisible = damaged
        replace.setOnClickListener { listener.replaceList() }
    }

    private fun bindCard(view: View, row: ServerRow) {
        val context = view.context
        // a damaged list is not written to, so nothing but looking is offered
        val writable = problem != ListProblem.DAMAGED
        view.findViewById<TextView>(R.id.server_card_name).text = row.name
        view.findViewById<TextView>(R.id.server_card_address).text = row.address
        view.findViewById<View>(R.id.server_card_active).isVisible = row.active
        view.setOnClickListener { listener.edit(row) }
        view.isClickable = writable

        val enabled = view.findViewById<MaterialSwitch>(R.id.server_card_enabled)
        enabled.setOnCheckedChangeListener(null)
        enabled.isChecked = row.enabled
        // the one in use stays on
        enabled.isEnabled = writable && !(row.active && row.enabled)
        enabled.contentDescription = context.getString(R.string.server_list_enabled, row.name)
        enabled.setOnCheckedChangeListener { _, on -> listener.enable(row, on) }

        val more = view.findViewById<View>(R.id.server_card_more)
        more.isVisible = writable
        more.contentDescription = context.getString(R.string.server_list_more, row.name)
        more.setOnClickListener { listener.menu(it, row) }
    }
}
