package nl.hnogames.domoticz.routines.engine

import android.content.Context
import android.util.Log
import androidx.preference.PreferenceManager
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.routines.TriggerJson
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.TriggerMigration
import nl.hnogames.domoticz.routines.StarterRunLog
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

/** What came of the question to discard the old triggers. */
internal enum class UpgradeDiscard {
    DISCARDED,

    /** The conversion worked after all, so nothing was discarded. */
    CONVERTED,

    /** The conversion waits for something now, so nothing was discarded. */
    WAITING,

    /** Nothing was removed. */
    NOT_SAVED,
}

/** Tells once why the lists are not converted, and again when the reason changes or comes back after a success. */
internal fun tellUpgrade(result: UpgradeResult, log: RoutineRunLog, tell: (text: Int) -> Boolean) {
    when (result) {
        is UpgradeResult.Waiting -> log.takeWaitingNotice(result.reason.name) { tell(result.reason.text) }
        UpgradeResult.Failed -> log.takeWaitingNotice("FAILED") { tell(R.string.routine_upgrade_failed) }
        UpgradeResult.Nothing, is UpgradeResult.Migrated -> log.forgetWaitingNotice()
    }
}

/** What the user is told while the conversion waits for [this]. */
internal val UpgradeWait.text: Int
    get() = when (this) {
        UpgradeWait.NO_SERVER -> R.string.routine_upgrade_no_server
        UpgradeWait.SERVERS_UNREADABLE -> R.string.routine_upgrade_servers
        UpgradeWait.ROUTINES_UNREADABLE -> R.string.routine_upgrade_damaged
        UpgradeWait.NEWER -> R.string.routine_upgrade_newer
    }

/**
 * Converts the stored trigger lists into routines, once. Everything changes in one commit under the lock of
 * [RoutineStore]. With routines owning their starters it is called when the process starts, before every store that
 * is built, before an import and from the hub.
 *
 * "lastWifiConnection" becomes the Wi-Fi memory of routines ([WifiMemories]) in the same commit.
 */
internal class RoutineUpgrade(
    private val prefs: UpgradePrefs,
    /** The stored last runs of the list entries. */
    private val oldRuns: () -> Map<String, String>,
    private val runLog: RoutineRunLog,
    /** Takes no more than what kind of failure it was: the values hold codes, tag ids and network names. */
    private val log: (String) -> Unit = {},
    /** Monotonic milliseconds. */
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    /** How voice phrases are compared; only asked when there is something to convert. */
    private val normalize: () -> (String?) -> String,
) {
    @Volatile
    private var nothingLeft = false
    private var running = false
    private var retryAt = Long.MIN_VALUE

    /** The user tried again and it failed again. */
    @Volatile
    private var retriedInVain = false

    /** Old data may be back, as after an import: the next call looks again. */
    fun reset() = RoutineStore.locked {
        nothingLeft = false
        retryAt = Long.MIN_VALUE
    }

    /**
     * [register] registers the places of the converted routines. It is called outside the lock and answers through
     * done, at once or later; anything but true keeps the marker, and it is not asked again for a while.
     */
    fun ensure(register: (done: (Boolean) -> Unit) -> Unit): UpgradeResult {
        if (nothingLeft) return UpgradeResult.Nothing
        var due = false
        val result = RoutineStore.locked {
            // converting may come back here on the same thread
            if (running || nothingLeft) return@locked UpgradeResult.Nothing
            attempt().also {
                if (it is UpgradeResult.Nothing || it is UpgradeResult.Migrated) due = registrationDue()
            }
        }
        if (due) handOff(register)
        if (result != UpgradeResult.Failed) retriedInVain = false
        return result
    }

    /** [ensure] as asked for by the user: a failure lets the old triggers be discarded. */
    fun retry(register: (done: (Boolean) -> Unit) -> Unit): UpgradeResult =
        ensure(register).also { if (it == UpgradeResult.Failed) retriedInVain = true }

    /** Whether converting keeps failing and there are old triggers that stand in the way. */
    fun canDiscard(): Boolean = retriedInVain && oldTriggers(prefs.all()).isNotEmpty()

    /**
     * Only after the user confirms. Converts once more, and only when that still fails removes the old trigger lists and
     * the remembered network, each copied to a backup of its own in the same commit. Routines and claims stay. The places
     * of what was converted are registered by the next [ensure].
     */
    fun discard(): UpgradeDiscard = RoutineStore.locked {
        if (!retriedInVain || running) return@locked UpgradeDiscard.NOT_SAVED
        if (oldTriggers(prefs.all()).isEmpty()) return@locked UpgradeDiscard.NOT_SAVED
        val again = attempt()
        if (again != UpgradeResult.Failed) {
            retriedInVain = false
            return@locked if (again is UpgradeResult.Waiting) UpgradeDiscard.WAITING else UpgradeDiscard.CONVERTED
        }
        val all = prefs.all()
        val old = oldTriggers(all)
        // a commit that failed leaves the converted values in memory
        if (old.isEmpty()) return@locked UpgradeDiscard.NOT_SAVED
        val backups = LinkedHashMap<String, String>()
        old.forEach { (key, value) ->
            var n = 1
            var name: String
            do {
                name = RoutineStore.backupKey(key + DISCARDED + if (n == 1) "" else "_$n")
                n++
            } while (all[name] != null && all[name] != value)
            if (all[name] == null) backups[name] = value
        }
        if (!commit(backups, emptySet(), old.keys)) {
            // the values in memory are changed even so: put back what was there
            prefs.commit(old, emptySet(), backups.keys)
            return@locked UpgradeDiscard.NOT_SAVED
        }
        retriedInVain = false
        nothingLeft = false
        retryAt = Long.MIN_VALUE
        UpgradeDiscard.DISCARDED
    }

    /** Whether there are backups of the old triggers that may be deleted, given the [result] of [ensure]. */
    fun hasBackups(result: UpgradeResult): Boolean =
        RoutineStore.locked { !running && OldTriggerBackups.deletable(prefs.all(), result).isNotEmpty() }

    /** Only after the user confirms. False when nothing could be deleted. */
    fun deleteBackups(result: UpgradeResult): Boolean = RoutineStore.locked {
        if (running) return@locked false
        val keys = OldTriggerBackups.deletable(prefs.all(), result)
        keys.isNotEmpty() && commit(emptyMap(), emptySet(), keys)
    }

    /** [convert] under the lock of the caller. */
    private fun attempt(): UpgradeResult {
        running = true
        return try {
            convert()
        } catch (e: Exception) {
            log(e.javaClass.simpleName)
            UpgradeResult.Failed
        } finally {
            running = false
        }
    }

    private fun oldTriggers(all: Map<String, Any?>): Map<String, String> =
        (StarterKind.values().map { it.prefKey } + LAST_WIFI)
            .mapNotNull { key -> (all[key] as? String)?.let { key to it } }.toMap()

    private fun convert(): UpgradeResult {
        val all = prefs.all()
        fun text(key: String) = all[key] as? String
        val raw = LinkedHashMap<StarterKind, String>()
        StarterKind.values().forEach { kind -> text(kind.prefKey)?.let { raw[kind] = it } }
        val claims = text(RoutineStore.CLAIMS_KEY)
        val lastWifi = text(LAST_WIFI)
        if (raw.isEmpty() && claims == null && lastWifi == null) return UpgradeResult.Nothing

        val servers = text(SERVERS)
        val server = TriggerMigration.activeServerFromPrefs(text(ACTIVE), servers)?.takeIf { it.usable }
        val stamped = all[TriggerMigration.FLAG] == true
        // only an entry without a server needs one: to be bound to it, or to bind its code
        if (server == null && (raw.values.any { TriggerMigration.needsStamp(it) && (!stamped || hasFollowingCode(it)) } ||
                lastWifi != null && WifiMemories.needsServer(lastWifi))
        ) {
            val none = servers == null || TriggerJson.parseArray(servers)?.size() == 0
            return UpgradeResult.Waiting(if (none) UpgradeWait.NO_SERVER else UpgradeWait.SERVERS_UNREADABLE)
        }
        if (raw.isEmpty() && claims == null) return convertMemoryOnly(all, lastWifi!!, server)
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
        runLog.recordMissing(result.runs)
        val values = LinkedHashMap(result.values)
        val repairs = result.repairs.toMutableList()
        val remove = result.remove.toMutableSet()
        if (lastWifi != null) {
            val converted = (RoutineJson.read(values[RoutineStore.KEY] ?: text(RoutineStore.KEY)) as? RoutineList.Ok)
                ?.entries.orEmpty().filterIsInstance<RoutineEntry.Ready>().map { it.routine }
            memory(all, lastWifi, server, converted, values, repairs)
            remove += LAST_WIFI
        }
        fresh(all, values, repairs)?.let { values[RoutineFresh.KEY] = it }
        values.putAll(RoutineRepairs.add(text(RoutineRepairs.KEY), repairs, RepairOrigin.MIGRATION))
        return committed(values, setOf(TriggerMigration.FLAG, MARKER), remove, repairs.size)
    }

    /**
     * An update must not start a routine: a beacon in range is found again when its region is registered, and with a
     * remembered network that cannot be read the next check would be a join. Null when there is nothing to note.
     */
    private fun fresh(all: Map<String, Any?>, values: Map<String, String>, repairs: List<MigrationRepair>): String? {
        fun active(raw: Any?) = RoutineFresh.active(RoutineJson.read(raw as? String)) { true }
        val before = active(all[RoutineStore.KEY])
        val added = active(values[RoutineStore.KEY] ?: all[RoutineStore.KEY]) - before
        val forgotten = MigrationRepair(StarterKind.WIFI, -1, RepairProblem.ENTRY_UNREADABLE) in repairs
        val started = added.filter { it.kind == StarterKind.BEACON || it.kind == StarterKind.WIFI && forgotten }.toSet()
        if (started.isEmpty()) return null
        return RoutineFresh.arm(all[RoutineFresh.KEY] as? String, started, null, System.currentTimeMillis())
    }

    /** No list and no claims are left, but the remembered network is. */
    private fun convertMemoryOnly(all: Map<String, Any?>, lastWifi: String, server: TriggerMigration.Server?): UpgradeResult {
        val routines = RoutineJson.read(all[RoutineStore.KEY] as? String)
        // what a routine has claimed cannot be told then
        if (routines is RoutineList.Unreadable) {
            return UpgradeResult.Waiting(if (routines.newer) UpgradeWait.NEWER else UpgradeWait.ROUTINES_UNREADABLE)
        }
        if ((routines as? RoutineList.Ok)?.newer == true) return UpgradeResult.Waiting(UpgradeWait.NEWER)
        val values = LinkedHashMap<String, String>()
        val repairs = ArrayList<MigrationRepair>()
        // nothing was converted now, so no routine takes the remembered action over
        memory(all, lastWifi, server, emptyList(), values, repairs)
        values.putAll(RoutineRepairs.add(all[RoutineRepairs.KEY] as? String, repairs, RepairOrigin.MIGRATION))
        return committed(values, emptySet(), setOf(LAST_WIFI), repairs.size)
    }

    private fun committed(values: Map<String, String>, flags: Set<String>, remove: Set<String>, repairs: Int) =
        if (commit(values, flags, remove)) {
            UpgradeResult.Migrated(repairs)
        } else {
            log("commit")
            UpgradeResult.Failed
        }

    /**
     * Adds to [values] what keeps [lastWifi]: the memory, bound to the routines that were [converted]. When it cannot be
     * read, or its action is left out although no routine is known to have claimed the network, a backup and a repair.
     */
    private fun memory(
        all: Map<String, Any?>, lastWifi: String, server: TriggerMigration.Server?, converted: List<Routine>,
        values: MutableMap<String, String>, repairs: MutableList<MigrationRepair>,
    ) {
        val routines = RoutineJson.read(all[RoutineStore.KEY] as? String)
        // the claims of before this conversion: what it claims itself did run its own action until now
        val stored = all[RoutineStore.CLAIMS_KEY] as? String
        val claims = if (stored == null && RoutineMigration.namesAll(routines)) null else RoutineClaims.read(stored)
        val named = (routines as? RoutineList.Ok)?.entries.orEmpty().flatMap { it.sources }
        var state = ClaimState.FREE
        val old = WifiMemories.fromOld(lastWifi, { ssid ->
            state = if (claims != null) RoutineClaims.state(routines, claims, StarterKind.WIFI, ssid)
            else if (RoutineSource(StarterKind.WIFI.name, ssid) in named) ClaimState.CLAIMED
            else ClaimState.FREE
            state != ClaimState.FREE
        }, server)
        val existing = all[WifiMemories.KEY] != null
        if (old is OldWifi.Keep && !existing) {
            values.putAll(WifiMemories.write(WifiMemories.bind(old.remembered, converted)).first)
        }
        val hadAction = (WifiMemories.fromOld(lastWifi, { false }, server) as? OldWifi.Keep)
            ?.remembered?.memory?.leaving?.isNotEmpty() == true
        val dropped = hadAction && state != ClaimState.CLAIMED && (existing || state == ClaimState.UNKNOWN)
        if (old == OldWifi.Unreadable || old is OldWifi.Keep && (existing || dropped)) {
            // never dropped without a copy
            var n = 1
            var key: String
            do {
                key = RoutineStore.backupKey(LAST_WIFI + "_before_routines" + if (n == 1) "" else "_$n")
                n++
            } while (all[key] != null && all[key] != lastWifi)
            values[key] = lastWifi
            if (old == OldWifi.Unreadable) {
                repairs += MigrationRepair(StarterKind.WIFI, -1, RepairProblem.ENTRY_UNREADABLE)
            } else if (dropped) {
                repairs += MigrationRepair(StarterKind.WIFI, -1, RepairProblem.WIFI_ACTION_DROPPED)
            }
        }
    }

    private fun registrationDue(): Boolean {
        if (prefs.all()[MARKER] != true) {
            nothingLeft = true
            return false
        }
        val time = clock()
        if (time < retryAt) return false
        retryAt = time + RETRY_MS
        return true
    }

    private fun handOff(register: (done: (Boolean) -> Unit) -> Unit) {
        try {
            register { done ->
                if (done) RoutineStore.locked { nothingLeft = commit(emptyMap(), emptySet(), setOf(MARKER)) }
            }
        } catch (e: Exception) {
            log(e.javaClass.simpleName)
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

        internal const val LAST_WIFI = "lastWifiConnection"
        private const val DISCARDED = "_discarded"
        private const val RETRY_MS = 15 * 60_000L
        private const val SERVERS = "remote_servers"
        private const val ACTIVE = "active_server"
        private val BACKUP = Regex("_before_routines(_\\d+)?_unparsed_backup$")

        @Volatile
        private var instance: RoutineUpgrade? = null

        /**
         * When the process starts: converts, when routines own their starters, before anything can fire. A conversion
         * that waits or failed is told once by a notification, besides the banner of the hub.
         */
        @JvmStatic
        fun atStart(context: Context) {
            val app = context.applicationContext
            tellUpgrade(ensure(app), RoutineRunLog.of(app)) { RoutineNotifications.upgrade(app, app.getString(it)) }
        }

        /** Whether the latest call left the lists unconverted. */
        @JvmStatic
        fun isStuck(): Boolean = last is UpgradeResult.Waiting || last == UpgradeResult.Failed

        /** See [reset]. */
        @JvmStatic
        fun restored() {
            instance?.reset()
        }

        /**
         * On the default preferences. Converting builds no SharedPrefUtil and no store, which may come to call this; the
         * registration that follows does.
         */
        fun ensure(
            context: Context,
            register: (done: (Boolean) -> Unit) -> Unit = { RoutineRegistrations.register(context, it) },
        ): UpgradeResult = told(context, shared(context).ensure(register))

        /** [ensure] as the "Try again" buttons ask for it, see [RoutineUpgrade.canDiscard]. */
        fun retry(context: Context): UpgradeResult =
            told(context, shared(context).retry { RoutineRegistrations.register(context, it) })

        /** Whether the old triggers may be discarded, see [RoutineUpgrade.discard]. */
        fun canDiscard(): Boolean = instance?.canDiscard() == true

        fun discard(context: Context): UpgradeDiscard = shared(context).discard().also { ensure(context) }

        /** See [OldTriggerBackups]. */
        fun hasBackups(context: Context): Boolean = shared(context).hasBackups(ensure(context))

        fun deleteBackups(context: Context): Boolean = shared(context).deleteBackups(ensure(context))

        private fun shared(context: Context): RoutineUpgrade =
            instance ?: synchronized(this) { instance ?: create(context.applicationContext).also { instance = it } }

        private fun told(context: Context, result: UpgradeResult): UpgradeResult {
            last = result
            // a success by any way, also the hub's, lets the next failure be told
            if (result == UpgradeResult.Nothing || result is UpgradeResult.Migrated) {
                RoutineRunLog.of(context).forgetWaitingNotice()
            }
            return result
        }

        /** What the latest call came to, for the screens; null when there was none in this process. */
        @Volatile
        var last: UpgradeResult? = null
            private set

        private fun create(app: Context): RoutineUpgrade {
            val prefs = PreferenceManager.getDefaultSharedPreferences(app)
            return RoutineUpgrade(
                SharedRoutinePrefs(prefs),
                oldRuns = {
                    app.getSharedPreferences(StarterRunLog.FILE, Context.MODE_PRIVATE).all
                        .mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()
                },
                runLog = RoutineRunLog.of(app),
                log = { Log.w("RoutineUpgrade", "Upgrade failed: $it") },
                normalize = {
                    val language = prefs.getString("displayLanguage", null).orEmpty()
                    SpeechMatcher("", "", UsefulBits.getDisplayLocale(app, language))::normalize
                },
            )
        }
    }
}
