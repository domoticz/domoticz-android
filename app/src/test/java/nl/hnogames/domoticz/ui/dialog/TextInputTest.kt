package nl.hnogames.domoticz.ui.dialog

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextInputTest {
    @Test fun nonBlankRequired() {
        assertFalse(TextInput.isAcceptable(null, true))
        assertFalse(TextInput.isAcceptable("   ", true))
        assertTrue(TextInput.isAcceptable(" a ", true))
    }

    @Test fun anythingWhenNotRequired() {
        assertTrue(TextInput.isAcceptable(null, false))
        assertTrue(TextInput.isAcceptable("", false))
    }
}
