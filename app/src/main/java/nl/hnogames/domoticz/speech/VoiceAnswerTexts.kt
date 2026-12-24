package nl.hnogames.domoticz.speech

import android.content.Context
import nl.hnogames.domoticz.R
import java.text.NumberFormat
import java.util.Locale

/** The words of an answer; numbers are written as the display [Locale] does, units are the server's. */
object VoiceAnswerTexts {
    fun value(ctx: Context, value: VoiceReading.Value, locale: Locale): String {
        val format = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 3 }
        return value.parts.withIndex().joinToString(", ") { (i, part) ->
            when (part) {
                is VoicePart.Text -> part.text
                is VoicePart.State -> ctx.getString(
                    when (part.state) {
                        VoiceStatus.ON -> R.string.speech_ask_on
                        VoiceStatus.OFF -> R.string.speech_ask_off
                        VoiceStatus.OPEN -> R.string.speech_ask_open
                        VoiceStatus.CLOSED -> R.string.speech_ask_closed
                    }
                )
                is VoicePart.Number -> {
                    val unit = part.unit
                    val text = format.format(part.value) +
                        if (unit.isEmpty() || unit == "%" || unit.startsWith("°")) unit else " $unit"
                    when {
                        part.quantity == VoiceQuantity.HUMIDITY && i > 0 -> ctx.getString(R.string.speech_ask_humidity_value, text)
                        part.quantity == VoiceQuantity.SETPOINT -> ctx.getString(R.string.speech_ask_setpoint_value, text)
                        else -> text
                    }
                }
            }
        }
    }

    fun age(ctx: Context, minutes: Long): String {
        val (plural, count) = when {
            minutes < 120 -> R.plurals.speech_ask_age_minutes to minutes
            minutes < 48 * 60 -> R.plurals.speech_ask_age_hours to minutes / 60
            else -> R.plurals.speech_ask_age_days to minutes / (24 * 60)
        }
        val n = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return ctx.resources.getQuantityString(plural, n, n)
    }
}
