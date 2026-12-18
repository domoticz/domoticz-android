package nl.hnogames.domoticz.ui.device.range

/** One row of the range editor as typed: [fromText] and [toText] may use a decimal comma. */
data class RangeRow(val fromText: String, val toText: String, val argb: Int)

/** What is wrong with a row. */
enum class RangeError { FROM_INVALID, TO_INVALID, FROM_EQUALS_TO }

/** Outcome of [RangeValidator.validate]. */
sealed class RangeValidation {
    /** All rows are fine; [stops] are sorted (ascending by from, or descending for a descending list). Empty means "clear". */
    data class Valid(val stops: List<RangeStop>) : RangeValidation()

    /** [rowErrors] by row index; [mixedDirection] when rows run both up and down. */
    data class Invalid(val rowErrors: Map<Int, Set<RangeError>>, val mixedDirection: Boolean) : RangeValidation()
}

/** Validates the rows of the range editor. Overlaps and gaps are allowed. */
object RangeValidator {
    /** A finite number, with a decimal comma allowed; null when [text] is none. */
    @JvmStatic
    fun parseNumber(text: String?): Double? {
        val s = text?.trim() ?: return null
        if (!PLAIN_NUMBER.matches(s)) return null
        return s.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    // plain decimal numbers only: toDouble would also take "5f", "5d", "NaN" and hex floats
    private val PLAIN_NUMBER = Regex("-?\\d*[.,]?\\d+([eE][+-]?\\d+)?")

    /** The rows that are complete enough to draw (both numbers valid and different), in row order; for a live preview. */
    @JvmStatic
    fun drawable(rows: List<RangeRow>): List<RangeStop> = rows.mapNotNull { row ->
        val from = parseNumber(row.fromText)
        val to = parseNumber(row.toText)
        if (from == null || to == null || from == to) null else RangeStop(from, to, row.argb)
    }

    @JvmStatic
    fun validate(rows: List<RangeRow>): RangeValidation {
        val errors = HashMap<Int, Set<RangeError>>()
        val stops = ArrayList<RangeStop>()
        var up = false
        var down = false
        rows.forEachIndexed { i, row ->
            val from = parseNumber(row.fromText)
            val to = parseNumber(row.toText)
            val e = LinkedHashSet<RangeError>()
            if (from == null) e.add(RangeError.FROM_INVALID)
            if (to == null) e.add(RangeError.TO_INVALID)
            if (from != null && to != null) {
                if (from == to) e.add(RangeError.FROM_EQUALS_TO) else {
                    if (to > from) up = true else down = true
                    stops.add(RangeStop(from, to, row.argb))
                }
            }
            if (e.isNotEmpty()) errors[i] = e
        }
        val mixed = up && down
        if (errors.isNotEmpty() || mixed) return RangeValidation.Invalid(errors, mixed)
        return RangeValidation.Valid(if (down) stops.sortedByDescending { it.from } else stops.sortedBy { it.from })
    }
}
