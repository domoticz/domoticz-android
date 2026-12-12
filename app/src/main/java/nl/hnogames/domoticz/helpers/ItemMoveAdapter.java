package nl.hnogames.domoticz.helpers;

public interface ItemMoveAdapter {
    void onItemDismiss(int position, int direction);

    boolean onItemMove(int fromPosition, int toPosition);

    /**
     * A custom-sort drag started (true) or ended, after the item has settled (false). An adapter defers changes that
     * shift positions (an ad insert) while it runs.
     */
    default void onDragActive(boolean active) {
    }

    /**
     * A tile's sideways level drag is claimed. The touch helper then must not start a reorder from a late long press.
     */
    default boolean isFillDragActive() {
        return false;
    }
}
