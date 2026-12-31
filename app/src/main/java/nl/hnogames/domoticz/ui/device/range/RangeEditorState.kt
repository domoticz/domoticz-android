package nl.hnogames.domoticz.ui.device.range

/** The rows of the range editor, with a dirty flag against the rows it started with. Pure Kotlin, so it runs as a JVM test. */
class RangeEditorState(initial: List<RangeStop>) {
    private val start: List<RangeRow> = initial.map { rowOf(it) }
    private val _rows = start.toMutableList()

    val rows: List<RangeRow> get() = _rows.toList()

    /** True when the rows differ from the initial ones. */
    val dirty: Boolean get() = _rows != start

    /** Adds a row after the last one: it starts at the last row's `to`, has the same width and the default colour. */
    fun add() {
        val last = _rows.lastOrNull()
        val lastFrom = last?.let { RangeValidator.parseNumber(it.fromText) }
        val lastTo = last?.let { RangeValidator.parseNumber(it.toText) }
        val from = lastTo ?: 0.0
        val width = if (lastFrom != null && lastTo != null && lastFrom != lastTo) lastTo - lastFrom else DEFAULT_WIDTH
        _rows.add(RangeRow(RangeBars.formatNumber(from), RangeBars.formatNumber(from + width), NEW_COLOR))
    }

    fun remove(index: Int) {
        if (index in _rows.indices) _rows.removeAt(index)
    }

    /** Puts a removed row back at its old place. */
    fun insert(index: Int, row: RangeRow) {
        _rows.add(index.coerceIn(0, _rows.size), row)
    }

    fun update(index: Int, row: RangeRow) {
        if (index in _rows.indices) _rows[index] = row
    }

    /** The validated, sorted stops of the rows (or the errors). */
    fun payload(): RangeValidation = RangeValidator.validate(_rows)

    companion object {
        const val NEW_COLOR: Int = 0xFF66BB6A.toInt()
        private const val DEFAULT_WIDTH = 10.0

        private fun rowOf(s: RangeStop) = RangeRow(RangeBars.formatNumber(s.from), RangeBars.formatNumber(s.to), s.argb)
    }
}
