package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticz.ui.device.color.ColorValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId

class LogFormatterTest {
    private val zone = ZoneId.of("UTC")
    private val names = listOf("Off", "Low", "Mid", "High")

    private fun f(status: String?, data: String? = null, color: String? = null, user: String? = "bob", date: String? = "2024-03-05 12:30:00", levels: List<String>? = null) =
        LogFormatter.format(status, data, color, user, date, zone, levels)

    @Test
    fun onAndOffAnyCase() {
        assertEquals(UiText.Res(R.string.button_state_on), f("On").title)
        assertEquals(UiText.Res(R.string.button_state_on), f("ON").title)
        assertEquals(UiText.Res(R.string.button_state_off), f("off").title)
    }

    @Test
    fun setLevelWithAndWithoutPercent() {
        assertEquals(UiText.Res(R.string.history_set_level, 45), f("Set Level: 45 %").title)
        assertEquals(UiText.Res(R.string.history_set_level, 45), f("Set Level: 45").title)
    }

    @Test
    fun selectorLevelUsesTheNameAtLevelDividedByTen() {
        assertEquals(UiText.Raw("Mid"), f("Set Level: 20 %", levels = names).title)
        assertEquals(UiText.Raw("Off"), f("Set Level: 0 %", levels = names).title)
        // beyond the names: the generic text
        assertEquals(UiText.Res(R.string.history_set_level, 90), f("Set Level: 90 %", levels = names).title)
    }

    @Test
    fun rgbColourJson() {
        val e = f("Set Color!", color = """{"m":3,"t":0,"r":255,"g":0,"b":0,"cw":0,"ww":0}""")
        assertEquals(ColorValue.Rgb(0xFFFF0000.toInt()), e.color)
        assertEquals(UiText.Res(R.string.color_name_red), e.title)
    }

    @Test
    fun kelvinColourJsonInData() {
        val e = f("Set Color!", data = """{"m":2,"t":255}""")
        assertEquals(ColorValue.Kelvin(100), e.color)
        assertEquals(UiText.Res(R.string.color_name_warm_white), e.title)
    }

    @Test
    fun plainTextIsRaw() {
        val e = f("Hello world", data = "not json")
        assertEquals(UiText.Raw("Hello world"), e.title)
        assertNull(e.color)
    }

    @Test
    fun blankUserIsNull() {
        assertNull(f("On", user = "  ").user)
        assertNull(f("On", user = null).user)
        assertEquals("bob", f("On").user)
    }

    @Test
    fun dateParsedInTheZoneOrKeptRaw() {
        assertEquals(1709641800000L, f("On").epochMillis)
        assertEquals(1709641800000L - 3600_000L, LogFormatter.format("On", null, null, null, "2024-03-05 12:30:00", ZoneId.of("Europe/Amsterdam"), null).epochMillis)
        val bad = f("On", date = "yesterday")
        assertNull(bad.epochMillis)
        assertEquals("yesterday", bad.rawDate)
        assertNotNull(f("On", date = null).rawDate)
        assertNull(f("On", date = null).epochMillis)
    }
}
