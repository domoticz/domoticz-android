package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerKind

/** The copies of the old trigger lists that are kept on the phone, and when the user may delete them. */
internal object OldTriggerBackups {
    private val OLD_KEYS = TriggerKind.values().map { it.prefKey } +
        listOf(RoutineUpgrade.LAST_WIFI, RoutineStore.CLAIMS_KEY)

    /** A list that could not be read, one set aside by the conversion, or one the user discarded. */
    private val BACKUP = Regex(
        "(" + OLD_KEYS.joinToString("|") { Regex.escape(it) } + ")((_before_routines|_discarded)(_\\d+)?)?_unparsed_backup"
    )

    /**
     * The keys that may be deleted out of [all]: none while the conversion waits or failed, or while an old list is
     * still there. Backups of the routines themselves are not among them.
     */
    fun deletable(all: Map<String, Any?>, result: UpgradeResult): Set<String> {
        if (result is UpgradeResult.Waiting || result == UpgradeResult.Failed) return emptySet()
        if (OLD_KEYS.any { it != RoutineStore.CLAIMS_KEY && all[it] != null }) return emptySet()
        return all.keys.filterTo(LinkedHashSet()) { BACKUP.matches(it) }
    }
}
