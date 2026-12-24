package nl.hnogames.domoticz.ui.triggers.routine

import java.math.BigDecimal
import kotlin.math.roundToInt

/** The values of a condition the editor asks for one at a time. */
enum class CheckStep { FIELD, MIN, MAX, AGE, NIGHT_START, NIGHT_END }

/** Why the value typed before was not taken. */
enum class CheckInputError { NUMBER, OFFSET, AGE, NO_BOUND, BOUNDS }

/** A number to ask for. [seq] differs for every question. [current] is what the sensor reports now, in [unit]. */
data class CheckPrompt(
    val step: CheckStep, val seq: Int, val name: String, val prefill: String, val unit: String,
    val current: Double?, val error: CheckInputError?,
)

/** A condition that is being added or changed; [key] is the row, null for a new one. */
data class CheckEntry(
    val step: CheckStep, val key: Int?, val serverId: String?, val serverName: String?,
    val idx: Int = 0, val name: String = "", val field: String = "",
    val min: Double? = null, val max: Double? = null, val unit: String = "", val current: Double? = null,
)

/** Pure: what the user types for a condition. */
object RoutineCheckInput {
    /** What [nl.hnogames.domoticz.triggers.routine.RoutineJson] reads back. */
    const val MAX_OFFSET = 720
    private const val MAX_AGE_HOURS = 24.0 * 30
    private val NUMBER = Regex("""[+-]?\d+(\.\d+)?""")

    /** An empty text is no bound; null is not a number. A decimal comma counts as a point. */
    fun bound(text: String): Bound? {
        val t = text.trim()
        return if (t.isEmpty()) Bound(null) else number(t)?.let { Bound(it) }
    }

    data class Bound(val value: Double?)

    private fun number(text: String): Double? =
        text.trim().replace(',', '.').replace('−', '-').takeIf { NUMBER.matches(it) }?.toDouble()?.takeIf { it.isFinite() }

    fun offset(text: String): Int? =
        number(text)?.takeIf { it % 1.0 == 0.0 && it >= -MAX_OFFSET && it <= MAX_OFFSET }?.toInt()

    /** The age in seconds of a text in hours. */
    fun age(text: String): Int? = number(text)?.takeIf { it > 0 && it <= MAX_AGE_HOURS }
        ?.let { (it * 3600).roundToInt() }?.takeIf { it > 0 }

    fun plain(value: Double?): String =
        if (value == null) "" else BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
}
