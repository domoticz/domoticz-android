package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerLastRun
import nl.hnogames.domoticz.triggers.TriggerOutcome

/** Pure text facts of a hub row; the screen turns them into localized strings. */
object TriggerRowUi {
    enum class Age { JUST_NOW, MINUTES, HOURS, DAYS }

    enum class Tone { OK, ERROR, NEUTRAL }

    /** [amount] is the number of [age] units (0 for [Age.JUST_NOW]). */
    data class Status(val age: Age, val amount: Int, val event: TriggerEvent, val outcome: TriggerOutcome) {
        val tone: Tone
            get() = when (outcome) {
                TriggerOutcome.SENT -> Tone.OK
                TriggerOutcome.NOTHING_TO_SEND -> Tone.NEUTRAL
                else -> Tone.ERROR
            }
    }

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    /** The server label shows only when more than one server is configured. */
    fun showServerLabel(serverCount: Int): Boolean = serverCount > 1

    /** [serverName] when the label shows and there is a name, else null. */
    fun serverLabel(serverName: String?, serverCount: Int): String? =
        if (showServerLabel(serverCount) && !serverName.isNullOrBlank()) serverName else null

    /** Relative-time bucket of [last] at [now] (a time in the future counts as just now); null without a last run. */
    fun status(last: TriggerLastRun?, now: Long): Status? {
        if (last == null) return null
        val (age, n) = age(last.epochMs, now)
        return Status(age, n, last.event, last.outcome)
    }

    /** The bucket of [then] at [now] and how many of its units. */
    fun age(then: Long, now: Long): Pair<Age, Int> {
        val d = (now - then).coerceAtLeast(0L)
        return when {
            d < MINUTE -> Age.JUST_NOW to 0
            d < HOUR -> Age.MINUTES to (d / MINUTE).toInt()
            d < DAY -> Age.HOURS to (d / HOUR).toInt()
            else -> Age.DAYS to (d / DAY).toInt()
        }
    }
}
