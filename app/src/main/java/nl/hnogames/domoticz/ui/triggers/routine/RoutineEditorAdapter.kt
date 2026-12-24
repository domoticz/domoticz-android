package nl.hnogames.domoticz.ui.triggers.routine

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import nl.hnogames.domoticz.R

/** Something that can be done with a row; [accessible] ones are also TalkBack actions. */
data class EditorMenu(val label: String, val accessible: Boolean = false, val run: () -> Unit)

data class EditorRow(
    val title: String,
    val sub: String? = null,
    val note: String? = null,
    val error: String? = null,
    val onClick: (() -> Unit)? = null,
    val menu: List<EditorMenu> = emptyList(),
)

data class EditorButton(val label: String, val run: () -> Unit)

/** One card of the editor. */
data class EditorCard(
    val id: Long,
    val title: String? = null,
    val hint: String? = null,
    val error: String? = null,
    val rows: List<EditorRow> = emptyList(),
    val buttons: List<EditorButton> = emptyList(),
) {
    val hasError: Boolean get() = error != null || rows.any { it.error != null }

    /** What is drawn. The actions of a card only depend on this, so an equal card need not be bound again. */
    val drawn: List<Any?>
        get() = listOf(
            id, title, hint, error, buttons.map { it.label },
            rows.map { r -> listOf(r.title, r.sub, r.note, r.error, r.onClick != null, r.menu.map { it.label }) },
        )
}

/** The card with the first error, and the row in it; a null row for an error of the card itself. */
fun List<EditorCard>.firstWrong(): Pair<Int, Int?>? {
    val card = indexOfFirst { it.hasError }
    if (card < 0) return null
    // the card's own error is shown above its rows
    return card to (if (this[card].error != null) null else this[card].rows.indexOfFirst { it.error != null })
}

class RoutineEditorAdapter : RecyclerView.Adapter<RoutineEditorAdapter.Holder>() {
    private var cards: List<EditorCard> = emptyList()

    init {
        setHasStableIds(true)
    }

    fun submit(next: List<EditorCard>) {
        val old = cards
        cards = next
        if (old.map { it.id } != next.map { it.id }) notifyDataSetChanged()
        // binding again would move the accessibility focus and repeat the errors
        else next.indices.filter { old[it].drawn != next[it].drawn }.forEach { notifyItemChanged(it) }
    }

    override fun getItemCount() = cards.size

    override fun getItemId(position: Int) = cards[position].id

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_routine_editor_card, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(cards[position])

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val title = view.findViewById<TextView>(R.id.card_title)
        private val hint = view.findViewById<TextView>(R.id.card_hint)
        private val error = view.findViewById<TextView>(R.id.card_error)
        private val rows = view.findViewById<LinearLayout>(R.id.card_rows)
        private val buttons = view.findViewById<LinearLayout>(R.id.card_buttons)

        /** The view that says what is wrong: a row, or with null the card's error. */
        fun errorView(row: Int?): View? =
            if (row == null) error else rows.getChildAt(row)?.findViewById(R.id.row_text)

        fun bind(card: EditorCard) {
            text(title, card.title)
            text(hint, card.hint)
            text(error, card.error)
            val inflater = LayoutInflater.from(itemView.context)
            rows.removeAllViews()
            card.rows.forEach { rows.addView(row(inflater, it)) }
            buttons.removeAllViews()
            card.buttons.forEach { b ->
                val button = inflater.inflate(R.layout.item_routine_editor_button, buttons, false) as MaterialButton
                button.text = b.label
                button.setOnClickListener { b.run() }
                buttons.addView(button)
            }
        }

        private fun text(view: TextView, value: String?) {
            view.text = value
            view.visibility = if (value == null) View.GONE else View.VISIBLE
        }

        private fun row(inflater: LayoutInflater, row: EditorRow): View {
            val view = inflater.inflate(R.layout.item_routine_editor_row, rows, false)
            val body = view.findViewById<View>(R.id.row_text)
            text(view.findViewById(R.id.row_title), row.title)
            text(view.findViewById(R.id.row_sub), row.sub)
            text(view.findViewById(R.id.row_note), row.note)
            text(view.findViewById(R.id.row_error), row.error)
            val more = view.findViewById<ImageButton>(R.id.row_more)
            more.visibility = if (row.menu.isEmpty()) View.GONE else View.VISIBLE
            more.contentDescription = view.context.getString(R.string.routine_more_desc, row.title)
            val show = {
                val popup = PopupMenu(view.context, more)
                row.menu.forEachIndexed { i, m -> popup.menu.add(0, i, i, m.label) }
                popup.setOnMenuItemClickListener { row.menu[it.itemId].run(); true }
                popup.show()
            }
            more.setOnClickListener { show() }
            val click = row.onClick ?: if (row.menu.isEmpty()) null else show
            if (click == null) {
                body.isClickable = false
                body.background = null
            } else body.setOnClickListener { click() }
            row.menu.filter { it.accessible }.forEach { m ->
                ViewCompat.addAccessibilityAction(body, m.label) { _, _ -> m.run(); true }
            }
            return view
        }
    }
}
