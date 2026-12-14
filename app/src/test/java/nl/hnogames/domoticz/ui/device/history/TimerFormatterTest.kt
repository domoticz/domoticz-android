package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class TimerFormatterTest {
    private fun spec(
        type: Int = 2, time: String? = "07:30", days: Int = 0x80, mDay: Int = 0, month: Int = 0, occurrence: Int = 0, cmd: Int = 0,
        level: Int = 0, color: String? = null, random: Boolean = false, date: String? = null, active: Boolean = true
    ) = TimerSpec(type, time, days, mDay, month, occurrence, cmd, level, color, random, date, active)

    private fun row(t: TimerSpec, l: Locale = Locale.US, dimmer: Boolean = false, levelNames: List<String>? = null) =
        TimerFormatter.format(t, l, dimmer, { null }, levelNames)

    @Test
    fun selectorTimerShowsTheLevelName() {
        val names = listOf("Off", "TV", "Music")
        assertEquals(UiText.Raw("Music"), row(spec(level = 20), levelNames = names).action)
        // no name at that index, level 0 or no names: the usual action
        assertEquals(UiText.Res(R.string.button_state_on), row(spec(level = 90), levelNames = names).action)
        assertEquals(UiText.Res(R.string.button_state_on), row(spec(level = 0), levelNames = names).action)
        assertEquals(UiText.Res(R.string.button_state_on), row(spec(level = 20)).action)
        assertEquals(UiText.Res(R.string.button_state_off), row(spec(level = 20, cmd = 1), levelNames = names).action)
    }

    @Test
    fun clockTypeTitleIsTheTime() {
        assertEquals(UiText.Raw("07:30"), row(spec()).title)
    }

    @Test
    fun sunTypesShowTheLabelAndANonZeroOffset() {
        val labels = mapOf(
            0 to R.string.timer_before_sunrise, 1 to R.string.timer_after_sunrise, 3 to R.string.timer_before_sunset,
            4 to R.string.timer_after_sunset, 14 to R.string.before_sun_at_south, 15 to R.string.after_sun_at_south,
            16 to R.string.before_civil_twilight_start, 19 to R.string.after_civil_twilight_end,
            20 to R.string.before_nautical_twilight_start, 23 to R.string.after_nautical_twilight_end,
            24 to R.string.before_austronomical_twilight_start, 27 to R.string.after_austronomical_twilight_end
        )
        for ((type, res) in labels) {
            assertEquals(UiText.Res(res), row(spec(type = type, time = "00:00")).title)
            assertEquals(UiText.Join(listOf(UiText.Res(res), UiText.Raw("00:30")), " "), row(spec(type = type, time = "00:30")).title)
        }
    }

    @Test
    fun theLabelsOfTheOtherTypes() {
        assertEquals(UiText.Res(R.string.odd_day_numbers), row(spec(type = 6)).schedule)
        assertEquals(UiText.Res(R.string.even_day_numbers), row(spec(type = 7)).schedule)
        // the week types also check the days mask, so the days are shown too
        assertEquals(
            UiText.Join(listOf(UiText.Res(R.string.odd_week_numbers), UiText.Res(R.string.timer_every_days)), " "),
            row(spec(type = 8)).schedule
        )
        assertEquals(
            UiText.Join(listOf(UiText.Res(R.string.even_week_numbers), UiText.Raw("Mon")), " "),
            row(spec(type = 9, days = 0x01)).schedule
        )
        // no days selected: the label alone, without a trailing space
        assertEquals(UiText.Res(R.string.odd_week_numbers), row(spec(type = 8, days = 0)).schedule)
        assertEquals(UiText.Res(R.string.even_week_numbers), row(spec(type = 9, days = 0)).schedule)
        assertEquals(UiText.Res(R.string.notapplicable), UiText.Res(TimerTypes.label(99)))
        assertEquals(UiText.Res(R.string.timer_fixed), UiText.Res(TimerTypes.label(5)))
    }

    @Test
    fun daySpecialCases() {
        assertEquals(UiText.Res(R.string.timer_every_days), row(spec(days = 0x80)).schedule)
        assertEquals(UiText.Res(R.string.timer_every_days), row(spec(days = 0x7F)).schedule)
        assertEquals(UiText.Res(R.string.timer_working_days), row(spec(days = 0x100)).schedule)
        assertEquals(UiText.Res(R.string.timer_working_days), row(spec(days = 0x1F)).schedule)
        assertEquals(UiText.Res(R.string.timer_weekend), row(spec(days = 0x200)).schedule)
        assertEquals(UiText.Res(R.string.timer_weekend), row(spec(days = 0x60)).schedule)
    }

    @Test
    fun customMaskStartsAtTheFirstDayOfTheWeek() {
        val mask = 0x01 or 0x04 or 0x40 // Mon, Wed, Sun
        assertEquals(UiText.Raw("Sun, Mon, Wed"), row(spec(days = mask), Locale.US).schedule)
        assertEquals(UiText.Raw("Mon, Wed, Sun"), row(spec(days = mask), Locale.UK).schedule)
    }

    @Test
    fun monthly() {
        assertEquals(UiText.Res(R.string.timer_month_day, 15), row(spec(type = 10, mDay = 15)).schedule)
        assertEquals(
            UiText.Res(R.string.timer_month_weekday, UiText.Res(R.string.last), UiText.Raw("Fri")),
            row(spec(type = 11, occurrence = 5, days = 0x10)).schedule
        )
        assertEquals(UiText.Res(R.string.first), (row(spec(type = 11, occurrence = 1, days = 1)).schedule as UiText.Res).args[0])
    }

    private fun yearlyText(l: Locale, pattern: String? = null) =
        TimerFormatter.format(spec(type = 12, month = 3, mDay = 5), l, false, { pattern }).schedule

    @Test
    fun yearlyWithoutPlatformPatternNeverLeavesLiterals() {
        for (l in listOf(Locale.forLanguageTag("pt-BR"), Locale.forLanguageTag("ru"), Locale.forLanguageTag("bg"), Locale.forLanguageTag("uk"))) {
            val text = ((yearlyText(l) as UiText.Res).args[0] as UiText.Raw).text
            assertFalse("$l: $text", text.contains('\'') || text.endsWith(" de") || text.endsWith("г."))
        }
        assertEquals(UiText.Res(R.string.timer_year_day, UiText.Raw("5 mar.")), yearlyText(Locale.forLanguageTag("pt-BR")))
        assertEquals(UiText.Res(R.string.timer_year_day, UiText.Raw("05.03.")), yearlyText(Locale.GERMANY))
        assertEquals(UiText.Res(R.string.timer_year_day, UiText.Raw("03/05")), yearlyText(Locale.JAPAN))
    }

    @Test
    fun yearlyWithProvidedPattern() {
        assertEquals(UiText.Res(R.string.timer_year_day, UiText.Raw("5 de mar.")), yearlyText(Locale.forLanguageTag("pt-BR"), "d 'de' MMM"))
        assertEquals(UiText.Res(R.string.timer_year_day, UiText.Raw("5 мар.")), yearlyText(Locale.forLanguageTag("ru"), "d MMM"))
        assertEquals(UiText.Res(R.string.timer_year_day, UiText.Raw("5. März")), yearlyText(Locale.GERMANY, "d. MMM"))
        assertEquals(UiText.Res(R.string.timer_year_day, UiText.Raw("3月5日")), yearlyText(Locale.JAPAN, "M月d日"))
        // a pattern that does not compile falls back to the stripped one
        assertEquals(UiText.Res(R.string.timer_year_day, UiText.Raw("Mar 5")), yearlyText(Locale.US, "bad {"))
    }

    @Test
    fun yearly() {
        assertEquals(UiText.Res(R.string.timer_year_day, UiText.Raw("Mar 5")), row(spec(type = 12, month = 3, mDay = 5), Locale.US).schedule)
        assertEquals(UiText.Res(R.string.timer_year_day, UiText.Raw("5 Mar")), row(spec(type = 12, month = 3, mDay = 5), Locale.UK).schedule)
        assertEquals(UiText.Res(R.string.timer_year_day, UiText.Raw("Feb 29")), row(spec(type = 12, month = 2, mDay = 29), Locale.US).schedule)
        assertEquals(
            UiText.Res(R.string.timer_year_weekday, UiText.Res(R.string.second), UiText.Raw("Tue"), UiText.Raw("March")),
            row(spec(type = 13, month = 3, occurrence = 2, days = 0x02), Locale.US).schedule
        )
    }

    @Test
    fun fixedDateInBothFormats() {
        val expected = UiText.Raw("Mar 5, 2024")
        assertEquals(expected, row(spec(type = 5, date = "2024-03-05")).schedule)
        assertEquals(expected, row(spec(type = 5, date = "03-05-2024")).schedule)
        assertEquals(UiText.Raw("garbage"), row(spec(type = 5, date = "garbage")).schedule)
    }

    @Test
    fun theDateOfANonFixedTimerIsIgnored() {
        assertEquals(UiText.Res(R.string.timer_every_days), row(spec(type = 2, date = "2024-03-05")).schedule)
        assertEquals(UiText.Res(R.string.odd_day_numbers), row(spec(type = 6, date = "2024-03-05")).schedule)
    }

    @Test
    fun actions() {
        assertEquals(UiText.Res(R.string.button_state_off), row(spec(cmd = 1, level = 50)).action)
        assertEquals(UiText.Res(R.string.button_state_on), row(spec(cmd = 0)).action)
        assertEquals(UiText.Res(R.string.button_state_on), row(spec(cmd = 0, level = 50), dimmer = false).action)
        assertEquals(UiText.Res(R.string.history_set_level, 50), row(spec(cmd = 0, level = 50), dimmer = true).action)
        assertEquals(UiText.Res(R.string.button_state_on), row(spec(cmd = 0, level = 0), dimmer = true).action)
        assertEquals(
            UiText.Res(R.string.color_name_red),
            row(spec(cmd = 0, level = 50, color = """{"m":3,"t":0,"r":255,"g":0,"b":0,"cw":0,"ww":0}"""), dimmer = true).action
        )
    }

    @Test
    fun randomAndInactive() {
        assertTrue(row(spec(random = true)).random)
        assertFalse(row(spec()).random)
        assertFalse(row(spec(active = false)).active)
        assertTrue(row(spec()).active)
    }
}
