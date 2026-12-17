package nl.hnogames.domoticz.widgets

/** How a widget is redrawn after a failed or rejected command once the recovery fetch is back. */
enum class RecoveryDraw {
    /** The fetched device, with the notice. */
    FRESH_WITH_NOTICE,

    /** The state before the command, with the notice (the fetched JSON did not parse). */
    PREVIOUS_WITH_NOTICE,

    /** What the store has now, no notice: the device changed while the command failed. */
    STORED
}

object WidgetRecovery {
    /**
     * [rejected]: the server answered and refused the command; that notice is always kept, whatever the fetch shows.
     * Other failures keep their notice only while the state is as it was. [before] and [fresh] are the on/off state of
     * the cached and the fetched device, null when that JSON did not parse.
     */
    @JvmStatic
    fun decide(rejected: Boolean, before: Boolean?, fresh: Boolean?): RecoveryDraw = when {
        fresh != null && (rejected || (before != null && before == fresh)) -> RecoveryDraw.FRESH_WITH_NOTICE
        fresh == null && rejected -> RecoveryDraw.PREVIOUS_WITH_NOTICE
        else -> RecoveryDraw.STORED
    }
}
