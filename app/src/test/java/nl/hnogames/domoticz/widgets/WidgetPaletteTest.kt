package nl.hnogames.domoticz.widgets

import androidx.appcompat.app.AppCompatDelegate
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetPaletteTest {
    private val fallback = WidgetPalette(
        surface = 1, onSurface = 2, onSurfaceVariant = 3, tileOff = 4, iconOff = 5, tileOn = 6, iconOn = 7,
        levelFill = 8, levelTrack = 9, notice = 10
    )

    @Test
    fun nothingFromTheThemeGivesTheFallback() {
        assertEquals(fallback, WidgetPalette.select(WidgetPalette.Raw(), fallback))
    }

    @Test
    fun theThemeColoursWin() {
        val p = WidgetPalette.select(
            WidgetPalette.Raw(
                surfaceContainer = 101, surface = 102, onSurface = 103, onSurfaceVariant = 104,
                surfaceContainerHighest = 105, secondaryContainer = 106, primaryContainer = 107,
                onPrimaryContainer = 108, primary = 109, error = 110
            ),
            fallback
        )
        assertEquals(101, p.surface)
        assertEquals(103, p.onSurface)
        assertEquals(104, p.onSurfaceVariant)
        assertEquals(105, p.tileOff)
        assertEquals(104, p.iconOff)
        assertEquals(107, p.tileOn)
        assertEquals(108, p.iconOn)
        assertEquals(109, p.levelFill)
        assertEquals(105, p.levelTrack)
        assertEquals(110, p.notice)
    }

    @Test
    fun surfaceFallsBackToColorSurfaceThenTheFixedColour() {
        assertEquals(102, WidgetPalette.select(WidgetPalette.Raw(surface = 102), fallback).surface)
        assertEquals(1, WidgetPalette.select(WidgetPalette.Raw(), fallback).surface)
    }

    @Test
    fun tileOffFallsBackToTheSecondaryContainer() {
        val p = WidgetPalette.select(WidgetPalette.Raw(secondaryContainer = 106), fallback)
        assertEquals(106, p.tileOff)
        assertEquals(106, p.levelTrack)
    }

    @Test
    fun tileAndIconFollowTheState() {
        assertEquals(6, fallback.tile(true))
        assertEquals(4, fallback.tile(false))
        assertEquals(7, fallback.icon(true))
        assertEquals(5, fallback.icon(false))
    }

    private val systemDark = 0x21 // UI_MODE_NIGHT_YES | UI_MODE_TYPE_NORMAL
    private val systemLight = 0x11 // UI_MODE_NIGHT_NO | UI_MODE_TYPE_NORMAL

    @Test
    fun aFixedNightModeOverridesTheSystem() {
        assertEquals(0x21, WidgetTheme.uiModeFor(AppCompatDelegate.MODE_NIGHT_YES, systemLight, systemLight))
        assertEquals(0x11, WidgetTheme.uiModeFor(AppCompatDelegate.MODE_NIGHT_NO, systemDark, systemDark))
    }

    @Test
    fun followSystemTakesTheSystemNightBitsAndKeepsTheRest() {
        assertEquals(0x21, WidgetTheme.uiModeFor(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, systemLight, systemDark))
        assertEquals(0x11, WidgetTheme.uiModeFor(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, systemDark, systemLight))
        // the UI mode type (low bits) of the base stays
        assertEquals(0x23, WidgetTheme.uiModeFor(AppCompatDelegate.MODE_NIGHT_YES, 0x13, systemLight))
    }
}
