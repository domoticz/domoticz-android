package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import androidx.preference.PreferenceManager
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerJson
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerMigration
import nl.hnogames.domoticz.triggers.TriggerRunLog
import nl.hnogames.domoticz.utils.UsefulBits

/** The default preferences as the upgrade needs them. */
internal interface UpgradePrefs {
    fun all(): Map<String, Any?>

    /** One edit and one commit: [strings] are written, [flags] set to true and [removals] dropped. */
    fun commit(strings: Map<String, String>, flags: Set<String>, removals: Set<String>): Boolean
}

/** Why the trigger lists are not converted yet. Triggers that are stored as lists stay as they are. */
internal enum class UpgradeWait {
    /** No server is set up, and an entry has to be bound to one. */
    NO_SERVER,

    /** There are server settings, but no server can be read from them, and an entry has to be bound to one. */
    SERVERS_UNREADABLE,
    ROUTINES_UNREADABLE,
    NEWER,
}

internal sealed class UpgradeResult {
    object Nothing : UpgradeResult()
    data class Migrated(val repairs: Int) : UpgradeResult()
    data class Waiting(val reason: UpgradeWait) : UpgradeResult()

    /** Nothing is lost: the next call or start tries again. */
    object Failed : UpgradeResult()
}

/**
 * Converts the stored trigger lists into routines, once. Everything changes in one commit under the lock of
 * [RoutineStore]. Nothing calls it yet.
 *
 * "lastWifiConnection" is left as it is: the Wi-Fi memory that replaces it does not exist yet.
 */
internal class RoutineUpgrade(
    private val prefs: UpgradePrefs,
    /** The stored last runs of the list entries. */
    private val oldRuns: () -> Map<String, String>,
    private val runLog: RoutineRunLog,
    /** How voice phrases are compared; only asked when there is something to convert. */
    private val normalize: () -> (String?) -> String,
) {
    @Volatile
    private var nothingLeft = false
    private var running = false

    /** [register] registers the places of the converted routines; false when it could not, which keeps the marker. */
    fun ensure(register: () -> Boolean): UpgradeResult {
        if (nothingLeft) return UpgradeResult.Nothing
        return RoutineStore.locked {
            // registering may come back here on the same thread
            if (running || nothingLeft) return@locked UpgradeResult.Nothing
            running = true
            try {
                val result = convert()
                if (result is UpgradeResult.Nothing || result is UpgradeResult.Migrated) registerPlaces(register)
                result
            } catch (e: Exception) {
                UpgradeResult.Failed
            } finally {
                running = false
            }
        }
    }

    private fun convert(): UpgradeResult {
        val all = prefs.all()
        fun text(key: String) = all[key] as? String
        val raw = LinkedHashMap<TriggerKind, String>()
        TriggerKind.values().forEach { kind -> text(kind.prefKey)?.let { raw[kind] = it } }
        val claims = text(RoutineStore.CLAIMS_KEY)
        if (raw.isEmpty() && claims == null) return UpgradeResult.Nothing

        val servers = text(SERVERS)
        val server = TriggerMigration.activeServerFromPrefs(text(ACTIVE), servers)?.takeIf { it.usable }
        val stamped = all[TriggerMigration.FLAG] == true
        // only an entry without a server needs one: to be bound to it, or to bind its code
        if (server == null && raw.values.any { TriggerMigration.needsStamp(it) && (!stamped || hasFollowingCode(it)) }) {
            val none = servers == null || TriggerJson.parseArray(servers)?.size() == 0
            return UpgradeResult.Waiting(if (none) UpgradeWait.NO_SERVER else UpgradeWait.SERVERS_UNREADABLE)
        }
        val lists = if (stamped) raw else raw.mapValues { TriggerMigration.stamp(it.value, server) ?: it.value }

        val input = MigrationInput(
            lists, claims, text(RoutineStore.KEY), text(RoutineStore.CODES_KEY),
            backups = all.keys.filter { BACKUP.containsMatchIn(it) }.mapNotNull { key -> text(key)?.let { key to it } }.toMap(),
            runs = oldRuns(), activeServer = server, normalize = normalize(),
        )
        val result = RoutineMigration.migrate(input)
        if (result is MigrationResult.Wait) {
            if (result.reason == MigrationWait.NOTHING_TO_MIGRATE) return UpgradeResult.Nothing
            if (!stamped) {
                val changed = lists.filter { it.value != raw[it.key] }.mapKeys { it.key.prefKey }
                commit(changed, setOf(TriggerMigration.FLAG), emptySet())
            }
            return UpgradeResult.Waiting(
                if (result.reason == MigrationWait.NEWER) UpgradeWait.NEWER else UpgradeWait.ROUTINES_UNREADABLE,
            )
        }
        result as MigrationResult.Done

        // before the commit: a rerun gives the same ids and finds these
        result.runs.forEach { (id, run) -> if (runLog.last(id) == null) runLog.record(id, run) }
        val values = LinkedHashMap(result.values)
        values.putAll(RoutineRepairs.add(text(RoutineRepairs.KEY), result.repairs, RepairOrigin.MIGRATION))
        return if (commit(values, setOf(TriggerMigration.FLAG, MARKER), result.remove)) {
            UpgradeResult.Migrated(result.repairs.size)
        } else UpgradeResult.Failed
    }

    private fun registerPlaces(register: () -> Boolean) {
        if (prefs.all()[MARKER] != true) {
            nothingLeft = true
        } else if (register()) {
            nothingLeft = commit(emptyMap(), emptySet(), setOf(MARKER))
        }
    }

    /** Tried twice: after a failed commit SharedPreferences has the values in memory and only the file is behind. */
    private fun commit(strings: Map<String, String>, flags: Set<String>, removals: Set<String>) =
        prefs.commit(strings, flags, removals) || prefs.commit(strings, flags, removals)

    private fun hasFollowingCode(list: String): Boolean = TriggerJson.parseArray(list)?.any { element ->
        val o = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@any false
        fun has(key: String) = o.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.isNotEmpty() == true
        has("switchPassword") && !has("serverId") && !has("serverName")
    } == true

    companion object {
        /** Set with the converted routines until their places are registered. */
        const val MARKER = "routine_register_places"

        private const val SERVERS = "remote_servers"
        private const val ACTIVE = "active_server"
        private val BACKUP = Regex("_before_routines(_\\d+)?_unparsed_backup$")

        @Volatile
        private var instance: RoutineUpgrade? = null

        /**
         * On the default preferences. It builds no SharedPrefUtil and no store, which may come to call this. Places are
         * not registered yet, so the marker stays until [register] does it.
         */
        fun ensure(context: Context, register: () -> Boolean = { false }): UpgradeResult =
            (instance ?: synchronized(this) { instance ?: create(context.applicationContext).also { instance = it } })
                .ensure(register)

        private fun create(app: Context): RoutineUpgrade {
            val prefs = PreferenceManager.getDefaultSharedPreferences(app)
            return RoutineUpgrade(
                object : UpgradePrefs {
                    override fun all(): Map<String, Any?> = prefs.all
                    override fun commit(strings: Map<String, String>, flags: Set<String>, removals: Set<String>): Boolean {
                        val editor = prefs.edit()
                        for ((key, value) in strings) editor.putString(key, value)
                        for (key in flags) editor.putBoolean(key, true)
                        for (key in removals) editor.remove(key)
                        return editor.commit()
                    }
                },
                oldRuns = {
                    app.getSharedPreferences(TriggerRunLog.FILE, Context.MODE_PRIVATE).all
                        .mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()
                },
                runLog = RoutineRunLog.of(app),
                normalize = {
                    val language = prefs.getString("displayLanguage", null).orEmpty()
                    SpeechMatcher("", "", UsefulBits.getDisplayLocale(app, language))::normalize
                },
            )
        }
    }
}
