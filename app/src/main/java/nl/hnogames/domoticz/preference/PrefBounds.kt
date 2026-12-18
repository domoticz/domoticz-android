package nl.hnogames.domoticz.preference

/** The accepted ranges of the number settings, shared by the settings dialogs and the readers of the values. */
object PrefBounds {
    /** Auto-refresh timer in seconds. */
    val AUTO_REFRESH = 5..3600

    /** Alarm timer in seconds; 0 means the alarm never stops by itself. */
    val ALARM_TIMER = 0..60

    /** Min and max thermostat temperature (the unit is the server's). */
    val TEMP = -50..150

    /** Stored as the min or max temperature this means "not set" (it is reset to the default on read), so it can not be entered. */
    const val TEMP_UNSET = -1

    val TEMP_RESERVED: Set<Int> = setOf(TEMP_UNSET)

    /** A stored auto-refresh timer, read as at least the lower bound; the stored value itself is not changed. */
    @JvmStatic
    fun clampAutoRefresh(value: Int): Int = value.coerceIn(AUTO_REFRESH)
}
