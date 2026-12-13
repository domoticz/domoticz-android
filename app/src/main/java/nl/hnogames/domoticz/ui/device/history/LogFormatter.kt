package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceJson
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticz.ui.device.color.ColorNames
import nl.hnogames.domoticz.ui.device.color.ColorValue
import nl.hnogames.domoticzapi.Containers.SwitchLogInfo
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One row of a switch log, ready to show. [epochMillis] is null when [rawDate] did not parse. */
data class LogEntry(
    val epochMillis: Long?,
    val rawDate: String,
    val title: UiText,
    val user: String?,
    val color: ColorValue?,
    /** The server idx of the row, when it has one. */
    val idx: Int? = null
)

object LogFormatter {
    private val DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)
    private val SET_LEVEL = Regex("""Set Level:\s*(\d+)\s*%?""", RegexOption.IGNORE_CASE)

    fun format(row: SwitchLogInfo, zone: ZoneId, levelNames: List<String>?): LogEntry =
        format(row.status, row.data, row.color, row.user, row.date, zone, levelNames, row.idx)

    /**
     * Title rules, in order: On and Off; "Set Level: n %" (the selector name at index n / 10 when [levelNames] has one,
     * as the selector card does, else "Level n%"); a colour (the Color value, or Data holding colour JSON) named by [ColorNames];
     * anything else as is. The colour is also kept in [LogEntry.color].
     */
    fun format(status: String?, data: String?, colorJson: String?, user: String?, date: String?, zone: ZoneId, levelNames: List<String>?, idx: Int? = null): LogEntry {
        val color = colorOf(colorJson) ?: colorOf(data)
        val text = status?.trim().orEmpty().ifEmpty { data?.trim().orEmpty() }
        val level = SET_LEVEL.matchEntire(text)?.groupValues?.get(1)?.toIntOrNull()
        val title: UiText = when {
            text.equals("On", true) -> UiText.Res(R.string.button_state_on)
            text.equals("Off", true) -> UiText.Res(R.string.button_state_off)
            level != null -> levelNames?.getOrNull(level / 10)?.let { UiText.Raw(it) } ?: UiText.Res(R.string.history_set_level, level)
            color != null -> UiText.Res(ColorNames.of(color))
            else -> UiText.Raw(text)
        }
        val raw = date.orEmpty()
        val millis = try {
            LocalDateTime.parse(raw.trim(), DATE).atZone(zone).toInstant().toEpochMilli()
        } catch (e: Exception) {
            null
        }
        return LogEntry(millis, raw, title, user?.takeIf { it.isNotBlank() }, color, idx)
    }

    internal fun colorOf(json: String?): ColorValue? {
        val s = json?.trim()
        if (s.isNullOrEmpty() || !s.startsWith("{")) return null
        val j = try { JSONObject().put("Color", JSONObject(s)) } catch (e: Exception) { return null }
        return ColorValue.of(DeviceJson.lampColor(j), DeviceJson.lampKelvin(j))
    }
}
