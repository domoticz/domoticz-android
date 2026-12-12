package nl.hnogames.domoticz.ui.device.color

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorLightStateTest {
    @Test
    fun startsEmpty() {
        val s = ColorLightState(SavedStateHandle())
        assertNull(s.staged)
        assertNull(s.brightness)
        assertNull(s.whiteTab)
        assertFalse(s.askingPasscode)
    }

    @Test
    fun stagedValueAndBrightnessSurviveARebuiltViewModel() {
        val first = SavedStateHandle()
        ColorLightState(first).apply {
            staged = ColorValue.Rgb(0xFF102030.toInt())
            brightness = 35
        }
        val again = ColorLightState(SavedStateHandle(first.keys().associateWith { first.get<Any>(it) }))
        assertEquals(ColorValue.Rgb(0xFF102030.toInt()), again.staged)
        assertEquals(35, again.brightness)
    }

    @Test
    fun restoredFromSavedValues() {
        val s = ColorLightState(
            SavedStateHandle(mapOf("stagedKind" to 1, "staged" to 42, "brightness" to 60, "askingPasscode" to true))
        )
        assertEquals(ColorValue.Kelvin(42), s.staged)
        assertEquals(60, s.brightness)
        assertTrue(s.askingPasscode)
    }

    @Test
    fun clearingTheStagedValue() {
        val s = ColorLightState(SavedStateHandle())
        s.staged = ColorValue.Kelvin(3)
        s.staged = null
        assertNull(s.staged)
    }

    @Test
    fun onlyTheFlagIsKeptForThePasscode() {
        val h = SavedStateHandle()
        ColorLightState(h).askingPasscode = true
        assertEquals(setOf("askingPasscode"), h.keys())
    }
}
