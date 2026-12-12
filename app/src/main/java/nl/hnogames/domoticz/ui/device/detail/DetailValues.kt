package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.UiText

/**
 * One label/value row of the VALUES section. [value] is the text to show; when [epochMillis] is set the row is a time and
 * the view shows it relative to now (a locale date-time once it is old) instead of [value].
 */
data class DetailRow(val label: UiText, val value: UiText, val epochMillis: Long? = null)

/** The rows of the VALUES section of the detail sheet. Pure, so it is tested on the JVM. */
object DetailValues {
    /** A status longer than this is shown whole as a row: the header cuts it off after three lines. */
    private const val LONG_STATUS = 60

    private const val BATTERY_UNIT_PERCENT = "%"

    /**
     * Every secondary value as a row, then the full status when it is long or has several parts, then hardware, the idx, last update,
     * battery and signal when the device reports them. Empty when there is nothing to show.
     */
    @JvmStatic
    fun rows(model: DeviceUiModel): List<DetailRow> = buildList {
        val shown = headerTexts(model.status, model.family)
        model.secondary.mapNotNullTo(this) { text -> secondaryRow(text)?.takeUnless { isImpliedByHeader(it, shown) } }
        zoneStateRow(model)?.let { add(it) }
        statusRow(model)?.let { add(it) }
        val meta = model.meta
        if (meta.hardwareName.isNotBlank()) add(DetailRow(UiText.Res(R.string.hardware), UiText.Raw(meta.hardwareName)))
        add(DetailRow(UiText.Res(R.string.idx), UiText.Raw(model.key.idx.toString())))
        meta.lastUpdateMillis?.let { add(DetailRow(UiText.Res(R.string.last_update), UiText.Raw(""), it)) }
        meta.battery?.let { add(DetailRow(UiText.Res(R.string.battery_level), UiText.Raw("$it $BATTERY_UNIT_PERCENT"))) }
        meta.signal?.let { add(DetailRow(UiText.Res(R.string.signal_level), UiText.Raw(it.toString()))) }
    }

    /** The texts the header already shows: the Data parts of a Raw status, the value of a Labeled one. */
    private fun headerTexts(status: UiText, family: DeviceFamily): Set<String> = when (status) {
        is UiText.Raw -> if (family == DeviceFamily.TEXT) setOf(status.text) else status.text.split(", ").filter { it.isNotBlank() }.toSet()
        is UiText.Labeled -> ((status.value as? UiText.Raw)?.text)?.let { setOf(it) } ?: emptySet()
        else -> emptySet()
    }

    /** Labels the Data header itself implies (temperature, humidity, barometer): only those rows can repeat it. */
    private val HEADER_LABELS = setOf(R.string.temp, R.string.humidity, R.string.pressure)

    private fun isImpliedByHeader(row: DetailRow, shown: Set<String>): Boolean {
        val label = row.label as? UiText.Res ?: return false
        val value = row.value as? UiText.Raw ?: return false
        return label.id in HEADER_LABELS && value.text in shown
    }

    private fun secondaryRow(text: UiText): DetailRow? = when (text) {
        is UiText.Labeled -> DetailRow(text.label, text.value)
        // the wind direction is "label value" joined with a space
        is UiText.Join -> if (text.parts.size == 2 && text.separator == " ") DetailRow(text.parts[0], text.parts[1])
        else DetailRow(UiText.Res(R.string.data), text)
        // the forecast is a bare text
        is UiText.Raw -> if (text.text.isBlank()) null else DetailRow(UiText.Res(R.string.detail_forecast), text)
        else -> DetailRow(UiText.Res(R.string.data), text)
    }

    /** The mode of an evohome heating zone (Auto, PermanentOverride, ...) by its localized name. */
    private fun zoneStateRow(model: DeviceUiModel): DetailRow? {
        val state = model.evohomeZoneState?.takeIf { model.isEvohomeZone && it.isNotBlank() } ?: return null
        return DetailRow(UiText.Res(R.string.status), UiText.ArrayMapped(R.array.evohome_zone_states, R.array.evohome_zone_state_names, state))
    }

    /** The whole Data text, one part per line, for a sensor whose header would show it cut off or in one run. */
    private fun statusRow(model: DeviceUiModel): DetailRow? {
        val status = model.status as? UiText.Raw ?: return null
        // a text sensor keeps its text as it is: a comma in it is not a separator
        if (model.family == DeviceFamily.TEXT) {
            return if (status.text.length > LONG_STATUS) DetailRow(UiText.Res(R.string.data), status) else null
        }
        val parts = status.text.split(", ").filter { it.isNotBlank() }
        if (parts.size < 2 && status.text.length <= LONG_STATUS) return null
        return DetailRow(UiText.Res(R.string.data), UiText.Raw(parts.joinToString("\n")))
    }
}
