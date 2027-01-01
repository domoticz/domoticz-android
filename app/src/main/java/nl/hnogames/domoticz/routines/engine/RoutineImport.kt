package nl.hnogames.domoticz.routines.engine

import android.content.Context
import nl.hnogames.domoticzapi.Utils.ServerUtil
import nl.hnogames.domoticzapi.Utils.SessionUtil
import java.io.File
import android.content.Intent
import android.content.SharedPreferences
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.servers.ServersActivity
import nl.hnogames.domoticz.ui.routines.RoutinesActivity
import nl.hnogames.domoticz.routines.TriggerJson
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.TriggerMigration
import nl.hnogames.domoticz.routines.TriggerStore
import nl.hnogames.domoticz.utils.ServerLogins
import nl.hnogames.domoticz.utils.SettingsExport

/** Why an import writes nothing at all, neither routines nor settings. */
enum class ImportRefusal {
    /** This device still holds trigger lists: merging into them would run an action twice. */
    NOT_CONVERTED,

    /** The device or the file has routines or codes of a newer version. */
    NEWER,

    /** The routines or codes of the file cannot be read. */
    UNREADABLE,

    /** The routines of this device cannot be read; the hub can remove them. */
    DEVICE_UNREADABLE,
}

/** Where a refused import can be solved. */
enum class ImportWayOut {
    NONE,

    /** A server has to be added or repaired. */
    SERVERS,

    /** The routine hub tells what is wrong. */
    ROUTINES;

    /** What the button that leads there says; 0 without one. */
    val label: Int
        get() = when (this) {
            NONE -> 0
            SERVERS -> R.string.routine_import_add_server
            ROUTINES -> R.string.routine_import_open_routines
        }

    fun intent(context: Context): Intent? = when (this) {
        NONE -> null
        SERVERS -> Intent(context, ServersActivity::class.java)
        ROUTINES -> Intent(context, RoutinesActivity::class.java)
    }
}

/** What is told about a refused import. */
internal data class RefusalHelp(val text: Int, val way: ImportWayOut = ImportWayOut.NONE) {
    companion object {
        /** [upgrade] is what the conversion of the trigger lists came to. */
        fun of(reason: ImportRefusal, upgrade: UpgradeResult?): RefusalHelp = when (reason) {
            ImportRefusal.NOT_CONVERTED -> when ((upgrade as? UpgradeResult.Waiting)?.reason) {
                UpgradeWait.NO_SERVER -> RefusalHelp(R.string.routine_import_refused_no_server, ImportWayOut.SERVERS)
                UpgradeWait.SERVERS_UNREADABLE ->
                    RefusalHelp(R.string.routine_import_refused_servers, ImportWayOut.SERVERS)
                UpgradeWait.ROUTINES_UNREADABLE ->
                    RefusalHelp(R.string.routine_import_refused_damaged, ImportWayOut.ROUTINES)
                UpgradeWait.NEWER -> RefusalHelp(R.string.routine_import_refused_newer)
                null -> RefusalHelp(R.string.routine_import_refused_waiting, ImportWayOut.ROUTINES)
            }
            ImportRefusal.NEWER -> RefusalHelp(R.string.routine_import_refused_newer)
            ImportRefusal.UNREADABLE -> RefusalHelp(R.string.routine_import_refused_unreadable)
            ImportRefusal.DEVICE_UNREADABLE ->
                RefusalHelp(R.string.routine_import_refused_damaged, ImportWayOut.ROUTINES)
        }
    }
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

    /** The names of the servers which arrived without a password. */
    var passwordless: List<String> = emptyList()
        internal set

    /** A server list which could not be read was replaced by that of the file. */
    var serversReplaced = false
        internal set
    var refusal: ImportRefusal? = null
        internal set

    /** The text that tells a [refusal]; 0 without one. */
    var refusalText = 0
        internal set
    var wayOut = ImportWayOut.NONE
        internal set
}

/**
 * Which settings an export holds, and what an import of a file writes. The routines own what starts them: no file
 * writes a trigger list, a claim or anything that belongs to this device alone.
 */
object RoutineImport {
    private const val LAST_WIFI = "lastWifiConnection"
    private const val SERVERS = "remote_servers"
    private const val ACTIVE = "active_server"
    private val WIDGETS = listOf("WIDGET", "SMALLWIDGET", "SMALLTEMPWIDGET", "WIDGETSECURITY")

    /** Neither exported nor imported. */
    private fun isLocal(key: String) = WIDGETS.any { key.startsWith(it) } || SettingsExport.isMessageHistory(key) ||
        TriggerStore.isBackupKey(key) || RoutineRepairs.isPrivateKey(key) || SessionUtil.isSessionKey(key)

    @JvmStatic
    fun exports(key: String): Boolean = !isLocal(key) && key != LAST_WIFI && key !in ServerLogins.OLD_PASSWORD_KEYS

    private fun isList(key: String) = StarterKind.values().any { it.prefKey == key }

    /** Whether a stored list is more than an empty one; one that cannot be read counts. */
    internal fun holdsEntries(value: Any?) = value is String && value.isNotBlank() && value.trim() != "null" &&
        TriggerJson.parseArray(value)?.size() != 0

    /** A file never brings these. */
    private fun isNeverWritten(key: String) =
        isList(key) || key == LAST_WIFI || key == TriggerMigration.FLAG || key == RoutineStore.CLAIMS_KEY

    /**
     * Writes [file] in one commit, under the locks of the routines, the servers and the sessions from the read to the
     * commit. False when it was refused or could not be stored. A server list which cannot be read is only replaced
     * after a copy of it is in [backupDir].
     */
    @JvmStatic
    fun apply(
        file: Map<String, Any?>, prefs: SharedPreferences,
        normalize: () -> (String?) -> String, outcome: ImportOutcome, backupDir: File? = null,
    ): Boolean = RoutineStore.locked {
        ServerUtil.locked { SessionUtil.locked { write(file, prefs, normalize, outcome, backupDir) } }
    }

    private fun write(
        file: Map<String, Any?>, prefs: SharedPreferences,
        normalize: () -> (String?) -> String, outcome: ImportOutcome, backupDir: File?,
    ): Boolean {
        val device = prefs.all
        fun mine(key: String) = device[key] as? String
        // before the plan, which compares the server settings of the file with the ones here
        val servers = ServerLogins.merge(file, device)
        return when (val plan = plan(servers.file, device, normalize)) {
            is ImportPlan.Refused -> {
                outcome.refusal = plan.reason
                val help = RefusalHelp.of(plan.reason, RoutineUpgrade.last)
                outcome.refusalText = help.text
                outcome.wayOut = help.way
                false
            }
            is ImportPlan.Write -> {
                outcome.lost = plan.lost
                outcome.waiting = plan.waiting
                outcome.passwordless = servers.passwordless
                if (servers.replacesDamaged && SERVERS in plan.values) {
                    if (!ServerUtil.copyDamagedList(mine(SERVERS), backupDir)) return false
                    outcome.serversReplaced = true
                }
                // an editor of its own, so a failed import leaves nothing pending
                val editor = prefs.edit()
                // in the same commit: no session may stay with a server whose address or login the file changes
                val removed = ServerUtil.staleSessionKeys(
                    device.keys, mine(SERVERS), mine(ACTIVE),
                    plan.values[SERVERS] as? String ?: mine(SERVERS), plan.values[ACTIVE] as? String ?: mine(ACTIVE),
                ).toMutableSet()
                // left over from the oldest versions: a file must not get them sent to the servers it brings
                if (file.keys.any { isServerSetting(it) } && holdsServers(mine(SERVERS))) {
                    removed.addAll(ServerLogins.OLD_PASSWORD_KEYS)
                }
                removed.forEach { editor.remove(it) }
                SessionUtil.supersede(removed)
                plan.values.forEach { (key, value) -> editor.put(key, value) }
                val stored = editor.commit()
                if (!stored) putBack(prefs, device, removed + plan.values.keys)
                stored
            }
        }
    }

    private fun isServerSetting(key: String) =
        key == SERVERS || key == ACTIVE || key.startsWith("remote_server_") || key.startsWith("local_server_")

    private fun holdsServers(list: String?) =
        !list.isNullOrBlank() && list.trim() != "[]" && ServerUtil.isReadableServerList(list)

    /** A commit which failed still changed what is read: that is undone. */
    private fun putBack(prefs: SharedPreferences, before: Map<String, Any?>, keys: Set<String>) {
        val editor = prefs.edit()
        keys.forEach { key -> before[key]?.let { editor.put(key, it) } ?: editor.remove(key) }
        editor.commit()
    }

    private fun SharedPreferences.Editor.put(key: String, value: Any) {
        when (value) {
            is Boolean -> putBoolean(key, value)
            is Float -> putFloat(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is String -> putString(key, value)
            is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
        }
    }

    /**
     * [file] is the checked content of an export, [device] what is stored. [normalize] is how voice phrases are
     * compared; it is only asked for a file with trigger lists.
     */
    internal fun plan(
        file: Map<String, Any?>, device: Map<String, Any?>, normalize: () -> (String?) -> String,
    ): ImportPlan {
        // entries on the device mean the conversion is still to come
        if (StarterKind.values().any { holdsEntries(device[it.prefKey]) }) {
            return ImportPlan.Refused(ImportRefusal.NOT_CONVERTED)
        }
        val values = LinkedHashMap<String, Any>()
        for ((key, value) in file) {
            if (value == null || key.isEmpty() || isLocal(key) || RoutineStore.isWrongTypeTriggerList(key, value) ||
                RoutineStore.isRoutineKey(key) || isNeverWritten(key)
            ) continue
            if (value is Boolean || value is Float || value is Int || value is Long || value is String || value is Set<*>) {
                values[key] = value
            }
        }
        val lists = LinkedHashMap<StarterKind, String>()
        StarterKind.values().forEach { kind -> (file[kind.prefKey] as? String)?.let { lists[kind] = it } }

        stored(file, device, lists.isEmpty())?.let { return ImportPlan.Refused(it) }

        val lost = LinkedHashSet<LostCodes>()
        val (refused, routineValues) = if (lists.isEmpty()) null to replaced(file, device, lost)
        else merged(file, lists, device, normalize(), lost)
        if (refused != null) return ImportPlan.Refused(refused)
        values.putAll(routineValues)
        return ImportPlan.Write(values, lost, waiting(device, routineValues))
    }

    /**
     * Why the routines or codes of the device, or of a file without trigger lists, do not allow an import: nothing of
     * it is written then, so that no file is half taken over. A file with lists is judged while it is merged.
     */
    private fun stored(file: Map<String, Any?>, device: Map<String, Any?>, withoutLists: Boolean): ImportRefusal? {
        val mine = RoutineJson.read(device[RoutineStore.KEY] as? String)
        if (newer(mine) || RoutineCodes.isNewer(device[RoutineStore.CODES_KEY] as? String)) return ImportRefusal.NEWER
        if (mine is RoutineList.Unreadable) return ImportRefusal.DEVICE_UNREADABLE
        if (!withoutLists) return null

        val routines = file[RoutineStore.KEY]
        val codes = file[RoutineStore.CODES_KEY]
        val theirs = RoutineJson.read(routines as? String)
        if (newer(theirs) || RoutineCodes.isNewer(codes as? String)) return ImportRefusal.NEWER
        val unreadable = theirs is RoutineList.Unreadable || routines != null && routines !is String ||
            codes != null && (codes !is String || RoutineCodes.read(codes) == null)
        return ImportRefusal.UNREADABLE.takeIf { unreadable }
    }

    private fun newer(list: RoutineList) =
        (list as? RoutineList.Ok)?.newer == true || (list as? RoutineList.Unreadable)?.newer == true

    private fun replaced(
        file: Map<String, Any?>, device: Map<String, Any?>, lost: MutableSet<LostCodes>,
    ): Map<String, String> {
        fun mine(key: String) = device[key] as? String
        val codes = mine(RoutineStore.CODES_KEY)
        val values = RoutineStore.importValues(
            file, mine(RoutineStore.KEY), codes, mine(SERVERS),
            mine(ACTIVE), mine(WifiMemories.CODES_KEY), mine(WifiMemories.KEY),
        ) { lost.add(it) }
        // the routines of the file come in next to codes that cannot be read
        if (RoutineStore.KEY !in values || RoutineCodes.read(codes) != null || RoutineCodes.isNewer(codes)) return values
        val repair = MigrationRepair(null, -1, RepairProblem.CODES_UNREADABLE)
        return values + RoutineRepairs.add(mine(RoutineRepairs.KEY), listOf(repair), RepairOrigin.IMPORT)
    }

    /** A file from before routines owned their starters: its lists are converted and added to what is here. */
    private fun merged(
        file: Map<String, Any?>, lists: Map<StarterKind, String>, device: Map<String, Any?>,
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
