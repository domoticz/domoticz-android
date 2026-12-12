package nl.hnogames.domoticz.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SimpleItemTouchHelperCallbackTest {
    private static ItemMoveAdapter adapter(boolean fillDragActive) {
        return new ItemMoveAdapter() {
            @Override
            public void onItemDismiss(int position, int direction) {
            }

            @Override
            public boolean onItemMove(int fromPosition, int toPosition) {
                return false;
            }

            @Override
            public boolean isFillDragActive() {
                return fillDragActive;
            }
        };
    }

    @Test
    public void longPressDragIsEnabledWhenNoFillDragRuns() {
        assertTrue(new SimpleItemTouchHelperCallback(adapter(false)).isLongPressDragEnabled());
    }

    @Test
    public void longPressDragIsDisabledWhileAFillDragRuns() {
        assertFalse(new SimpleItemTouchHelperCallback(adapter(true)).isLongPressDragEnabled());
    }
}
