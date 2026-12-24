package nl.hnogames.domoticz.ui.triggers

/** Pure text facts of a hub row; the screen turns them into localized strings. */
object TriggerRowUi {
    enum class Age { JUST_NOW, MINUTES, HOURS, DAYS }

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    /** The server label shows only when more than one server is configured. */
    fun showServerLabel(serverCount: Int): Boolean = serverCount > 1

    /** [serverName] when the label shows and there is a name, else null. */
    fun serverLabel(serverName: String?, serverCount: Int): String? =
        if (showServerLabel(serverCount) && !serverName.isNullOrBlank()) serverName else null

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
