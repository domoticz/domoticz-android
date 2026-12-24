package nl.hnogames.domoticz.ui.triggers.routine

import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView

/**
 * Drags the action cards of the editor. Every step is put in the draft at once through [move], so nothing is lost when
 * the screen is recreated halfway.
 */
class RoutineDragCallback(
    private val adapter: RoutineEditorAdapter,
    private val move: (key: Int, by: Int) -> Unit,
) : ItemTouchHelper.Callback() {

    // only the handle starts a drag
    override fun isLongPressDragEnabled() = false

    override fun isItemViewSwipeEnabled() = false

    override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int =
        if (adapter.dragKey(viewHolder.bindingAdapterPosition) == null) 0
        else makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0)

    override fun canDropOver(
        recyclerView: RecyclerView, current: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder,
    ): Boolean = adapter.dragKey(target.bindingAdapterPosition) != null

    override fun onMove(
        recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder,
    ): Boolean {
        val from = viewHolder.bindingAdapterPosition
        val key = adapter.dragKey(from) ?: return false
        if (adapter.dragKey(target.bindingAdapterPosition) == null) return false
        move(key, target.bindingAdapterPosition - from)
        return true
    }

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

    override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
        super.onSelectedChanged(viewHolder, actionState)
        if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) adapter.dragging = true
    }

    override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        super.clearView(recyclerView, viewHolder)
        recyclerView.post { adapter.dropped() }
    }
}
