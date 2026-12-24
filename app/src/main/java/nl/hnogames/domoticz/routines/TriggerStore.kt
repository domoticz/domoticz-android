package nl.hnogames.domoticz.routines

/**
 * The backups of the old trigger lists. Earlier versions copied a list that could not be parsed to
 * "<key>_unparsed_backup" before replacing it; those backups can hold plaintext switch passwords, so they are never
 * exported or imported ([isBackupKey]).
 */
object TriggerStore {
    private const val BACKUP_SUFFIX = "_unparsed_backup"

    fun backupKey(kind: StarterKind) = kind.prefKey + BACKUP_SUFFIX

    /** True for the pref keys of unreadable-list backups; settings export and import skip them. */
    @JvmStatic
    fun isBackupKey(key: String?): Boolean = key != null && key.endsWith(BACKUP_SUFFIX)
}
