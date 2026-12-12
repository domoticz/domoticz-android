package nl.hnogames.domoticz.ui.dialog

/** One row of the device picker. */
data class DevicePickerRow(val idx: Int, val name: String, val type: String)

/** Pure filtering for [DevicePickerDialog]. */
object DevicePickerFilter {
    /** Rows whose name contains [query] (case-insensitive) or whose idx equals/starts with the digits typed; a blank query keeps all. */
    fun filter(rows: List<DevicePickerRow>, query: String): List<DevicePickerRow> {
        val q = query.trim()
        if (q.isEmpty()) return rows
        return rows.filter { it.name.contains(q, ignoreCase = true) || it.idx.toString().startsWith(q) }
    }
}
