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

    const val KEY_AUTO_REFRESH = "autorefreshTimer"
    const val KEY_ALARM_TIMER = "alarmNotificationTimer"
    const val KEY_TEMP_MIN = "tempMinValue"
    const val KEY_TEMP_MAX = "tempMaxValue"

    /** The accepted range of the number setting stored under [key]; null for a key that is not a bounded number. */
    @JvmStatic
    fun rangeFor(key: String?): IntRange? = when (key) {
        KEY_AUTO_REFRESH -> AUTO_REFRESH
        KEY_ALARM_TIMER -> ALARM_TIMER
        KEY_TEMP_MIN, KEY_TEMP_MAX -> TEMP
        else -> null
    }

    /** The values that can not be entered for [key]. */
    @JvmStatic
    fun reservedFor(key: String?): Set<Int> = if (key == KEY_TEMP_MIN || key == KEY_TEMP_MAX) TEMP_RESERVED else emptySet()

    /** A stored auto-refresh timer, read as at least the lower bound; the stored value itself is not changed, and there is no upper limit on read. */
    @JvmStatic
    fun clampAutoRefresh(value: Int): Int = value.coerceAtLeast(AUTO_REFRESH.first)

    /**
     * The auto-refresh timer for the stored text: the number, at least [AUTO_REFRESH]'s lower bound. Null when the text is no number or is
     * zero or negative: the caller then writes the default back, as it always did.
     */
    @JvmStatic
    fun readAutoRefresh(stored: String?): Int? {
        val value = stored?.toIntOrNull() ?: return null
        return if (value <= 0) null else clampAutoRefresh(value)
    }
}
