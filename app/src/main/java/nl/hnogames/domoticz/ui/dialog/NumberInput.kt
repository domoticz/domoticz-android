package nl.hnogames.domoticz.ui.dialog

/**
 * Pure validation of the text of a number dialog: no Android types, so it is unit tested on the JVM.
 * The text is a signed whole number; [validate] also checks the range, an optional bound set by another value and
 * values that are not allowed.
 */
object NumberInput {

    /** Why a text is refused; the dialog maps each to its own message. */
    enum class Reason { INVALID, TOO_LOW, TOO_HIGH, NOT_BELOW, NOT_ABOVE, RESERVED }

    sealed class Result {
        data class Ok(val value: Int) : Result()
        data class Error(val reason: Reason) : Result()
    }

    /** The trimmed text as an Int, or null for empty text, a lone sign, non-digits (a '+' sign included) or a value outside the Int range. */
    @JvmStatic
    fun parse(text: CharSequence?): Int? {
        val t = text?.toString()?.trim().orEmpty()
        if (t.isEmpty()) return null
        val digits = if (t[0] == '-') t.substring(1) else t
        if (digits.isEmpty() || !digits.all { it in '0'..'9' }) return null
        return t.toIntOrNull()
    }

    /**
     * [text] as a number in [range]. [mustBeBelow] / [mustBeAbove] are the exclusive bounds that come from another value (the other
     * end of a min/max pair); [reserved] values are refused with [Reason.RESERVED]. Order of checks: parse, reserved, range, below, above.
     */
    @JvmStatic
    @JvmOverloads
    fun validate(
        text: CharSequence?,
        range: IntRange,
        mustBeBelow: Int? = null,
        mustBeAbove: Int? = null,
        reserved: Set<Int> = emptySet(),
    ): Result {
        val value = parse(text) ?: return Result.Error(Reason.INVALID)
        return when {
            value in reserved -> Result.Error(Reason.RESERVED)
            value < range.first -> Result.Error(Reason.TOO_LOW)
            value > range.last -> Result.Error(Reason.TOO_HIGH)
            mustBeBelow != null && value >= mustBeBelow -> Result.Error(Reason.NOT_BELOW)
            mustBeAbove != null && value <= mustBeAbove -> Result.Error(Reason.NOT_ABOVE)
            else -> Result.Ok(value)
        }
    }
}
