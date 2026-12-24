package nl.hnogames.domoticz.ui.triggers.routine

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.MotionEvent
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
import nl.hnogames.domoticz.ui.device.color.ColorValue

/** Something that can be done with a row; [accessible] ones are also TalkBack actions. */
data class EditorMenu(val label: String, val accessible: Boolean = false, val run: () -> Unit)

data class EditorRow(
    /** The draft row the callbacks act on, null when they act on none. Keys are renumbered by a reload. */
    val key: Int?,
    val title: String,
    val sub: String? = null,
    val note: String? = null,
    val error: String? = null,
    val onClick: (() -> Unit)? = null,
    val menu: List<EditorMenu> = emptyList(),
    /** Shows a handle to drag the row's card with. */
    val draggable: Boolean = false, val swatch: ColorValue? = null,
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
    /** The action this card is, when it is one; such cards follow each other and can change places. */
    val dragKey: Int? = null,
) {
    val hasError: Boolean get() = error != null || rows.any { it.error != null }

    /** What is drawn. The actions of a card only depend on this, so an equal card need not be bound again. */
    val drawn: List<Any?>
        get() = listOf(
            id, title, hint, error, buttons.map { it.label },
            rows.map { r -> listOf(r.key, r.title, r.sub, r.note, r.error, r.onClick != null, r.menu.map { it.label }, r.draggable, r.swatch) },
        )
}

/** Where one item went when [next] is [old] with just that item elsewhere, else null. */
fun singleMove(old: List<Long>, next: List<Long>): Pair<Int, Int>? {
    if (old.size != next.size || old == next) return null
    val first = old.indices.first { old[it] != next[it] }
    val last = old.indices.last { old[it] != next[it] }
    fun moved(from: Int, to: Int) = old.toMutableList().apply { add(to, removeAt(from)) } == next
    return when {
        moved(first, last) -> first to last
        moved(last, first) -> last to first
        else -> null
    }
}

/** The card with the first error, and the row in it; a null row for an error of the card itself. */
fun List<EditorCard>.firstWrong(): Pair<Int, Int?>? {
    val card = indexOfFirst { it.hasError }
    if (card < 0) return null
    // the card's own error is shown above its rows
    return card to (if (this[card].error != null) null else this[card].rows.indexOfFirst { it.error != null })
}

/** Which changed rows are bound now: during a drag none, and it remembers that some were held back. */
class DragHold {
    private var held = false

    fun bindNow(dragging: Boolean, changed: List<Int>): List<Int> {
        if (!dragging) return changed
        if (changed.isNotEmpty()) held = true
        return emptyList()
    }

    /** True once when something was held back. */
    fun release(): Boolean = held.also { held = false }
}

class RoutineEditorAdapter : RecyclerView.Adapter<RoutineEditorAdapter.Holder>() {
    private var cards: List<EditorCard> = emptyList()

    /** Starts dragging the card of a holder. */
    var onHandle: (RecyclerView.ViewHolder) -> Unit = {}

    /** While a card is dragged nothing is bound again, which could take the card from under the finger. */
    var dragging = false
    private val hold = DragHold()

    init {
        setHasStableIds(true)
    }

    fun submit(next: List<EditorCard>) {
        val old = cards
        cards = next
        val before = old.map { it.id }
        val after = next.map { it.id }
        val move = singleMove(before, after)
        if (move != null) notifyItemMoved(move.first, move.second)
        else if (before != after) {
            // the dragged holder is gone with the old list
            dragging = false
            hold.release()
            return notifyDataSetChanged()
        }
        // binding again would move the accessibility focus and repeat the errors
        val drawn = old.associate { it.id to it.drawn }
        val changed = next.indices.filter { drawn[next[it].id] != next[it].drawn }
        hold.bindNow(dragging, changed).forEach { notifyItemChanged(it) }
    }

    fun dragKey(position: Int): Int? = cards.getOrNull(position)?.dragKey

    /** Draws what [submit] held back during a drag. */
    fun dropped() {
        dragging = false
        // every card then: the positions of what was held back may have moved since
        if (hold.release()) notifyItemRangeChanged(0, cards.size)
    }

    override fun getItemCount() = cards.size

    override fun getItemId(position: Int) = cards[position].id

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_routine_editor_card, parent, false)) { onHandle(it) }

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(cards[position])

    class Holder(view: View, private val handle: (Holder) -> Unit) : RecyclerView.ViewHolder(view) {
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

        // dragging is by touch only; the move actions of the row do the same for everyone else
        @SuppressLint("ClickableViewAccessibility")
        private fun row(inflater: LayoutInflater, row: EditorRow): View {
            val view = inflater.inflate(R.layout.item_routine_editor_row, rows, false)
            val body = view.findViewById<View>(R.id.row_text)
            text(view.findViewById(R.id.row_title), row.title)
            text(view.findViewById(R.id.row_sub), row.sub)
            text(view.findViewById(R.id.row_note), row.note)
            text(view.findViewById(R.id.row_error), row.error)
            showSwatch(view, row.swatch)
            val drag = view.findViewById<View>(R.id.row_drag)
            drag.visibility = if (row.draggable) View.VISIBLE else View.GONE
            if (row.draggable) drag.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) handle(this)
                false
            }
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
