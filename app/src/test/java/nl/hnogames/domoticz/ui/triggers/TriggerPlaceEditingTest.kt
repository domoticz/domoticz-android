package nl.hnogames.domoticz.ui.triggers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TriggerPlaceEditingTest {
    private val e = TriggerPlaceEditing

    @Test fun anOldRadiusOutsideTheScaleIsClampedForDisplayOnly() {
        assertEquals(TriggerAddPlace.SLIDER_MAX, e.displayPosition(12000))
        assertEquals(0, e.displayPosition(10))
        assertEquals(0, e.displayPosition(-5))
        assertEquals(TriggerAddPlace.defaultPosition, e.displayPosition(null))
        assertEquals(TriggerAddPlace.defaultPosition, e.displayPosition(TriggerRadius.DEFAULT))
    }

    @Test fun theSliderWritesNothingWhenItEndsWhereItStarted() {
        // an old radius is kept when the user lets go of the slider without moving it
        assertNull(e.slideEdit(12000, TriggerAddPlace.SLIDER_MAX))
        assertNull(e.slideEdit(10, 0))
        assertNull(e.slideEdit(400, TriggerAddPlace.defaultPosition))
        assertNull(e.slideEdit(null, TriggerAddPlace.defaultPosition))
    }

    @Test fun theSliderWritesTheRadiusOfTheNewPosition() {
        val edit = e.slideEdit(400, TriggerAddPlace.defaultPosition + 100)
        assertEquals(TriggerEdit.SetRadius(TriggerAddPlace.metresAt(TriggerAddPlace.defaultPosition + 100)), edit)
        assertEquals(TriggerEdit.SetRadius(TriggerAddPlace.metresAt(999)), e.slideEdit(12000, 999))
        assertEquals(TriggerEdit.SetRadius(TriggerRadius.MIN), e.slideEdit(400, 0))
    }

    @Test fun aTypedRadiusIsWrittenOnlyWhenItChangesAndIsInRange() {
        assertEquals(TriggerEdit.SetRadius(437), e.radiusEdit(400, 437))
        assertNull(e.radiusEdit(437, 437))
        assertNull(e.radiusEdit(400, 49))
        assertNull(e.radiusEdit(400, 10001))
        // a stored radius outside the range is replaced by an allowed typed one
        assertEquals(TriggerEdit.SetRadius(10000), e.radiusEdit(12000, 10000))
    }
}
