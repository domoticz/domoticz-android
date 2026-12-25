package nl.hnogames.domoticz.ui.routines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutineTextsTest {
    @Test fun anImportedNameCannotHideDirectionOverrides() {
        assertEquals("Lamp ⟨U+202E⟩ffo", RoutineTexts.shown("Lamp \u202Effo"))
    }

    @Test fun aPlainNameIsKeptAndNoNameIsNull() {
        assertEquals("Movie night", RoutineTexts.shown("Movie night"))
        assertNull(RoutineTexts.shown("  "))
        assertNull(RoutineTexts.shown(null))
    }
}
