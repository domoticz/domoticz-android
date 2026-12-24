package nl.hnogames.domoticz.triggers.routine

import android.content.SharedPreferences
import nl.hnogames.domoticz.triggers.TriggerJson
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerMigration
import nl.hnogames.domoticz.triggers.TriggerStore
import nl.hnogames.domoticz.utils.SettingsExport

/** Why an import writes nothing at all, neither routines nor settings. */
enum class ImportRefusal {
    /** This device still holds trigger lists: merging into them would run an action twice. */
    NOT_CONVERTED,

    /** The device or the file has routines or codes of a newer version. */
    NEWER,

    /** The routines of the device or the file cannot be read. */
    UNREADABLE,
}

internal sealed class ImportPlan {
    data class Refused(val reason: ImportRefusal) : ImportPlan()

    /**
     * What one commit writes, and what the user is told afterwards. [waiting] counts the routines that the file brought
     * or changed and that wait for a review.
     */
    class Write(val values: Map<String, Any>, val lost: Set<LostCodes>, val waiting: Int = 0) : ImportPlan() {
        override fun toString() = "Write(${values.keys}, $lost, $waiting)"
    }
}

/** What the last import came to, for the caller in Java. */
class ImportOutcome {
    var lost: Set<LostCodes> = emptySet()
        internal set
    var waiting = 0
        internal set
    var refusal: ImportRefusal? = null
        internal set
}

/**
 * Which settings an export holds, and what an import of a file writes. With [ownStarters] the routines own what starts
 * them: no file then writes a trigger list, a claim or anything that belongs to this device alone.
 */
object RoutineImport {
    private const val LAST_WIFI = "lastWifiConnection"
    private const val SERVERS = "remote_servers"
    private const val ACTIVE = "active_server"
    private val WIDGETS = listOf("WIDGET", "SMALLWIDGET", "SMALLTEMPWIDGET", "WIDGETSECURITY")

    /** Neither exported nor imported. */
    private fun isLocal(key: String) = WIDGETS.any { key.startsWith(it) } || SettingsExport.isMessageHistory(key) ||
        TriggerStore.isBackupKey(key) || RoutineRepairs.isPrivateKey(key)

    @JvmStatic
    fun exports(key: String, ownStarters: Boolean): Boolean = !isLocal(key) && !(ownStarters && key == LAST_WIFI)

    private fun isList(key: String) = TriggerKind.values().any { it.prefKey == key }

    /** Whether a stored list is more than an empty one; one that cannot be read counts. */
    private fun holdsEntries(value: Any?) = value is String && value.isNotBlank() && value.trim() != "null" &&
        TriggerJson.parseArray(value)?.size() != 0

    /** A file never brings these once routines own their starters. */
    private fun isNeverWritten(key: String) =
        isList(key) || key == LAST_WIFI || key == TriggerMigration.FLAG || key == RoutineStore.CLAIMS_KEY

    /**
     * Writes [file] in one commit, under the lock of the store from the read to the commit. False when it was refused or
     * could not be stored.
     */
    @JvmStatic
    fun apply(
        file: Map<String, Any?>, prefs: SharedPreferences, ownStarters: Boolean,
        normalize: () -> (String?) -> String, outcome: ImportOutcome,
    ): Boolean = RoutineStore.locked {
        when (val plan = plan(file, prefs.all, ownStarters, normalize)) {
            is ImportPlan.Refused -> {
                outcome.refusal = plan.reason
                false
            }
            is ImportPlan.Write -> {
                outcome.lost = plan.lost
                outcome.waiting = plan.waiting
                // an editor of its own, so a failed import leaves nothing pending
                val editor = prefs.edit()
                plan.values.forEach { (key, value) ->
                    when (value) {
                        is Boolean -> editor.putBoolean(key, value)
                        is Float -> editor.putFloat(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                        is String -> editor.putString(key, value)
                        is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                    }
                }
                editor.commit()
            }
        }
    }

    /**
     * [file] is the checked content of an export, [device] what is stored. [normalize] is how voice phrases are
     * compared; it is only asked for a file with trigger lists.
     */
    internal fun plan(
        file: Map<String, Any?>, device: Map<String, Any?>, ownStarters: Boolean, normalize: () -> (String?) -> String,
    ): ImportPlan {
        // entries on the device mean the conversion is still to come
        if (ownStarters && TriggerKind.values().any { holdsEntries(device[it.prefKey]) }) {
            return ImportPlan.Refused(ImportRefusal.NOT_CONVERTED)
        }
        val values = LinkedHashMap<String, Any>()
        for ((key, value) in file) {
            if (value == null || key.isEmpty() || isLocal(key) || RoutineStore.isWrongTypeTriggerList(key, value) ||
                RoutineStore.isRoutineKey(key) || ownStarters && isNeverWritten(key)
            ) continue
            if (value is Boolean || value is Float || value is Int || value is Long || value is String || value is Set<*>) {
                values[key] = value
            }
        }
        val lists = LinkedHashMap<TriggerKind, String>()
        if (ownStarters) TriggerKind.values().forEach { kind -> (file[kind.prefKey] as? String)?.let { lists[kind] = it } }

        val lost = LinkedHashSet<LostCodes>()
        val (refused, routineValues) = if (lists.isEmpty()) null to replaced(file, device, ownStarters, lost)
        else merged(file, lists, device, normalize(), lost)
        if (refused != null) return ImportPlan.Refused(refused)
        values.putAll(routineValues)
        return ImportPlan.Write(values, lost, if (ownStarters) waiting(device, routineValues) else 0)
    }

    private fun replaced(
        file: Map<String, Any?>, device: Map<String, Any?>, ownStarters: Boolean, lost: MutableSet<LostCodes>,
    ): Map<String, String> {
        fun mine(key: String) = device[key] as? String
        return RoutineStore.importValues(
            file, mine(RoutineStore.KEY), mine(RoutineStore.CLAIMS_KEY), mine(RoutineStore.CODES_KEY), mine(SERVERS),
            mine(ACTIVE), ownStarters, mine(WifiMemories.CODES_KEY), mine(WifiMemories.KEY),
        ) { lost.add(it) }
    }

    /** A file from before routines owned their starters: its lists are converted and added to what is here. */
    private fun merged(
        file: Map<String, Any?>, lists: Map<TriggerKind, String>, device: Map<String, Any?>,
        normalize: (String?) -> String, lost: MutableSet<LostCodes>,
    ): Pair<ImportRefusal?, Map<String, String>> {
        fun theirs(key: String) = file[key] as? String
        fun mine(key: String) = device[key] as? String
        val server = TriggerMigration.activeServerFromPrefs(theirs(ACTIVE), theirs(SERVERS))?.takeIf { it.usable }
        val stamped = file[TriggerMigration.FLAG] == true
        val input = MigrationInput(
            if (stamped) lists else lists.mapValues { TriggerMigration.stamp(it.value, server) ?: it.value },
            theirs(RoutineStore.CLAIMS_KEY), theirs(RoutineStore.KEY), theirs(RoutineStore.CODES_KEY),
            activeServer = server, normalize = normalize, serverList = theirs(SERVERS), activeJson = theirs(ACTIVE),
        )
        val backups = device.keys.filter { TriggerStore.isBackupKey(it) }
            .mapNotNull { key -> mine(key)?.let { key to it } }.toMap()
        val result = RoutineMigration.importOld(
            input,
            MigrationInput(
                emptyMap(), null, mine(RoutineStore.KEY), mine(RoutineStore.CODES_KEY), backups = backups,
                serverList = mine(SERVERS), activeJson = mine(ACTIVE), normalize = normalize,
            ),
        )
        if (result is MigrationResult.Wait) {
            val why = if (result.reason == MigrationWait.NEWER) ImportRefusal.NEWER else ImportRefusal.UNREADABLE
            return why to emptyMap()
        }
        result as MigrationResult.Done
        result.lostCodes?.let { lost.add(it) }
        if (result.guardedOff) lost.add(LostCodes.GUARDED_MOVED)

        val values = LinkedHashMap(result.values)
        val settingsSame = theirs(SERVERS).let { it == null || it == mine(SERVERS) } &&
            theirs(ACTIVE).let { it == null || it == mine(ACTIVE) }
        if (!settingsSame) {
            val before = RoutineServerAddresses.read(mine(SERVERS), mine(ACTIVE))
            val after = RoutineServerAddresses.read(theirs(SERVERS) ?: mine(SERVERS), theirs(ACTIVE) ?: mine(ACTIVE))
            RoutineStore.moveWifi(values, mine(WifiMemories.CODES_KEY), mine(WifiMemories.KEY), false, before, after)
                ?.let { lost.add(it) }
        }
        values.putAll(RoutineRepairs.add(mine(RoutineRepairs.KEY), result.repairs, RepairOrigin.IMPORT))
        return null to values
    }

    private fun waiting(device: Map<String, Any?>, written: Map<String, String>): Int {
        val after = written[RoutineStore.KEY] ?: return 0
        fun ready(raw: String?) = (RoutineJson.read(raw) as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>().map { it.routine }
        val before = ready(device[RoutineStore.KEY] as? String).toHashSet()
        return ready(after).count { it !in before && RoutineReview.awaits(it) }
    }
}
