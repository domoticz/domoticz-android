package nl.hnogames.domoticz.ui.dialog

/** One row of the device picker; [pos] is the index in the source list (idx alone is not unique across devices and scenes). */
data class DevicePickerRow(val idx: Int, val name: String, val type: String, val pos: Int)

/** Pure filtering for [DevicePickerDialog]. */
object DevicePickerFilter {
    /** Rows whose name contains [query] (case-insensitive) or whose idx equals/starts with the digits typed; a blank query keeps all. */
    fun filter(rows: List<DevicePickerRow>, query: String): List<DevicePickerRow> {
        val q = query.trim()
        if (q.isEmpty()) return rows
        return rows.filter { it.name.contains(q, ignoreCase = true) || it.idx.toString().startsWith(q) }
    }

    /** The source item behind the tapped row at [position] in [shown]; looked up by [DevicePickerRow.pos], never by idx. Null when out of range. */
    fun <T> resolve(shown: List<DevicePickerRow>, position: Int, source: List<T>): T? =
        shown.getOrNull(position)?.let { source.getOrNull(it.pos) }
}
