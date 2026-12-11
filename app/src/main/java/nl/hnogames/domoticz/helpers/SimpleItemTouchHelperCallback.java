package nl.hnogames.domoticz.helpers;

import static androidx.recyclerview.widget.ItemTouchHelper.Callback;

import android.graphics.Canvas;
import android.util.Log;

import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

import nl.hnogames.domoticz.ads.AdSlot;

public class SimpleItemTouchHelperCallback extends Callback {
    private final ItemMoveAdapter mAdapter;
    private final boolean isGrid;
    private int dragFrom = -1;
    private int dragTo = -1;
    private boolean mOrderChanged = false;
    private int prevState = -1;
    private final Consumer<RecyclerView.ViewHolder> onHoldRelease;
    /** The dragged item was moved over another one since the drag started. */
    private boolean moved = false;
    /** Largest displacement of the dragged item from where it was picked up, in px, since the drag started. */
    private float maxDisp = 0f;
    /** The holder of the running drag (from the selection until it is cleared), told to the adapter through onDragActive. */
    private RecyclerView.ViewHolder dragHolder = null;

    public SimpleItemTouchHelperCallback(ItemMoveAdapter adapter, boolean isGrid) {
        this(adapter, isGrid, null);
    }

    /**
     * @param onHoldRelease called when an item is held (which starts the drag) and released without moving it; null for none
     */
    public SimpleItemTouchHelperCallback(ItemMoveAdapter adapter, boolean isGrid, Consumer<RecyclerView.ViewHolder> onHoldRelease) {
        mAdapter = adapter;
        this.isGrid = isGrid;
        this.onHoldRelease = onHoldRelease;
    }

    @Override
    public void clearView(@NotNull RecyclerView recyclerView, @NotNull RecyclerView.ViewHolder viewHolder) {
        // clearView runs after the recover animation, so the translation is 0 by now: the displacement recorded
        // while the item was active (onChildDraw) tells a hold from a drag
        float slop = 16 * recyclerView.getResources().getDisplayMetrics().density;
        boolean still = !moved && maxDisp < slop;
        super.clearView(recyclerView, viewHolder);
        moved = false;
        maxDisp = 0f;
        if (dragHolder != null && viewHolder == dragHolder) {
            dragHolder = null;
            mAdapter.onDragActive(false);
        }
        if (still && onHoldRelease != null && !AdSlot.isAdViewType(viewHolder.getItemViewType()))
            onHoldRelease.accept(viewHolder);
    }

    @Override
    public int getMovementFlags(RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder) {
        if (AdSlot.isAdViewType(viewHolder.getItemViewType()))
            return 0;
        if (this.isGrid)
            return makeFlag(ItemTouchHelper.ACTION_STATE_DRAG,
                    ItemTouchHelper.DOWN | ItemTouchHelper.UP | ItemTouchHelper.START | ItemTouchHelper.END);
        else
            return makeFlag(ItemTouchHelper.ACTION_STATE_DRAG,
                    ItemTouchHelper.DOWN | ItemTouchHelper.UP);
    }

    @Override
    public boolean isLongPressDragEnabled() {
        return true;
    }

    @Override
    public boolean canDropOver(@NotNull RecyclerView recyclerView, @NotNull RecyclerView.ViewHolder current,
                               @NotNull RecyclerView.ViewHolder target) {
        // Dragging over the ad must not displace it.
        return !AdSlot.isAdViewType(target.getItemViewType());
    }

    @Override
    public boolean onMove(RecyclerView recyclerView, RecyclerView.ViewHolder source,
                          RecyclerView.ViewHolder target) {
        dragFrom = source.getAdapterPosition();
        dragTo = target.getAdapterPosition();
        mOrderChanged = true;
        moved = true;
        return true;
    }

    @Override
    public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
        super.onSelectedChanged(viewHolder, actionState);

        if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
            moved = false;
            maxDisp = 0f;
            dragHolder = viewHolder;
            mAdapter.onDragActive(true);
        }
        if (prevState == ItemTouchHelper.ACTION_STATE_DRAG && actionState == ItemTouchHelper.ACTION_STATE_IDLE && mOrderChanged) {
            try {
                Log.i("Drag", "Drag from:" + (dragFrom) + " to:" + (dragTo));
                mAdapter.onItemMove(dragFrom, dragTo);
            } catch (Exception ex) {
            }
            mOrderChanged = false;
        }
        prevState = actionState;
    }

    @Override
    public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {
    }

    @Override
    public int interpolateOutOfBoundsScroll(RecyclerView recyclerView, int viewSize, int viewSizeOutOfBounds, int totalSize, long msSinceStartScroll) {
        final int direction = (int) Math.signum(viewSizeOutOfBounds);
        return 10 * direction;
    }

    @Override
    public void onChildDraw(@NotNull Canvas c, @NotNull RecyclerView recyclerView,
                            @NotNull RecyclerView.ViewHolder viewHolder, float dX, float dY,
                            int actionState, boolean isCurrentlyActive) {
        // recorded before the bounds check below, which may skip the drawing
        if (isCurrentlyActive && actionState == ItemTouchHelper.ACTION_STATE_DRAG)
            maxDisp = Math.max(maxDisp, (float) Math.hypot(dX, dY));
        float topY = viewHolder.itemView.getTop() + dY;
        float bottomY = topY + viewHolder.itemView.getHeight();

        // Only redraw child if it is inbounds of view
        if (topY > 0 && bottomY < recyclerView.getHeight()) {
            super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive);
        }
    }
}
