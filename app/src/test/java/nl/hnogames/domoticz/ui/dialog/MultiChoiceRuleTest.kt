package nl.hnogames.domoticz.ui.dialog

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiChoiceRuleTest {
    @Test fun noMinimumAllowsEmpty() = assertTrue(MultiChoiceRule.canConfirm(booleanArrayOf(false, false), 0))

    @Test fun belowMinimumBlocks() {
        assertFalse(MultiChoiceRule.canConfirm(booleanArrayOf(false, false, false), 1))
        assertFalse(MultiChoiceRule.canConfirm(booleanArrayOf(true, false, false), 2))
        assertFalse(MultiChoiceRule.canConfirm(BooleanArray(0), 1))
    }

    @Test fun atOrAboveMinimumConfirms() {
        assertTrue(MultiChoiceRule.canConfirm(booleanArrayOf(false, true), 1))
        assertTrue(MultiChoiceRule.canConfirm(booleanArrayOf(true, true, false), 2))
        assertTrue(MultiChoiceRule.canConfirm(booleanArrayOf(true, true, true), 2))
    }
}
